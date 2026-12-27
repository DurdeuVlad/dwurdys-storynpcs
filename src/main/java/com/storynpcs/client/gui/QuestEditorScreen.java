package com.storynpcs.client.gui;

import static com.storynpcs.client.ui.UiText.tr;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FieldValidator;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.FormRow;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.QuestEditorScreenModel;
import com.storynpcs.editor.QuestEditorScreenModel.Mode;
import com.storynpcs.editor.QuestEditorScreenModel.RowKind;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.network.ServerboundQuestDeletePayload;
import com.storynpcs.network.ServerboundQuestSavePayload;
import com.storynpcs.runtime.quest.QuestText;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * In-game quest authoring surface (issue #24). LIST mode browses the synced
 * registry; EDIT mode mirrors the /storynpcs quest command surface — fields,
 * cycle buttons, and objective/reward rows — and routes every mutation through
 * {@link QuestEditorScreenModel} + the same server save/delete packets the
 * commands use.
 *
 * <p>Migrated onto the shared chrome (#208): the registry list and the
 * objectives/rewards region are {@link SelectableList}s (the latter a union
 * list with unselectable section headers and "+ add" sentinel rows), the edit
 * form uses {@link FormRow} with inline validation, and the row editor is a
 * content-mode swap rather than an overlay.
 */
public class QuestEditorScreen extends UiScreen {

    /** This screen does not know the server's NPCs and factions, so their names come from their ids. */
    private static final DefinitionRegistry NOTHING_KNOWN = new DefinitionRegistry();

    private final QuestEditorScreenModel model = new QuestEditorScreenModel();
    private final EditorCatalog catalog;

    // LIST widgets
    private SelectableList<Quest, String> questList;
    private final SelectionModel<String> selection = new SelectionModel<>();
    private final ScrollState listScroll = new ScrollState();
    private EditBox filterField;
    private boolean filterHadFocus;
    private EditBox newIdField;
    private EditBox newTitleField;

    // EDIT widgets
    private final List<FormRow> fieldRows = new ArrayList<>();
    private SelectableList<Row, String> rowList;
    private final SelectionModel<String> rowSelection = new SelectionModel<>();
    private final ScrollState rowScroll = new ScrollState();
    /** Armed remove is bound to the selected row key. */
    private String armedRow;

    // Row-editor (add/edit objective|reward) drafts — survive rebuilds.
    private String rowType;
    private String rowTarget = "";
    /** What was typed for each type, so that looking through the types loses nothing. */
    private final java.util.Map<String, String> rowTargets = new java.util.HashMap<>();
    private String rowCount = "1";
    private String rowDescription = "";
    private boolean rowConsume;
    private String rowGuide = "";
    private int rowEditorFor = -2; // RowKind ordinal+index pair the drafts seed from
    private int rowEditorIdx = -2;

    private final PayloadBoundRequestId saveRequestId = new PayloadBoundRequestId();
    private final PayloadBoundRequestId deleteRequestId = new PayloadBoundRequestId();
    /** Definition ids bound to in-flight save/delete requests — revision updates are id-scoped. */
    private String pendingSaveId;
    private String pendingDeleteId;
    private String lastEchoed;

    /** A union row: section headers carry a null key (render, never select),
     * data rows carry "o<i>"/"r<i>", and the "+ add" sentinels "add-o"/"add-r". */
    private record Row(String key, String label) {}

    public QuestEditorScreen(List<Quest> quests, String selectId) {
        this(quests, selectId, 0L);
    }

    public QuestEditorScreen(List<Quest> quests, String selectId, long expectedRevision) {
        this(quests, selectId, expectedRevision, java.util.Map.of(), EditorCatalog.EMPTY);
    }

    public QuestEditorScreen(List<Quest> quests, String selectId, long expectedRevision,
                             java.util.Map<String, Long> revisions, EditorCatalog catalog) {
        super(Component.translatable("gui.storynpcs.quest_editor.quest_editor"));
        this.catalog = catalog;
        model.loadExpectedRevisions(revisions);
        if (selectId != null && !selectId.isBlank()) {
            model.recordRevisionHint(selectId, Math.max(0L, expectedRevision));
        }
        model.loadQuests(quests);
        if (selectId != null && !selectId.isBlank()) {
            try {
                model.beginEdit(NamespacedId.of(selectId));
            } catch (Exception e) {
                model.setStatus(tr("gui.storynpcs.quest_editor.malformed_quest_id_2", selectId), true);
            }
        }
    }

    public QuestEditorScreenModel getModel() { return model; }

    public void onSaveResult(UUID requestId, boolean success, String message, List<Quest> refreshed,
                             long committedRevision) {
        boolean saveResponse = saveRequestId.matchesCurrent(requestId);
        boolean deleteResponse = deleteRequestId.matchesCurrent(requestId);
        if (!saveResponse && !deleteResponse) return;
        // The response revision is authoritative on success AND on rejection
        // (the server echoes the current token), so the row's next save is not
        // stuck on a stale expectation after a lost response.
        String subjectId = saveResponse ? pendingSaveId : pendingDeleteId;
        if (subjectId != null) {
            model.recordCommittedRevision(subjectId, committedRevision);
        }
        model.onSaveResult(success, message, refreshed);
        if (saveResponse) saveRequestId.acknowledge(requestId);
        if (deleteResponse) deleteRequestId.acknowledge(requestId);
        // refresh the edit-fields if the server replaced our working copy view
        if (this.minecraft != null) rebuildWidgets();
    }

    @Override
    protected void onStatusExpired() {
        lastEchoed = null; // identical later results may echo again
    }

    private void syncStatus() {
        String msg = model.getStatusMessage();
        if (!msg.isEmpty() && !msg.equals(lastEchoed)) {
            lastEchoed = msg;
            var text = Component.literal(msg).withColor(model.isStatusError() ? UiTheme.DANGER : UiTheme.TEXT);
            // Beside the footer buttons there is only room for a few words.
            boolean fits = this.font.width(text) <= contentWidth() / 3;
            if (!fits) showNotice(text);
            echo(fits ? text : Component.empty(), 4000);
        }
    }

    @Override
    protected void initContent() {
        fieldRows.clear();
        if (model.getMode() == Mode.LIST) {
            initListMode();
        } else if (model.getRowKind() != RowKind.NONE) {
            initRowEditor();
        } else {
            initEditMode();
        }
    }

    // ── LIST mode ───────────────────────────────────────────────────────────

    private void initListMode() {
        filterField = new EditBox(this.font, contentRight() - 120, contentTop(), 120,
                UiTheme.BUTTON_H, Component.translatable("gui.storynpcs.quest_editor.filter"));
        filterField.setHint(Component.translatable("gui.storynpcs.quest_editor.filter_2"));
        filterField.setMaxLength(48);
        filterField.setValue(model.getListFilter());
        if (filterHadFocus || !model.getListFilter().isEmpty()) {
            filterField.setFocused(true);
            this.setFocused(filterField);
            filterField.moveCursorToEnd(false);
        }
        filterField.setResponder(v -> {
            filterHadFocus = true;
            model.setListFilter(v);
            refreshQuestRows();
        });
        addRenderableWidget(filterField);

        int listTop = contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_M;
        int barY = contentBottom() - UiTheme.BUTTON_H;
        questList = new SelectableList<>(contentLeft(), listTop, contentWidth(),
                Math.max(1, barY - listTop - UiTheme.PAD_S), UiTheme.ROW_H,
                q -> q.getId() != null ? q.getId().toString() : null,
                q -> Component.literal("§e" + q.getId() + " §7- §f"
                        + (q.getTitle() != null ? q.getTitle() : "")),
                selection, listScroll);
        questList.setOnActivate(q -> {
            if (q.getId() != null) {
                model.beginEdit(q.getId());
                rebuildWidgets();
            }
        });
        addRenderableWidget(questList);
        refreshQuestRows();

        // New-quest bar above the footer: the title, and an id for those who want their own.
        int titleW = contentWidth() * 3 / 5;
        newTitleField = new EditBox(this.font, contentLeft(), barY, titleW, UiTheme.BUTTON_H,
                Component.translatable("gui.storynpcs.quest_editor.title"));
        newTitleField.setHint(Component.translatable("gui.storynpcs.quest_editor.new_title"));
        newTitleField.setMaxLength(64);
        addRenderableWidget(newTitleField);

        int idX = contentLeft() + titleW + UiTheme.PAD_S;
        newIdField = new EditBox(this.font, idX, barY, contentRight() - idX, UiTheme.BUTTON_H,
                Component.translatable("gui.storynpcs.quest_editor.quest_id"));
        newIdField.setHint(Component.translatable("gui.storynpcs.quest_editor.id_optional"));
        newIdField.setMaxLength(64);
        addRenderableWidget(newIdField);

        addFooterAction(Component.translatable("gui.storynpcs.quest_editor.new"), b -> {
            String title = newTitleField.getValue().trim();
            String typedId = newIdField.getValue().trim();
            if (model.beginNew(model.newQuestId(typedId, title), title.isEmpty() ? typedId : title)) {
                newIdField.setValue("");
                rebuildWidgets();
            } else {
                lastEchoed = null; // the same answer may be needed again
                syncStatus();
            }
        });
        addFooterAction(Component.translatable("gui.storynpcs.quest_editor.close"), b -> onClose());
        setStatus(Component.translatable("gui.storynpcs.quest_editor.enter_or_double_click_a_quest")
                .withColor(UiTheme.TEXT_MUTED));
        syncStatus();
    }

    private void refreshQuestRows() {
        questList.setRows(model.getFilteredQuests());
    }

    // ── EDIT mode ───────────────────────────────────────────────────────────

    private void initEditMode() {
        Quest q = model.getEditing();
        int labelW = Math.min(64, contentWidth() / 5);
        int y = contentTop();

        if (model.isEditingNew()) {
            y = row(contentLeft(), y, contentWidth(), labelW, "ID",
                    "storynpcs:quest_id",
                    () -> q.getId() != null ? q.getId().toString() : "",
                    model::setQuestId,
                    FieldValidator.all(FieldValidator.required(tr("gui.storynpcs.quest_editor.quest_id_2")),
                            FieldValidator.namespacedOrBare()));
        }

        // Title + Repeat on one row.
        int repeatW = Math.min(120, contentWidth() / 3);
        int nextY = row(contentLeft(), y, contentWidth() - repeatW - UiTheme.PAD_M, labelW,
                tr("gui.storynpcs.quest_editor.title"), tr("gui.storynpcs.quest_editor.quest_title"),
                () -> q.getTitle() != null ? q.getTitle() : "", model::setTitle,
                FieldValidator.required("title"));
        addRenderableWidget(cycleBtn(
                () -> name("repeat", (q.getRepeatType() != null ? q.getRepeatType()
                        : Quest.RepeatType.NORMAL).name()),
                contentRight() - repeatW, y - 2, repeatW, () -> model.cycleRepeatType()));
        y = nextY;

        // Category + Description on one row.
        int catW = Math.min(170, contentWidth() / 3);
        nextY = row(contentLeft(), y, catW, labelW, tr("gui.storynpcs.quest_editor.category"), "optional",
                () -> q.getCategory() != null ? q.getCategory() : "", model::setCategory, null);
        row(contentLeft() + catW + UiTheme.PAD_M, y,
                Math.max(60, contentRight() - contentLeft() - catW - UiTheme.PAD_M),
                Math.min(70, contentWidth() / 5), tr("gui.storynpcs.quest_editor.description"), "optional",
                () -> shown(q.getDescription()), text -> model.setDescription(typed(text)), null);
        var secret = cycleBtn(() -> tr("gui.storynpcs.quest_editor." + (q.isSecret() ? "secret" : "listed")),
                contentRight() - repeatW, nextY - 2, repeatW, model::toggleSecret);
        secret.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.translatable("gui.storynpcs.quest_editor.secret.hint")));
        addRenderableWidget(secret);
        y = row(contentLeft(), nextY, contentWidth() - repeatW - UiTheme.PAD_M, labelW,
                tr("gui.storynpcs.quest_editor.when_done"), tr("gui.storynpcs.quest_editor.when_done.hint"),
                () -> shown(q.getCompletionText()), text -> model.setCompletionText(typed(text)), null);

        // Union objectives+rewards list: headers unselectable, "+ add" rows
        // selectable-and-activatable, data rows activate into the row editor.
        rowList = new SelectableList<>(contentLeft(), y, contentWidth(),
                Math.max(1, contentBottom() - y - UiTheme.PAD_S), UiTheme.ROW_H,
                Row::key, r -> Component.literal(r.label()), rowSelection, rowScroll);
        rowList.setOnActivate(this::activateRow);
        addRenderableWidget(rowList);
        refreshRowList();

        addFooterAction(Component.translatable("gui.storynpcs.quest_editor.save"), b -> save());
        addFooterAction(
                Component.literal(model.isDeleteArmed() ? tr("gui.storynpcs.quest_editor.sure") : tr("gui.storynpcs.quest_editor.delete")), b -> {
                    Quest cur = model.getEditing();
                    if (cur == null || cur.getId() == null) return;
                    if (model.confirmDeleteClick()) {
                        long revision = model.expectedRevision();
                        pendingDeleteId = cur.getId().toString();
                        UUID requestId = deleteRequestId.forPayload(
                                "quest-delete\n" + cur.getId() + "\n" + revision);
                        PacketDistributor.sendToServer(new ServerboundQuestDeletePayload(
                                cur.getId().toString(), revision, requestId));
                        model.setStatus(tr("gui.storynpcs.quest_editor.deleting"), false);
                    }
                    rebuildWidgets();
                    syncStatus();
                });
        addFooterAction(Component.literal(armedRow != null ? tr("gui.storynpcs.quest_editor.sure") : tr("gui.storynpcs.quest_editor.remove_row")), b -> {
            Row row = rowList.selectedRow();
            if (row == null || !isDataKey(row.key())) {
                if (armedRow != null) {
                    armedRow = null;
                    rebuildWidgets();
                }
                echo(Component.translatable("gui.storynpcs.quest_editor.select_an_objective_or_reward_row")
                        .withColor(UiTheme.TEXT_MUTED), 1600);
                return;
            }
            if (!row.key().equals(armedRow)) {
                armedRow = row.key();
                rebuildWidgets();
                return;
            }
            armedRow = null;
            if (row.key().startsWith("o")) {
                model.removeObjectiveRow(Integer.parseInt(row.key().substring(1)));
            } else {
                model.removeRewardRow(Integer.parseInt(row.key().substring(1)));
            }
            rebuildWidgets();
        });
        addFooterAction(Component.translatable("gui.storynpcs.quest_editor.back"), b -> {
            model.backToList();
            rebuildWidgets();
        });
        setStatus(Component.translatable("gui.storynpcs.quest_editor.select_a_row_enter_edits_it")
                .withColor(UiTheme.TEXT_MUTED));
        syncStatus();
    }

    private boolean isDataKey(String key) {
        return key != null && (key.startsWith("o") || key.startsWith("r"))
                && !key.startsWith("add");
    }

    private static boolean isCounted(OutsideKind kind) { return kind.measure() == OutsideKind.Measure.EVENTS; }

    private void refreshRowList() {
        Quest q = model.getEditing();
        List<QuestObjective> objs = q.getObjectives();
        List<QuestReward> rews = q.getRewards();
        List<Row> rows = new ArrayList<>(objs.size() + rews.size() + 4);
        rows.add(new Row(null, tr("gui.storynpcs.quest_editor.objectives_click_a_row_to_edit", objs.size())));
        for (int i = 0; i < objs.size(); i++) {
            QuestObjective o = objs.get(i);
            // The words of another mod's step can name the number themselves, such as "Reach level 10 in Mining".
            String count = OutsideMod.kind(o.getCustomType()).filter(kind -> !isCounted(kind)).isPresent() ? "" : " §ex" + o.getRequiredCount();
            rows.add(new Row("o" + i, "§f" + QuestText.objective(o, NOTHING_KNOWN, this::outsideName).getString()
                    + count));
        }
        rows.add(new Row("add-o", tr("gui.storynpcs.quest_editor.add_objective")));
        rows.add(new Row(null, tr("gui.storynpcs.quest_editor.rewards_click_a_row_to_edit", rews.size())));
        for (int i = 0; i < rews.size(); i++) {
            QuestReward r = rews.get(i);
            rows.add(new Row("r" + i, "§f" + QuestText.reward(r, NOTHING_KNOWN, this::outsideName).getString()));
        }
        rows.add(new Row("add-r", tr("gui.storynpcs.quest_editor.add_reward")));
        rowList.setRows(rows);
    }

    private java.util.Optional<Component> outsideName(OutsideKind kind, String target) {
        return catalog.outsideName(kind.id(), target).map(Component::literal);
    }

    private void activateRow(Row row) {
        String key = row.key();
        if ("add-o".equals(key)) {
            model.beginRowEdit(RowKind.OBJECTIVE, -1);
        } else if ("add-r".equals(key)) {
            model.beginRowEdit(RowKind.REWARD, -1);
        } else if (key != null && key.startsWith("o")) {
            model.beginRowEdit(RowKind.OBJECTIVE, Integer.parseInt(key.substring(1)));
        } else if (key != null && key.startsWith("r")) {
            model.beginRowEdit(RowKind.REWARD, Integer.parseInt(key.substring(1)));
        } else {
            return;
        }
        armedRow = null;
        rebuildWidgets();
    }

    private static final int MAX_TEXT = 4096;

    /** Line breaks as {@code \\n}, since a text box has one line. */
    private static String shown(String text) { return text == null ? "" : text.replace("\n", "\\n"); }
    private static String typed(String text) { return text.replace("\\n", "\n"); }

    private int row(int x, int y, int w, int labelW, String label, String hint,
                    java.util.function.Supplier<String> seed,
                    java.util.function.Consumer<String> responder, FieldValidator check) {
        FormRow formRow = new FormRow(this.font, Component.literal(label), Component.literal(hint));
        formRow.editBox().setMaxLength(MAX_TEXT);
        formRow.setValue(seed.get());
        String seeded = formRow.value();
        FieldValidator validator = check == null ? v -> null : check;
        boolean[] edited = {false};
        formRow.setValidator(v -> {
            // Only what the author typed is written back, never the text as this box shows it.
            edited[0] |= !v.equals(seeded);
            if (edited[0]) responder.accept(v);
            return validator.validate(v);
        });
        int nextY = formRow.layout(x, y, w, labelW);
        addRenderableWidget(formRow.editBox());
        fieldRows.add(formRow);
        return nextY;
    }

    // ── Row editor (add/edit objective|reward) ──────────────────────────────

    private void initRowEditor() {
        Quest q = model.getEditing();
        seedRowEditor(q);

        int w = Math.min(300, contentWidth());
        int x = contentLeft() + (contentWidth() - w) / 2;
        int labelW = Math.min(56, w / 4);
        int y = contentTop() + 14; // room for the heading line

        String kind = model.getRowKind() == RowKind.OBJECTIVE ? "objective" : "reward";
        addRenderableWidget(FlatButton.builder(
                Component.literal(tr("gui.storynpcs.quest_editor.type", name(kind, rowType))),
                b -> this.minecraft.setScreen(new PickerScreen(
                        Component.translatable("gui.storynpcs.quest_editor.choose_type"), this,
                        types(model.getRowKind(), catalog).stream()
                                .map(type -> new EditorCatalog.Entry(type, name(kind, type))).toList(),
                        rowType, false, false, false, picked -> {
                            rowTargets.put(rowType, rowTarget);
                            rowType = picked;
                            rowTarget = rowTargets.getOrDefault(rowType, "");
                        })))
                .bounds(x, y, w, UiTheme.BUTTON_H).build());
        y += UiTheme.BUTTON_H + UiTheme.PAD_M;

        if (QuestReward.Type.EXPERIENCE.name().equals(rowType)) {
            if (rowTarget.isBlank()) rowTarget = "xp"; // the amount says it all
        } else {
            var choices = targetChoices(rowType);
            int chooseW = choices == null ? 0 : 58;
            int rowY = y;
            y = row(x, y, w - chooseW - (chooseW > 0 ? UiTheme.PAD_S : 0), labelW,
                    tr("gui.storynpcs.quest_editor.target"), targetHint(rowType),
                    () -> rowTarget, v -> rowTarget = v,
                    FieldValidator.required(tr("gui.storynpcs.quest_editor.target")));
            if (choices != null) {
                addRenderableWidget(FlatButton.builder(Component.translatable("gui.storynpcs.quest_editor.choose"),
                        b -> this.minecraft.setScreen(new PickerScreen(
                                Component.literal(name(kind, rowType)), this, choices.get(), rowTarget,
                                false, true, false, picked -> rowTarget = picked)))
                        .bounds(x + w - chooseW, rowY - 2, chooseW, UiTheme.BUTTON_H).build());
            }
        }
        boolean isObjective = model.getRowKind() == RowKind.OBJECTIVE;
        var outside = OutsideMod.kind(rowType);
        if (outside.map(OutsideKind::hasAmount).orElse(true)) {
            String label = outside.isEmpty() || isCounted(outside.get()) ? tr("gui.storynpcs.quest_editor.count")
                    : tr(FormText.PREFIX + outside.get().formText() + ".value").trim();
            y = row(x, y, w / 2, labelW, label, "1+",
                    () -> rowCount, v -> rowCount = v,
                    v2 -> {
                        if (v2 == null || v2.isBlank()) return tr("gui.storynpcs.quest_editor.number_required");
                        try {
                            return Integer.parseInt(v2.trim()) < 1 ? tr("gui.storynpcs.quest_editor.must_be_1") : null;
                        } catch (NumberFormatException e) {
                            return tr("gui.storynpcs.quest_editor.not_a_whole_number");
                        }
                    });
        } else {
            rowCount = "1";
        }

        if (isObjective) {
            y = row(x, y, w, labelW, tr("gui.storynpcs.quest_editor.wording"), tr("gui.storynpcs.quest_editor.optional_shown_instead_of_the_automatic"),
                    () -> rowDescription, v -> rowDescription = v, v -> null);
            y = row(x, y, w, labelW, tr("gui.storynpcs.quest_editor.guide"), tr("gui.storynpcs.quest_editor.guide.hint"),
                    () -> rowGuide, v -> rowGuide = v, v -> QuestTargets.isGuide(v) ? null
                            : tr("gui.storynpcs.quest_editor.guide.unknown"));
            if (QuestObjective.Type.COLLECT_ITEM.name().equals(rowType)) {
                addRenderableWidget(cycleBtn(() -> rowConsume
                                ? tr("gui.storynpcs.quest_editor.items_taken_from_the_player") : tr("gui.storynpcs.quest_editor.items_player_keeps_them"),
                        x, y, w, () -> rowConsume = !rowConsume));
            }
        }
        addFooterAction(Component.translatable("gui.storynpcs.quest_editor.ok"), b -> {
            boolean invalid = false;
            for (FormRow r : fieldRows) {
                if (!r.validate()) invalid = true;
            }
            if (invalid) {
                echo(Component.translatable("gui.storynpcs.quest_editor.fix_the_highlighted_field_s")
                        .withColor(UiTheme.DANGER), 3000);
                return;
            }
            int count;
            try {
                count = Math.max(1, Integer.parseInt(rowCount.trim()));
            } catch (NumberFormatException e) {
                count = 1;
            }
            // Leaving the row editor: drafts must reseed on the next entry,
            // even for the same kind+index pair.
            rowEditorFor = -2;
            model.applyRowEdit(rowType, rowTarget, count, rowDescription, rowConsume, rowGuide);
            rebuildWidgets();
        });
        addFooterAction(Component.translatable("gui.storynpcs.quest_editor.cancel"), b -> {
            rowEditorFor = -2;
            model.cancelRowEdit();
            rebuildWidgets();
        });
        setStatus(Component.translatable("gui.storynpcs.quest_editor.click_the_type_to_change_it")
                .withColor(UiTheme.TEXT_MUTED));
        syncStatus();
    }

    /** What the author reads for a type, such as "Defeat a mob or NPC" for KILL_ENTITY. */
    private static String name(String group, String type) {
        var outside = OutsideMod.kind(type);
        if (outside.isPresent()) return tr(FormText.PREFIX + outside.get().formText());
        return tr("gui.storynpcs.quest_editor." + group + "." + type.toLowerCase(java.util.Locale.ROOT));
    }

    /** A list to choose the target from, or null for types whose targets this client does not know. */
    private java.util.function.Supplier<List<EditorCatalog.Entry>> targetChoices(String type) {
        if (!catalog.outside(type).isEmpty()) return () -> catalog.outside(type);
        return switch (type) {
            case "COLLECT_ITEM", "ITEM" -> () -> PickLists.entries(FormField.Source.ITEM, EditorCatalog.EMPTY);
            case "KILL_ENTITY" -> PickLists::mobs;
            case "TALK_TO_NPC" -> () -> catalog.of(FormField.Source.NPC);
            case "FACTION_POINTS" -> () -> catalog.of(FormField.Source.FACTION);
            case "TITLE" -> () -> catalog.of(FormField.Source.TITLE);
            default -> null;
        };
    }

    /** What the target field accepts for the selected type. */
    private static String targetHint(String type) {
        if (OutsideMod.kind(type).isPresent()) return tr("gui.storynpcs.quest_editor.target_hint.outside");
        return switch (type) {
            case "KILL_ENTITY" -> tr("gui.storynpcs.quest_editor.target_hint.kill_entity");
            case "COLLECT_ITEM", "ITEM" -> "minecraft:apple" + ("ITEM".equals(type) ? "" : " or #tag");
            case "VISIT_LOCATION" -> tr("gui.storynpcs.quest_editor.target_hint.visit_location");
            case "TALK_TO_NPC" -> tr("gui.storynpcs.quest_editor.target_hint.talk_to_npc");
            case "FACTION_POINTS" -> tr("gui.storynpcs.quest_editor.target_hint.faction_points");
            case "TITLE" -> tr("gui.storynpcs.quest_editor.target_hint.title");
            case "EXPERIENCE" -> tr("gui.storynpcs.quest_editor.target_hint.experience");
            case "COMMAND" -> tr("gui.storynpcs.quest_editor.target_hint.command");
            default -> tr("gui.storynpcs.quest_editor.any_text_progress_comes_from_dialogues");
        };
    }

    private void seedRowEditor(Quest q) {
        int kindOrd = model.getRowKind().ordinal();
        int idx = model.getRowIndex();
        if (kindOrd == rowEditorFor && idx == rowEditorIdx) return;
        rowEditorFor = kindOrd;
        rowEditorIdx = idx;
        rowTargets.clear();
        rowTarget = "";
        rowCount = "1";
        rowDescription = "";
        rowConsume = false;
        rowGuide = "";
        if (model.getRowKind() == RowKind.OBJECTIVE) {
            if (idx >= 0 && idx < q.getObjectives().size()) {
                QuestObjective o = q.getObjectives().get(idx);
                rowType = typeOf(o.getType(), QuestObjective.Type.CUSTOM, o.getCustomType());
                rowTarget = o.getTarget() != null ? o.getTarget() : "";
                rowCount = String.valueOf(o.getRequiredCount());
                rowDescription = o.getDescription() != null ? o.getDescription() : "";
                rowConsume = o.isConsume();
                rowGuide = o.getGuide();
            } else {
                rowType = QuestObjective.Type.KILL_ENTITY.name();
            }
        } else {
            if (idx >= 0 && idx < q.getRewards().size()) {
                QuestReward r = q.getRewards().get(idx);
                rowType = typeOf(r.getType(), QuestReward.Type.CUSTOM, r.getCustomType());
                rowTarget = r.getTarget() != null ? r.getTarget() : "";
                rowCount = String.valueOf(r.getAmount());
            } else {
                rowType = QuestReward.Type.ITEM.name();
            }
        }
    }

    /** Rows of another mod go by the id of their kind, so that each kind reads like a type of its own. */
    private static String typeOf(Enum<?> type, Enum<?> custom, String customType) {
        return type == custom && OutsideMod.kind(customType).isPresent() ? customType : type.name();
    }

    private static List<String> types(RowKind kind, EditorCatalog catalog) {
        boolean step = kind == RowKind.OBJECTIVE;
        List<String> types = new ArrayList<>();
        for (Enum<?> type : step ? QuestObjective.Type.values() : QuestReward.Type.values()) {
            if (type != QuestReward.Type.CUSTOM) types.add(type.name());
        }
        OutsideMod.allKinds().filter(k -> k.canBe(step ? OutsideKind.Use.STEP : OutsideKind.Use.REWARD))
                .map(OutsideKind::id).filter(catalog.outside()::containsKey).forEach(types::add);
        return types;
    }

    private void save() {
        boolean invalid = false;
        for (FormRow row : fieldRows) {
            if (!row.validate()) invalid = true;
        }
        if (invalid) {
            echo(Component.translatable("gui.storynpcs.quest_editor.fix_the_highlighted_field_s")
                    .withColor(UiTheme.DANGER), 3000);
            return;
        }
        String err = model.validateForSave();
        if (err != null) {
            model.setStatus(err, true);
            syncStatus();
            return;
        }
        model.setStatus(tr("gui.storynpcs.quest_editor.saving"), false);
        String submittedJson = model.saveJson();
        pendingSaveId = model.getEditing() != null && model.getEditing().getId() != null
                ? model.getEditing().getId().toString() : null;
        UUID requestId = saveRequestId.forPayload(submittedJson);
        PacketDistributor.sendToServer(new ServerboundQuestSavePayload(
                submittedJson, model.expectedRevision(), requestId));
        syncStatus();
    }

    // ── Rendering ───────────────────────────────────────────────────────────

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partial) {
        for (FormRow row : fieldRows) {
            row.render(g, mouseX, mouseY);
        }
        if (model.getMode() == Mode.LIST) {
            List<Quest> quests = model.getFilteredQuests();
            if (quests.isEmpty()) {
                renderEmpty(g, model.questCount() > 0
                        ? tr("gui.storynpcs.quest_editor.no_quests_match_the_filter")
                        : tr("gui.storynpcs.quest_editor.no_quests_defined_yet_create_one"));
            } else if (!model.getListFilter().isBlank()
                    && quests.size() < model.questCount()) {
                g.drawString(this.font, quests.size() + " of " + model.questCount(),
                        contentLeft(), contentTop() + 3, UiTheme.TEXT_MUTED);
            }
        } else if (model.getRowKind() != RowKind.NONE) {
            g.drawString(this.font, model.getRowKind() == RowKind.OBJECTIVE
                            ? tr("gui.storynpcs.quest_editor.edit_objective") : tr("gui.storynpcs.quest_editor.edit_reward"),
                    contentLeft(), contentTop() + 2, UiTheme.ACCENT);
        }
    }

    @Override
    public boolean isPauseScreen() { return true; }
}

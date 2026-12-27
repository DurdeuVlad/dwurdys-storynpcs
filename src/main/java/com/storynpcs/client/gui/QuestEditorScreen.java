package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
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
import com.storynpcs.domain.quest.QuestTime;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.QuestEditorScreenModel;
import com.storynpcs.editor.QuestEditorScreenModel.Mode;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.quest.PartForm;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.network.ServerboundQuestDeletePayload;
import com.storynpcs.network.ServerboundQuestSavePayload;
import com.storynpcs.runtime.quest.QuestText;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.PacketDistributor;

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
 * form uses {@link FormRow} with inline validation, and each row opens a
 * {@link QuestPartScreen}.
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
            var text = Component.literal(msg).withStyle(UiCompat.color(model.isStatusError() ? UiTheme.DANGER : UiTheme.TEXT));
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
            filterField.moveCursorToEnd();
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
                .withStyle(UiCompat.color(UiTheme.TEXT_MUTED)));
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
        int timeW = Math.min(110, contentWidth() / 4);
        y = row(contentLeft(), nextY, contentWidth() - repeatW - timeW - 2 * UiTheme.PAD_M, labelW,
                tr("gui.storynpcs.quest_editor.when_done"), tr("gui.storynpcs.quest_editor.when_done.hint"),
                () -> shown(q.getCompletionText()), text -> model.setCompletionText(typed(text)), null);
        row(contentRight() - repeatW - UiTheme.PAD_M - timeW, nextY, timeW, timeW / 2,
                tr("gui.storynpcs.quest_editor.time_limit"), tr("gui.storynpcs.quest_editor.time_limit.hint"),
                () -> q.getTimeLimitSeconds() > 0 ? QuestTime.text(q.getTimeLimitSeconds()) : "", model::setTimeLimit,
                text -> text.isBlank() || QuestTime.parse(text).isPresent() ? null
                        : tr("gui.storynpcs.quest_editor.time_limit.unknown"));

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
                        .withStyle(UiCompat.color(UiTheme.TEXT_MUTED)), 1600);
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
                .withStyle(UiCompat.color(UiTheme.TEXT_MUTED)));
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
        if (key == null) return;
        armedRow = null;
        boolean isNew = !isDataKey(key);
        int index = isNew ? -1 : Integer.parseInt(key.substring(1));
        if (key.startsWith("o") || key.equals("add-o")) {
            var step = isNew ? null : model.getEditing().getObjectives().get(index);
            openPart("objective", isNew, PartForm.of(step, catalog, QuestPartScreen.AIM),
                    changed -> model.putObjective(index, changed));
        } else {
            var reward = isNew ? null : model.getEditing().getRewards().get(index);
            openPart("reward", isNew, PartForm.of(reward, catalog), changed -> model.putReward(index, changed));
        }
    }

    private <T> void openPart(String kind, boolean isNew, PartForm<T> form, java.util.function.Consumer<T> onDone) {
        this.minecraft.setScreen(new QuestPartScreen<>(Component.translatable(
                "gui.storynpcs.quest_editor." + (isNew ? "new_" : "edit_") + kind), this, form, onDone));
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

    /** What the author reads for a type, such as "Can be done once" for NORMAL. */
    private static String name(String group, String type) {
        return tr("gui.storynpcs.quest_editor." + group + "." + type.toLowerCase(java.util.Locale.ROOT));
    }

    private void save() {
        boolean invalid = false;
        for (FormRow row : fieldRows) {
            if (!row.validate()) invalid = true;
        }
        if (invalid) {
            echo(Component.translatable("gui.storynpcs.quest_editor.fix_the_highlighted_field_s")
                    .withStyle(UiCompat.color(UiTheme.DANGER)), 3000);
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
        }
    }

    @Override
    public boolean isPauseScreen() { return true; }
}

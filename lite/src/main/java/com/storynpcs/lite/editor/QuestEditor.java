package com.storynpcs.lite.editor;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestSerde;
import com.storynpcs.editor.EditorRevisions;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.QuestEditorScreenModel;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.quest.PartForm;
import com.storynpcs.lite.window.Window;
import com.storynpcs.network.ClientboundQuestEditorOpenPayload;
import com.storynpcs.network.ClientboundQuestSaveResultPayload;
import com.storynpcs.network.EditorOpener;
import com.storynpcs.network.ServerboundQuestDeletePayload;
import com.storynpcs.network.ServerboundQuestSavePayload;
import com.storynpcs.runtime.quest.QuestText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/** The quest editor: the list of quests, and a form for one of them. */
final class QuestEditor extends FormWindow {
    static final String TEXT = "gui.storynpcs.quest_editor.";
    private static final int MAX_TEXT = 4096;

    private final QuestEditorScreenModel model = new QuestEditorScreenModel();
    private final PayloadBoundRequestId requestIds = new PayloadBoundRequestId();
    private final Runnable back;
    private final boolean single;
    private Fields.Input input = new Fields.Input();

    private QuestEditor(Desk desk, ClientboundQuestEditorOpenPayload payload) {
        super(desk);
        back = desk.wayBack();
        model.loadQuests(QuestSerde.fromJsonList(payload.questsJson()));
        model.loadExpectedRevisions(EditorRevisions.parse(payload.revisionsJson()));
        model.recordRevisionHint(payload.questId(), payload.revision());
        single = !payload.questId().isBlank() && model.beginEdit(NamespacedId.of(payload.questId()));
    }

    static void open(Desk desk, ClientboundQuestEditorOpenPayload payload) {
        desk.quests = new QuestEditor(desk, payload);
        desk.quests.show();
    }

    void onResult(ClientboundQuestSaveResultPayload result) {
        if (!requestIds.matchesCurrent(result.requestId())) return;
        requestIds.acknowledge(result.requestId());
        Quest edited = model.getEditing();
        model.onSaveResult(result.success(), result.message(), QuestSerde.fromJsonList(result.questsJson()));
        if (edited != null) model.recordCommittedRevision(edited.getId().toString(), result.revision());
        saved(result.success(), result.message());
    }

    @Override void show() {
        if (model.getMode() == QuestEditorScreenModel.Mode.EDIT) super.show();
        else list();
    }

    // ---- the list ----

    private void list() {
        Window window = new Window(desk.player, Component.translatable(TEXT + "quest_editor")).columns(2);
        sayStatus(window);
        List<Quest> quests = model.getFilteredQuests();
        if (quests.isEmpty()) {
            window.say(Component.translatable(TEXT + (model.questCount() == 0 ? "no_quests_defined_yet_create_one"
                    : "no_quests_match_the_filter")));
        }
        window.line("filter", Component.translatable(KEY + "picker.search"), model.getListFilter(), 64);
        window.line("title", Component.translatable(TEXT + "new_title"), "", 64);
        window.button(Component.translatable(KEY + "picker.search"), null, answer -> {
            model.setListFilter(answer.getText("filter"));
            list();
        });
        window.button(Component.translatable(TEXT + "new"), null, answer -> {
            String title = answer.getText("title");
            if (!model.beginNew(model.newQuestId("", title), title)) {
                say(Component.literal(model.getStatusMessage()), ChatFormatting.RED);
            }
            input = new Fields.Input();
            show();
        });
        for (Quest quest : quests) {
            window.button(Component.literal(quest.getTitle() == null || quest.getTitle().isBlank()
                    ? quest.getId().toString() : quest.getTitle()), Component.literal(quest.getId().toString()), answer -> {
                model.beginEdit(quest.getId());
                input = new Fields.Input();
                show();
            });
        }
        window.exit(Component.translatable(TEXT + "close"), this::closed).open();
    }

    // ---- one quest ----

    @Override Component title() { return Component.literal(model.getEditing().getTitle()); }
    @Override FormInput input() { return input; }
    @Override EditorCatalog catalog() { return EditorCatalog.EMPTY; }
    @Override boolean isDirty() { return model.isDirty(); }

    @Override Component closeLabel() {
        return single ? super.closeLabel() : Component.translatable(TEXT + "back");
    }

    @Override void closed() {
        if (!single && model.getMode() == QuestEditorScreenModel.Mode.EDIT) {
            model.backToList();
            list();
            return;
        }
        desk.quests = null;
        back.run();
    }

    @Override List<FormField> rows(boolean all) {
        Quest quest = model.getEditing();
        Fields rows = new Fields(TEXT);
        rows.note(FormText.literal(quest.getId().toString()));
        rows.text("title", 256, quest::getTitle, model::setTitle).required();
        rows.text("category", 256, quest::getCategory, model::setCategory);
        rows.paragraph("description", MAX_TEXT, quest::getDescription, model::setDescription);
        rows.paragraph("when_done", MAX_TEXT, quest::getCompletionText, model::setCompletionText);
        rows.choice("repeat", Fields.names(Quest.RepeatType.values()),
                value -> Fields.key(TEXT + "repeat." + value.toLowerCase(Locale.ROOT)),
                () -> (quest.getRepeatType() == null ? Quest.RepeatType.NORMAL : quest.getRepeatType()).name(),
                value -> model.setRepeatType(Quest.RepeatType.valueOf(value))).label(Fields.key("gui.storynpcs.lite.repeat"));
        return rows.rows();
    }

    @Override void buttons(Window window, Buttons add) {
        Quest quest = model.getEditing();
        var world = StoryNpcsAccess.require(desk.player).getRegistry();
        var others = StoryNpcsAccess.require(desk.player).getIntegrations();
        List<QuestObjective> objectives = quest.getObjectives();
        for (int i = 0; i < objectives.size(); i++) {
            int index = i;
            add.add(Component.translatable("gui.storynpcs.lite.objective", QuestText
                    .objective(objectives.get(i), world, others), objectives.get(i).getRequiredCount()), null, () -> editObjective(index));
        }
        add.add(Component.translatable("gui.storynpcs.lite.add_objective").withStyle(ChatFormatting.GREEN), null,
                () -> editObjective(-1));
        List<QuestReward> rewards = quest.getRewards();
        for (int i = 0; i < rewards.size(); i++) {
            int index = i;
            add.add(Component.translatable("gui.storynpcs.lite.reward", QuestText
                    .reward(rewards.get(i), world, others)), null, () -> editReward(index));
        }
        add.add(Component.translatable("gui.storynpcs.lite.add_reward").withStyle(ChatFormatting.GREEN), null,
                () -> editReward(-1));
        if (!model.isEditingNew()) {
            add.add(Component.translatable(TEXT + (model.isDeleteArmed() ? "sure" : "delete")).withStyle(ChatFormatting.RED),
                    null, this::delete);
        }
    }

    private void editObjective(int index) {
        QuestObjective step = index < 0 ? null : model.getEditing().getObjectives().get(index);
        new QuestPartEditor<>(desk, "objective_title", PartForm.of(step, partCatalog(), new PlayerAim(desk.player)),
                changed -> model.putObjective(index, changed),
                index < 0 ? null : () -> model.removeObjectiveRow(index), this::show).show();
    }

    private void editReward(int index) {
        QuestReward reward = index < 0 ? null : model.getEditing().getRewards().get(index);
        new QuestPartEditor<>(desk, "reward_title", PartForm.of(reward, partCatalog()),
                changed -> model.putReward(index, changed),
                index < 0 ? null : () -> model.removeRewardRow(index), this::show).show();
    }

    private EditorCatalog partCatalog() {
        return EditorCatalog.fromJson(EditorOpener.catalogJson(desk.player, StoryNpcsAccess.require(desk.player)));
    }

    @Override void save() {
        if (!input.isClean(rows(true))) {
            say(Component.translatable(TEXT + "fix_the_highlighted_field_s"), ChatFormatting.RED);
            return;
        }
        String problem = model.validateForSave();
        if (problem != null) {
            say(Component.literal(problem), ChatFormatting.RED);
            return;
        }
        String json = model.saveJson();
        desk.send(new ServerboundQuestSavePayload(json, model.expectedRevision(), requestIds.forPayload(json)));
    }

    private void delete() {
        if (model.confirmDeleteClick()) {
            String id = model.getEditing().getId().toString();
            desk.send(new ServerboundQuestDeletePayload(id, model.expectedRevision(), requestIds.forPayload("delete " + id)));
            if (single && model.getMode() == QuestEditorScreenModel.Mode.LIST) {
                closed();
                return;
            }
        }
        show();
    }
}

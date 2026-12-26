package com.storynpcs.lite.editor;

import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.editor.QuestEditorScreenModel;
import com.storynpcs.editor.QuestEditorScreenModel.RowKind;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.lite.window.Window;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/** One objective or reward of a quest. */
final class QuestRowEditor extends FormWindow {
    private static final String TEXT = QuestEditor.TEXT;
    private static final int MAX_COUNT = 1_000_000;

    private final QuestEditorScreenModel quest;
    private final RowKind kind;
    private final int index;
    private final EditorCatalog catalog;
    private final Runnable back;
    private final Fields.Input input = new Fields.Input();
    private String type;
    private String target = "";
    private int count = 1;
    private String wording = "";
    private boolean consume;
    private boolean changed;
    private boolean done;

    /** @param index -1 for a new one */
    QuestRowEditor(Desk desk, QuestEditorScreenModel quest, RowKind kind, int index, EditorCatalog catalog, Runnable back) {
        super(desk);
        this.quest = quest;
        this.kind = kind;
        this.index = index;
        this.catalog = catalog;
        this.back = back;
        type = kind == RowKind.OBJECTIVE ? QuestObjective.Type.KILL_ENTITY.name() : QuestReward.Type.ITEM.name();
        if (index < 0) return;
        if (kind == RowKind.OBJECTIVE) {
            QuestObjective objective = quest.getEditing().getObjectives().get(index);
            type = objective.getType().name();
            target = objective.getTarget();
            count = objective.getRequiredCount();
            wording = objective.getDescription();
            consume = objective.isConsume();
        } else {
            QuestReward reward = quest.getEditing().getRewards().get(index);
            type = reward.getType().name();
            target = reward.getTarget();
            count = reward.getAmount();
        }
        if (target == null) target = "";
    }

    private boolean isObjective() { return kind == RowKind.OBJECTIVE; }

    @Override Component title() {
        return Component.translatable("gui.storynpcs.lite." + (isObjective() ? "objective_title" : "reward_title"));
    }

    @Override FormInput input() { return input; }
    @Override EditorCatalog catalog() { return catalog; }
    @Override boolean isDirty() { return changed; }
    @Override boolean isDone() { return done; }
    @Override Component saveLabel() { return Component.translatable(TEXT + "ok"); }
    @Override Component closeLabel() { return Component.translatable(TEXT + "cancel"); }
    @Override void closed() { back.run(); }

    @Override List<FormField> rows(boolean all) {
        Fields rows = new Fields(TEXT);
        String group = TEXT + (isObjective() ? "objective." : "reward.");
        rows.choice("kind", isObjective() ? Fields.names(QuestObjective.Type.values()) : Fields.names(QuestReward.Type.values()),
                value -> Fields.key(group + value.toLowerCase(Locale.ROOT)), () -> type, value -> {
                    if (value.equals(type)) return;
                    type = value;
                    target = "";
                    changed = true;
                }).listed().label(Fields.key("gui.storynpcs.lite.kind"));
        Source source = source();
        if (source != null) {
            rows.pick("target", source, () -> target, this::setTarget).required().hint(hint());
        } else if (!isExperience()) {
            FormField row = rows.text("target", 256, () -> target, this::setTarget).required().hint(hint());
            if (type.equals("VISIT_LOCATION")) {
                row.side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> {
                    var at = desk.player.blockPosition();
                    setTarget(at.getX() + "," + at.getY() + "," + at.getZ());
                });
            }
        }
        rows.whole("count", 1, MAX_COUNT, () -> count, value -> {
            count = value;
            changed = true;
        });
        if (isObjective()) {
            rows.text("wording", 256, () -> wording, value -> {
                wording = value;
                changed = true;
            }).hint(Fields.key(TEXT + "optional_shown_instead_of_the_automatic"));
            if (type.equals("COLLECT_ITEM")) {
                rows.toggle("items_taken_from_the_player", () -> consume, value -> {
                    consume = value;
                    changed = true;
                });
            }
        }
        return rows.rows();
    }

    private boolean isExperience() { return type.equals("EXPERIENCE"); }

    private void setTarget(String value) {
        target = value.trim();
        changed = true;
    }

    private Source source() {
        return switch (type) {
            case "COLLECT_ITEM", "ITEM" -> Source.ITEM;
            case "KILL_ENTITY" -> Source.ENTITY;
            case "TALK_TO_NPC" -> Source.NPC;
            case "FACTION_POINTS" -> Source.FACTION;
            default -> null;
        };
    }

    private FormText hint() {
        return switch (type) {
            case "COLLECT_ITEM" -> FormText.literal("minecraft:apple, #minecraft:logs");
            case "ITEM" -> FormText.literal("minecraft:apple");
            case "CUSTOM" -> Fields.key(TEXT + "any_text_progress_comes_from_dialogues");
            default -> Fields.key(TEXT + "target_hint." + type.toLowerCase(Locale.ROOT));
        };
    }

    @Override void buttons(Window window, Buttons add) {
        if (index < 0) return;
        add.add(Component.translatable(TEXT + "remove_row").withStyle(ChatFormatting.RED), null, () -> {
            if (isObjective()) quest.removeObjectiveRow(index);
            else quest.removeRewardRow(index);
            back.run();
        });
    }

    @Override void save() {
        if (!input.isClean(rows(true))) {
            say(Component.translatable(TEXT + "fix_the_highlighted_field_s"), ChatFormatting.RED);
            return;
        }
        quest.beginRowEdit(kind, index);
        quest.applyRowEdit(type, isExperience() ? "xp" : target, count, wording, consume);
        done = true;
        back.run();
    }
}

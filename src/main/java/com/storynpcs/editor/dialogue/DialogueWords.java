package com.storynpcs.editor.dialogue;

import com.storynpcs.domain.check.DialogueCheck;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.role.NpcRoleKind;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;

import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;

import java.util.List;
import java.util.Locale;

/** Says in a few words what an answer does and when it is offered. */
final class DialogueWords {

    private DialogueWords() {}

    static FormText of(DialogueAction action, EditorCatalog catalog) {
        String target = action.getTarget() == null ? "" : action.getTarget();
        String value = action.getValue() == null || action.getValue().isBlank() ? "1" : action.getValue().trim();
        return switch (action.getType()) {
            case START_QUEST -> FormText.of("dialog.extra.start_quest", name(Source.QUEST, target, catalog));
            case ADVANCE_QUEST -> FormText.of("dialog.extra.advance_quest", name(Source.QUEST, target, catalog));
            case COMPLETE_QUEST -> FormText.of("dialog.extra.complete_quest", name(Source.QUEST, target, catalog));
            case ADJUST_FACTION -> FormText.of("dialog.extra.faction", name(Source.FACTION, target, catalog),
                    value.startsWith("-") ? value : "+" + value);
            case GIVE_ITEM -> FormText.of("dialog.extra.item", value, name(Source.ITEM, target, catalog));
            case EXECUTE_COMMAND -> FormText.of("dialog.extra.command");
            case PLAY_ANIMATION -> FormText.of("dialog.extra.animation", name(Source.ANIMATION, target, catalog));
            case GIVE_TITLE -> FormText.of("dialog.extra.title", name(Source.TITLE, target, catalog));
            case SHOW_LOOK -> FormText.of("dialog.extra.look", name(Source.SITE, target, catalog), value);
            case OPEN_BOARD -> FormText.of("dialog.extra.board", name(Source.BOARD, target, catalog));
            case OPEN_DUNGEON -> target.equals("random") ? FormText.of("dialog.extra.random_dungeon")
                    : FormText.of("dialog.extra.dungeon", name(Source.DUNGEON, target, catalog));
            case OPEN_ROLE -> FormText.of("dialog.extra.service", FormText.of("option.dialog_service."
                    + NpcRoleKind.parse(target).orElse(NpcRoleKind.AUTO).name().toLowerCase(Locale.ROOT)));
            case OPEN_DIALOGUE -> FormText.of("dialog.extra.other", name(Source.DIALOGUE, target, catalog));
            case CLOSE_DIALOGUE -> FormText.of("dialog.then.end");
            case CUSTOM -> outside(action.getCustomType(), target, "+" + value, catalog);
        };
    }

    static FormText of(DialogueCheck check, EditorCatalog catalog) {
        return FormText.of("dialog.extra.check", check.getId() == null ? "?" : name(Source.CHECK, check.getId().toString(), catalog),
                check.getDifficulty());
    }

    static FormText onlyIf(List<DialogueCondition> conditions, EditorCatalog catalog) {
        return FormText.of("dialog.extra.only_if",
                join(conditions.stream().map(condition -> of(condition, catalog)).distinct().toList()));
    }

    /** Answers are mostly told apart by the state of a quest, so that one is spelled out. */
    private static FormText of(DialogueCondition condition, EditorCatalog catalog) {
        if (condition.getType() == DialogueCondition.Type.CUSTOM) {
            String operator = condition.getOperator() == null ? "==" : condition.getOperator().trim();
            boolean number = OutsideMod.kind(condition.getCustomType())
                    .filter(kind -> kind.measure() == OutsideKind.Measure.NUMBER).isPresent();
            return outside(condition.getCustomType(), condition.getTarget(),
                    number ? operator + " " + condition.getValue() : operator.equals("!=") ? "!=" : "", catalog);
        }
        String type = condition.getType().name().toLowerCase(Locale.ROOT);
        if (condition.getType() != DialogueCondition.Type.QUEST_STATUS || condition.getValue() == null) {
            return FormText.of("option.condition." + type);
        }
        return FormText.of("!=".equals(condition.getOperator()) ? "dialog.extra.quest_not" : "dialog.extra.quest",
                name(Source.QUEST, condition.getTarget(), catalog),
                FormText.of("option.quest_status." + condition.getValue().trim().toLowerCase(Locale.ROOT)));
    }

    /** "Lifepath: skill level: Mining >= 20". */
    private static FormText outside(String kindId, String target, String amount, EditorCatalog catalog) {
        FormText label = OutsideMod.kind(kindId).map(kind -> FormText.of(kind.formText()))
                .orElseGet(() -> FormText.literal(kindId));
        String name = target.isBlank() ? "?" : catalog.outsideName(kindId, target).orElseGet(() -> readable(target));
        return FormText.of("dialog.extra.outside", label, amount.equals("!=") ? "!= " + name
                : amount.isEmpty() ? name : name + " " + amount);
    }

    private static String readable(String id) { return id.substring(id.indexOf(':') + 1).replace('_', ' '); }

    /** "a, b, c", or null for nothing. */
    static FormText join(List<FormText> parts) {
        return parts.stream().reduce((a, b) -> FormText.of("dialog.joined", a, b)).orElse(null);
    }

    private static Object name(Source source, String id, EditorCatalog catalog) {
        if (id.isBlank()) return "?";
        return catalog.labelOf(source, id).orElseGet(() -> readable(id));
    }
}

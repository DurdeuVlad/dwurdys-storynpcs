package com.storynpcs.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.storynpcs.domain.check.CheckBonus;
import com.storynpcs.domain.check.Dice;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Changes one value of a skill check by its path, such as {@code bonuses.2.amount}. A bonus has a short
 * form: {@code 2} for one that everybody has, or {@code 1 per 10 lifepath:skill_level lifepath:scholarship most 5}.
 */
final class CheckPath {

    private static final String DICE = "dice";
    private static final String DEFAULT = "default";
    private static final String PER = "per";
    private static final String MOST = "most";
    private static final ValuePath<SkillCheck> VALUES = new ValuePath<>(SkillCheck.class, "a skill check", CheckPath::read);

    private CheckPath() {}

    static SkillCheck set(SkillCheck check, String path, String value) {
        if (!path.equals(DICE)) return VALUES.set(check, path, value);
        // Here "none" means that nothing is rolled, so another word brings back the dice of the server.
        SkillCheck changed = check.copy();
        changed.setDice(value.equalsIgnoreCase(DEFAULT) ? "" : value);
        return changed;
    }

    static SkillCheck add(SkillCheck check, String path, String value) { return VALUES.add(check, path, value); }

    static SkillCheck remove(SkillCheck check, String path) { return VALUES.remove(check, path); }

    static List<String> suggest(@Nullable SkillCheck check, String typed) { return VALUES.suggest(check, typed); }

    static List<String> suggestValues(String path, boolean adding) {
        Class<?> type = VALUES.typeOf(path, adding);
        if (type == CheckBonus.class) {
            List<String> examples = new ArrayList<>(List.of("2", "1 per 5 level most 5", "1 per 10 lifepath:skill_level lifepath:"));
            words().stream().filter(word -> !word.equals("level")).forEach(word -> examples.add("1 per 10 " + word));
            return examples;
        }
        if (type == DialogueCondition.Type.class) return words();
        if (path.equals(DICE)) return List.of("1d20", "2d6", "3d6", "1d100", Dice.NONE_WORD, DEFAULT);
        if (path.equals("color")) return List.of("#FFD37F", "#8FD3FF");
        return adding ? List.of() : VALUES.suggestValues(path);
    }

    private static List<String> words() {
        return CheckBonus.NUMBERS.stream().filter(type -> type != DialogueCondition.Type.CUSTOM)
                .map(type -> type.name().toLowerCase(Locale.ROOT)).toList();
    }

    private static @Nullable JsonNode read(Class<?> type, String text) {
        if (type == NamespacedId.class) return ValuePath.object().textNode(text.contains(":") ? text : "storynpcs:" + text);
        if (type == int.class && text.matches("#[0-9a-fA-F]{6}")) {
            return ValuePath.object().numberNode(Integer.parseInt(text.substring(1), 16));
        }
        if (type != CheckBonus.class || text.isBlank() || text.startsWith("{")) return null;
        String[] words = text.split("\\s+");
        ObjectNode bonus = ValuePath.object().put("amount", PathWords.number(words[0].startsWith("+") ? words[0].substring(1) : words[0]));
        String from = null;
        String target = null;
        for (int i = 1; i < words.length; i++) {
            String word = words[i].toLowerCase(Locale.ROOT);
            if (word.equals(PER) || word.equals(MOST)) {
                if (i + 1 == words.length) throw new IllegalArgumentException("say a number after '" + word + "'");
                bonus.put(word, PathWords.number(words[++i]));
            } else if (from == null) {
                from = word;
            } else if (target == null) {
                target = words[i];
            } else {
                throw new IllegalArgumentException("'" + words[i] + "' is too much; write it like '1 per 5 level most 5'");
            }
        }
        if (from == null) {
            if (bonus.has(PER)) throw new IllegalArgumentException("say what it grows with, such as '1 per 5 level'");
            return bonus;
        }
        if (from.contains(":")) return bonus.put("from", DialogueCondition.Type.CUSTOM.name()).put("customType", from)
                .put("target", target == null ? "" : target);
        String word = from;
        DialogueCondition.Type number = Arrays.stream(DialogueCondition.Type.values())
                .filter(one -> one != DialogueCondition.Type.CUSTOM && CheckBonus.NUMBERS.contains(one) && one.name().equalsIgnoreCase(word))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("'" + word + "' is none of " + String.join(", ", words())
                        + ", or a number of another mod such as lifepath:skill_level"));
        bonus.put("from", number.name());
        return switch (number) {
            case LEVEL, PLAYER_LEVEL -> bonus;
            // Any item and any dungeon are fine without a name.
            case GEAR_LEVEL, DUNGEON -> bonus.put("target", target == null ? "*" : named(number, target));
            default -> {
                if (target == null) throw new IllegalArgumentException("'" + word + "' needs a name after it");
                yield bonus.put("target", named(number, target));
            }
        };
    }

    private static String named(DialogueCondition.Type type, String target) {
        return switch (type) {
            case SCOREBOARD -> target;
            case GEAR_LEVEL -> target.startsWith("#") || target.equals("*") ? target : PathWords.namespaced(target);
            default -> target.contains(":") || target.equals("*") ? target : "storynpcs:" + target;
        };
    }
}

package com.storynpcs.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.storynpcs.domain.quest.QuestReward;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Short ways to write what more than one kind of file has; see {@link ValuePath.Shorthand}. */
final class PathWords {

    private PathWords() {}

    /** To pick from while typing. */
    static List<String> rewards() {
        return Stream.concat(Stream.of("experience 100", "item minecraft:emerald 3"),
                Arrays.stream(QuestReward.Type.values()).skip(2).map(one -> one.name().toLowerCase(Locale.ROOT))).toList();
    }

    static JsonNode reward(String[] words) {
        QuestReward.Type type = word(QuestReward.Type.class, words[0]);
        ObjectNode reward = ValuePath.object().put("type", type.name());
        return switch (type) {
            case EXPERIENCE -> reward.put("target", "").put("amount", words.length > 1 ? number(words[1]) : 1);
            case COMMAND -> reward.put("target", rest(words, 1));
            default -> {
                if (words.length < 2) throw new IllegalArgumentException("name what it gives, such as 'item minecraft:emerald 3'");
                yield reward.put("target", namespaced(words[1])).put("amount", words.length > 2 ? number(words[2]) : 1);
            }
        };
    }

    static String rest(String[] words, int from) {
        return String.join(" ", Arrays.asList(words).subList(Math.min(from, words.length), words.length));
    }

    /** Ids without a namespace are Minecraft's, as everywhere else in the game. */
    static String namespaced(String id) { return id.contains(":") ? id : "minecraft:" + id; }

    static int number(String word) {
        if (!word.matches("-?[0-9]{1,9}")) throw new IllegalArgumentException("'" + word + "' is no number");
        return Integer.parseInt(word);
    }

    static <E extends Enum<E>> E word(Class<E> type, String word) {
        return Arrays.stream(type.getEnumConstants()).filter(one -> one.name().equalsIgnoreCase(word)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("'" + word + "' is none of "
                        + String.join(", ", Arrays.stream(type.getEnumConstants())
                                .map(one -> one.name().toLowerCase(Locale.ROOT)).toList())));
    }

    /** Ids, each with a number after it if there is more than one. */
    static ArrayNode squads(String[] words, int first) {
        var squads = ValuePath.object().putArray("squads");
        for (int i = first; i < words.length; i++) {
            ObjectNode squad = squads.addObject().put("id", namespaced(words[i]));
            if (i + 1 < words.length && words[i + 1].matches("[0-9]+")) squad.put("count", number(words[++i]));
        }
        return squads;
    }
}

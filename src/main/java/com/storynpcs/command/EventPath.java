package com.storynpcs.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.worldevent.CalendarDays;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventStart;
import com.storynpcs.domain.worldevent.WorldEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Changes one value of a world event by its path, such as {@code stages.2.enemies.1.count}. Entries
 * that are written often have a short form: {@code minecraft:zombie 5}, {@code every 60}, {@code here}.
 */
final class EventPath {

    private static final String HERE = "here";
    private static final String NUMBER = "-?[0-9]{1,8}(\\.[0-9]{1,6})?";

    private EventPath() {}

    private static ValuePath<WorldEvent> values(@Nullable EventPoint here) {
        return new ValuePath<>(WorldEvent.class, "an event", (type, text) -> read(type, text, here));
    }

    /** @param here where whoever types the command stands */
    static WorldEvent set(WorldEvent event, String path, String value, @Nullable EventPoint here) {
        return values(here).set(event, path, value);
    }

    static WorldEvent add(WorldEvent event, String path, String value, @Nullable EventPoint here) {
        return values(here).add(event, path, value);
    }

    static WorldEvent remove(WorldEvent event, String path) { return values(null).remove(event, path); }

    static List<String> suggest(@Nullable WorldEvent event, String typed) { return values(null).suggest(event, typed); }

    static List<String> suggestValues(String path, boolean adding) {
        ValuePath<WorldEvent> values = values(null);
        Class<?> type = values.typeOf(path, adding);
        if (type == EventPoint.class) return List.of(HERE);
        if (type == EventStart.class) {
            return List.of("every 60", "game_time 18:00", "real_time 20:00", "real_time 20:00 saturday sunday", "near");
        }
        if (type == EventStage.class) {
            return List.of("defeat minecraft:zombie 5", "survive 60 minecraft:zombie 20", "hold 30 minecraft:zombie 10",
                    "gather minecraft:wheat 64");
        }
        if (type == EventSquad.class) return List.of("minecraft:zombie 5", "minecraft:husk 5", "minecraft:pillager 5");
        if (type == QuestReward.class) {
            return Stream.concat(Stream.of("experience 100", "item minecraft:emerald 3"),
                    Arrays.stream(QuestReward.Type.values()).skip(2).map(one -> one.name().toLowerCase(Locale.ROOT))).toList();
        }
        if (type == CalendarDays.class) return List.of("12-20..01-06", "10-31", "02-14");
        return adding ? List.of() : values.suggestValues(path);
    }

    private static @Nullable JsonNode read(Class<?> type, String text, @Nullable EventPoint here) {
        if (text.isBlank() || text.startsWith("{") || text.startsWith("[")) return null;
        String[] words = text.split("\\s+");
        if (type == EventPoint.class) return point(text, words, here);
        if (type == EventStart.class) return start(words);
        if (type == EventStage.class) return stage(words);
        if (type == EventSquad.class) return squads(words, 0).path(0);
        if (type == QuestReward.class) return reward(words);
        if (type == ItemKind.class) return ValuePath.object().put("itemId", namespaced(words[0]));
        if (type == NamespacedId.class) return ValuePath.object().textNode(namespaced(text));
        if (type == CalendarDays.class) {
            CalendarDays days = CalendarDays.parse(words[0]).orElseThrow(() -> new IllegalArgumentException(
                    "days are written as 12-24 or 12-20..01-06, with the month first"));
            return ValuePath.object().put("from", days.from()).put("to", days.to()).put("name", rest(words, 1));
        }
        return null;
    }

    private static JsonNode point(String text, String[] words, @Nullable EventPoint here) {
        EventPoint at;
        if (text.equalsIgnoreCase(HERE)) {
            if (here == null) throw new IllegalArgumentException("'here' has no place");
            at = here;
        } else if (words.length == 3 && Arrays.stream(words).allMatch(word -> word.matches(NUMBER))) {
            at = new EventPoint(Double.parseDouble(words[0]), Double.parseDouble(words[1]), Double.parseDouble(words[2]));
        } else {
            throw new IllegalArgumentException("a place is 'here' or three numbers, such as 120 64 -35");
        }
        return ValuePath.object().put("x", at.x()).put("y", at.y()).put("z", at.z());
    }

    private static JsonNode start(String[] words) {
        ObjectNode start = ValuePath.object();
        EventStart.When when = word(EventStart.When.class, words[0]);
        start.put("when", when.name());
        if (words.length == 1) return start;
        switch (when) {
            case EVERY -> start.put("minutes", number(words[1]));
            case NEAR -> start.put("blocks", number(words[1]));
            case GAME_TIME, REAL_TIME -> {
                start.put("at", words[1]);
                for (int i = 2; i < words.length; i++) start.withArray("days").add(words[i].toUpperCase(Locale.ROOT));
            }
        }
        return start;
    }

    /** The goal, its number or item, and who comes. */
    private static JsonNode stage(String[] words) {
        ObjectNode stage = ValuePath.object();
        EventStage.Goal goal = word(EventStage.Goal.class, words[0]);
        stage.put("goal", goal.name());
        int next = 1;
        if (goal == EventStage.Goal.GATHER && words.length > next) {
            stage.putObject("item").put("itemId", namespaced(words[next++]));
        }
        if (words.length > next && words[next].matches("[0-9]+")) {
            stage.put(goal == EventStage.Goal.HOLD || goal == EventStage.Goal.GATHER ? "amount" : "seconds", number(words[next++]));
        }
        if (words.length > next) stage.set("enemies", squads(words, next));
        return stage;
    }

    /** Ids, each with a number after it if there is more than one. */
    private static com.fasterxml.jackson.databind.node.ArrayNode squads(String[] words, int first) {
        var squads = ValuePath.object().putArray("squads");
        for (int i = first; i < words.length; i++) {
            ObjectNode squad = squads.addObject().put("id", namespaced(words[i]));
            if (i + 1 < words.length && words[i + 1].matches("[0-9]+")) squad.put("count", number(words[++i]));
        }
        return squads;
    }

    private static JsonNode reward(String[] words) {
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

    private static String rest(String[] words, int from) {
        return String.join(" ", Arrays.asList(words).subList(Math.min(from, words.length), words.length));
    }

    /** Ids without a namespace are Minecraft's, as everywhere else in the game. */
    private static String namespaced(String id) { return id.contains(":") ? id : "minecraft:" + id; }

    private static int number(String word) {
        if (!word.matches("-?[0-9]{1,9}")) throw new IllegalArgumentException("'" + word + "' is no number");
        return Integer.parseInt(word);
    }

    private static <E extends Enum<E>> E word(Class<E> type, String word) {
        return Arrays.stream(type.getEnumConstants()).filter(one -> one.name().equalsIgnoreCase(word)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("'" + word + "' is none of "
                        + String.join(", ", Arrays.stream(type.getEnumConstants())
                                .map(one -> one.name().toLowerCase(Locale.ROOT)).toList())));
    }
}

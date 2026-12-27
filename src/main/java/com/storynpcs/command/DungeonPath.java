package com.storynpcs.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonDifficulty;
import com.storynpcs.domain.dungeon.DungeonPerson;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.dungeon.DungeonSpot;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.storynpcs.command.PathWords.namespaced;
import static com.storynpcs.command.PathWords.number;
import static com.storynpcs.command.PathWords.reward;
import static com.storynpcs.command.PathWords.word;

/**
 * Changes one value of a dungeon by its path, such as {@code rooms.2.enemies.1.count}. Places have
 * short forms for whoever stands in the building: {@code here}, {@code looking} and {@code marked}.
 */
final class DungeonPath {

    private static final String HERE = "here";
    private static final String LOOKING = "looking";
    private static final String MARKED = "marked";
    private static final String NUMBER = "-?[0-9]{1,8}(\\.[0-9]{1,6})?";

    /**
     * What the short words mean for whoever types the command, counted as the dungeon counts. Each is
     * null when it means nothing, such as outside of a dungeon.
     *
     * @param here    where they stand
     * @param looking the block they look at
     * @param marked  what they marked with the region wand
     */
    record Places(@Nullable DungeonSpot here, @Nullable EventPoint looking, @Nullable RegionArea marked) {
        static final Places NONE = new Places(null, null, null);
    }

    private DungeonPath() {}

    private static ValuePath<Dungeon> values(Places places) {
        return new ValuePath<>(Dungeon.class, "a dungeon", (type, text) -> read(type, text, places));
    }

    static Dungeon set(Dungeon dungeon, String path, String value, Places places) {
        return values(places).set(dungeon, path, value);
    }

    static Dungeon add(Dungeon dungeon, String path, String value, Places places) {
        return values(places).add(dungeon, path, value);
    }

    static Dungeon remove(Dungeon dungeon, String path) { return values(Places.NONE).remove(dungeon, path); }

    static List<String> suggest(@Nullable Dungeon dungeon, String typed) { return values(Places.NONE).suggest(dungeon, typed); }

    static List<String> suggestValues(String path, boolean adding) {
        ValuePath<Dungeon> values = values(Places.NONE);
        Class<?> type = values.typeOf(path, adding);
        if (type == DungeonSpot.class) return List.of(HERE);
        if (type == EventPoint.class) return List.of(HERE, LOOKING);
        if (type == RegionArea.class) return List.of(MARKED);
        if (type == DungeonRoom.class) {
            return List.of("defeat minecraft:zombie 5", "reach marked", "use looking", "use looking minecraft:tripwire_hook",
                    "survive 60 minecraft:zombie 20", "hold 30 marked minecraft:zombie 10");
        }
        if (type == DungeonDifficulty.class) return List.of("normal", "hard", "nightmare");
        if (type == EventSquad.class) return List.of("minecraft:zombie 5", "minecraft:husk 5", "minecraft:pillager 5");
        if (type == QuestReward.class) return PathWords.rewards();
        return adding ? List.of() : values.suggestValues(path);
    }

    private static @Nullable JsonNode read(Class<?> type, String text, Places places) {
        if (text.isBlank() || text.startsWith("{") || text.startsWith("[")) return null;
        String[] words = text.split("\\s+");
        if (type == DungeonSpot.class) return spot(text, words, places);
        if (type == EventPoint.class) return point(text, words, places);
        if (type == RegionArea.class) return area(text, words, places);
        if (type == DungeonRoom.class) return room(words, places);
        if (type == DungeonDifficulty.class) {
            return ValuePath.object().put("key", words[0]).put("name", Character.toUpperCase(words[0].charAt(0))
                    + words[0].substring(1).replace('_', ' '));
        }
        if (type == DungeonPerson.class) {
            ObjectNode person = ValuePath.object().put("npc", words[0]);
            person.set("at", spot(HERE, new String[0], places));
            return person;
        }
        if (type == EventSquad.class) return PathWords.squads(words, 0).path(0);
        if (type == QuestReward.class) return reward(words);
        if (type == ItemKind.class) return ValuePath.object().put("itemId", namespaced(words[0]));
        if (type == NamespacedId.class) return ValuePath.object().textNode(namespaced(text));
        return null;
    }

    private static <T> T known(@Nullable T place, String problem) {
        if (place == null) throw new IllegalArgumentException(problem);
        return place;
    }

    private static final String NOT_HERE = "'here' only works in the building: go there with /storynpcs dungeon build";
    private static final String NOT_LOOKING = "'looking' needs you to look at a block in the building, a few steps away";
    private static final String NOT_MARKED = "'marked' needs two corners in the building, marked with the region wand";

    private static double[] numbers(String[] words, int count, String how) {
        if (words.length != count || !Arrays.stream(words).allMatch(word -> word.matches(NUMBER))) {
            throw new IllegalArgumentException(how);
        }
        return Arrays.stream(words).mapToDouble(Double::parseDouble).toArray();
    }

    private static JsonNode spot(String text, String[] words, Places places) {
        DungeonSpot at;
        if (text.equalsIgnoreCase(HERE)) {
            at = known(places.here(), NOT_HERE);
        } else {
            double[] all = numbers(words, words.length == 4 ? 4 : 3,
                    "a place is 'here' or three numbers, such as 250 65 230; a fourth says which way to look");
            at = new DungeonSpot(all[0], all[1], all[2], all.length == 4 ? (float) all[3] : 0);
        }
        return ValuePath.object().put("x", at.x()).put("y", at.y()).put("z", at.z()).put("yaw", at.yaw());
    }

    private static JsonNode point(String text, String[] words, Places places) {
        EventPoint at;
        if (text.equalsIgnoreCase(HERE)) {
            DungeonSpot here = known(places.here(), NOT_HERE);
            at = new EventPoint(here.x(), here.y(), here.z());
        } else if (text.equalsIgnoreCase(LOOKING)) {
            at = known(places.looking(), NOT_LOOKING);
        } else {
            double[] all = numbers(words, 3, "a place is 'here', 'looking' or three numbers, such as 250 65 230");
            at = new EventPoint(all[0], all[1], all[2]);
        }
        return ValuePath.object().put("x", at.x()).put("y", at.y()).put("z", at.z());
    }

    private static JsonNode area(String text, String[] words, Places places) {
        RegionArea area;
        if (text.equalsIgnoreCase(MARKED)) {
            area = known(places.marked(), NOT_MARKED);
        } else {
            double[] all = numbers(words, 6, "an area is 'marked' or six whole numbers: x y z of one corner and of the other");
            area = new RegionArea((int) all[0], (int) all[1], (int) all[2], (int) all[3], (int) all[4], (int) all[5]);
        }
        return ValuePath.object().put("x1", area.x1()).put("y1", area.y1()).put("z1", area.z1())
                .put("x2", area.x2()).put("y2", area.y2()).put("z2", area.z2());
    }

    /** The goal, then its seconds, its place and who comes, in this order. */
    private static JsonNode room(String[] typed, Places places) {
        ObjectNode room = ValuePath.object();
        DungeonRoom.Goal goal = word(DungeonRoom.Goal.class, typed[0]);
        room.put("goal", goal.name());
        List<String> words = new ArrayList<>(Arrays.asList(typed).subList(1, typed.length));
        if (!words.isEmpty() && words.getFirst().matches("[0-9]+")) room.put("seconds", number(words.removeFirst()));
        if (!words.isEmpty() && words.getFirst().equalsIgnoreCase(MARKED)) room.set("area", area(words.removeFirst(), new String[0], places));
        if (!words.isEmpty() && words.getFirst().equalsIgnoreCase(LOOKING)) room.set("block", point(words.removeFirst(), new String[0], places));
        if (words.isEmpty()) return room;
        if (goal == DungeonRoom.Goal.USE) {
            room.putObject("item").put("itemId", namespaced(words.removeFirst()));
            if (!words.isEmpty()) room.put("itemCount", number(words.getFirst()));
        } else {
            room.set("enemies", PathWords.squads(words.toArray(String[]::new), 0));
        }
        return room;
    }
}

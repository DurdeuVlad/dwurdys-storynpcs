package com.storynpcs.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.storynpcs.domain.board.BoardTask;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.storynpcs.command.PathWords.namespaced;

/**
 * Changes one value of a quest board by its path, such as {@code tasks.2.mostCount}. A task has a short
 * form: {@code defeat minecraft:zombie,minecraft:husk 5-10} or {@code quest storynpcs:lost_ring}.
 */
final class BoardPath {

    private static final Pattern AMOUNT = Pattern.compile("([1-9][0-9]{0,5})(?:-([1-9][0-9]{0,5}))?");
    private static final String QUEST = "quest";

    private enum Verb {
        DEFEAT(QuestObjective.Type.KILL_ENTITY), COLLECT(QuestObjective.Type.COLLECT_ITEM),
        /** Collected and handed over. */
        BRING(QuestObjective.Type.COLLECT_ITEM),
        CRAFT(QuestObjective.Type.CRAFT_ITEM), FISH(QuestObjective.Type.FISH_ITEM),
        UPGRADE(QuestObjective.Type.UPGRADE_ITEM), USE(QuestObjective.Type.USE_BLOCK), DUNGEON(QuestObjective.Type.FINISH_DUNGEON),
        TALK(QuestObjective.Type.TALK_TO_NPC);

        private final QuestObjective.Type type;

        Verb(QuestObjective.Type type) { this.type = type; }
    }

    private BoardPath() {}

    /** @param board to tell the new task from the others; null where none can be added */
    private static ValuePath<QuestBoard> values(@Nullable QuestBoard board) {
        return new ValuePath<>(QuestBoard.class, "a board", (type, text) -> read(type, text, board));
    }

    static QuestBoard set(QuestBoard board, String path, String value) {
        return values(board).set(board, path, value);
    }

    static QuestBoard add(QuestBoard board, String path, String value) {
        QuestBoard changed = values(board).add(board, path, value);
        // One written in braces may leave it out.
        changed.getTasks().stream().filter(task -> task.getKey().isEmpty()).forEach(task -> task.setKey(changed.freeKey()));
        return changed;
    }

    static QuestBoard remove(QuestBoard board, String path) { return values(board).remove(board, path); }

    static List<String> suggest(@Nullable QuestBoard board, String typed) { return values(board).suggest(board, typed); }

    static List<String> suggestValues(String path, boolean adding) {
        ValuePath<QuestBoard> values = values(null);
        Class<?> type = values.typeOf(path, adding);
        if (type == BoardTask.class) {
            return List.of("defeat minecraft:zombie,minecraft:skeleton 5-10", "bring minecraft:wheat 16-32",
                    "collect minecraft:wheat 16-32", "craft minecraft:bread 4-8", "fish minecraft:cod 3-6", "upgrade * 1-3", "use minecraft:bell", "dungeon *", "talk storynpcs:",
                    QUEST + " storynpcs:");
        }
        if (type == QuestObjective.class) return List.of("defeat minecraft:zombie 5", "collect minecraft:wheat 16");
        if (type == QuestReward.class) return PathWords.rewards();
        return adding ? List.of() : values.suggestValues(path);
    }

    private static @Nullable JsonNode read(Class<?> type, String text, @Nullable QuestBoard board) {
        if (text.isBlank() || text.startsWith("{") || text.startsWith("[")) return null;
        String[] words = text.split("\\s+");
        if (type == BoardTask.class) return task(words, board);
        if (type == QuestObjective.class) return task(words, null).path("step");
        if (type == QuestReward.class) return PathWords.reward(words);
        if (type == ItemKind.class) return ValuePath.object().put("itemId", namespaced(words[0]));
        if (type == NamespacedId.class) return ValuePath.object().textNode(story(text));
        return null;
    }

    /** What to do, one or more targets with commas between them, and an amount or the least and the most. */
    private static ObjectNode task(String[] words, @Nullable QuestBoard board) {
        ObjectNode task = ValuePath.object();
        if (board != null) task.put("key", board.freeKey());
        if (words.length < 2) {
            throw new IllegalArgumentException("say what to do with what, such as 'defeat minecraft:zombie 5-10'");
        }
        if (words[0].equalsIgnoreCase(QUEST)) return task.put(QUEST, story(words[1]));
        Verb verb = Arrays.stream(Verb.values()).filter(one -> one.name().equalsIgnoreCase(words[0])).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("'" + words[0] + "' is none of " + QUEST + ", "
                        + String.join(", ", Arrays.stream(Verb.values()).map(one -> one.name().toLowerCase(Locale.ROOT)).toList())));
        List<String> targets = Arrays.stream(words[1].split(",")).filter(target -> !target.isEmpty())
                .map(target -> target.equals("*") ? target : verb == Verb.TALK || verb == Verb.DUNGEON ? story(target) : namespaced(target)).toList();
        if (targets.isEmpty()) throw new IllegalArgumentException("'" + words[1] + "' names nothing");
        ObjectNode step = task.putObject("step").put("id", "task").put("type", verb.type.name()).put("target", targets.getFirst());
        if (verb == Verb.BRING) step.put("consume", true);
        if (words.length > 2) {
            Matcher amount = AMOUNT.matcher(words[2]);
            if (!amount.matches()) throw new IllegalArgumentException("'" + words[2] + "' is no amount, such as 5 or 5-10");
            step.put("requiredCount", Integer.parseInt(amount.group(1)));
            if (amount.group(2) != null) task.put("mostCount", Integer.parseInt(amount.group(2)));
        }
        targets.stream().skip(1).forEach(target -> task.withArray("otherTargets").add(target));
        return task;
    }

    /** Quests and NPCs without a namespace are ours. */
    private static String story(String id) { return id.contains(":") ? id : "storynpcs:" + id; }
}

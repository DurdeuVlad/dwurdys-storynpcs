package com.storynpcs.domain.board;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestTargets;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.Function;

/**
 * Makes the tasks of a board. A task that came up is a quest without a file: its id says all there
 * is to know about it, so that everybody with the same id has the same quest and a party can do it
 * together. {@code storynpcs_board:<board>/<key>/<amount>-<target>-<period>}.
 */
public final class BoardRolls {

    /** Of the ids of all tasks from boards. Files can't use it. */
    public static final String NAMESPACE = "storynpcs_board";
    private static final String WRITTEN = "quest";
    public static final String STEP = "task";
    private static final int TRIES = 20;

    private BoardRolls() {}

    public static boolean isRoll(NamespacedId quest) {
        return quest != null && NAMESPACE.equals(quest.getNamespace());
    }

    private record Parts(NamespacedId board, String key, String roll) {}

    private static Optional<Parts> parts(NamespacedId quest) {
        if (!isRoll(quest)) return Optional.empty();
        String path = quest.getPath();
        int first = path.indexOf('/');
        int last = path.lastIndexOf('/');
        int middle = path.lastIndexOf('/', last - 1);
        if (first <= 0 || middle <= first) return Optional.empty();
        return NamespacedId.parse(path.substring(0, first) + ':' + path.substring(first + 1, middle))
                .map(board -> new Parts(board, path.substring(middle + 1, last), path.substring(last + 1)));
    }

    /** The board that a task is from. */
    public static Optional<NamespacedId> boardOf(NamespacedId quest) { return parts(quest).map(Parts::board); }

    /** The key of the template that a task was made from. */
    public static Optional<String> keyOf(NamespacedId quest) { return parts(quest).map(Parts::key); }

    // ---- by chance ----

    /**
     * Some tasks by chance, each from another template as long as there are enough of them.
     *
     * @param from  the templates to take, all of them usable
     * @param avoid tasks that the player has or had; another one of the same template comes last
     * @param period tells apart what comes up at different times, not negative
     * @param seed  the same seed gives the same tasks, with fewer templates too where they are left
     */
    public static List<NamespacedId> draw(NamespacedId board, List<BoardTask> from, Collection<NamespacedId> avoid,
                                          int count, long period, long seed) {
        List<NamespacedId> drawn = new ArrayList<>();
        List<String> used = new ArrayList<>(avoid.stream().map(quest -> keyOf(quest).orElse("")).toList());
        for (int round = 0; round < TRIES && drawn.size() < count; round++) {
            long salt = seed + 0x9E3779B97F4A7C15L * round;
            List<BoardTask> order = from.stream().sorted(Comparator
                    .<BoardTask>comparingInt(task -> used.contains(task.getKey()) ? 1 : 0)
                    .thenComparingDouble(task -> place(task, salt))).toList();
            for (BoardTask task : order) {
                if (drawn.size() >= count) break;
                // The first round takes each template once, also one that the player has already.
                NamespacedId quest = roll(board, task, period, random(task, salt + 1));
                if (drawn.contains(quest) || avoid.contains(quest)) continue;
                drawn.add(quest);
                used.add(task.getKey());
            }
        }
        return drawn;
    }

    private static SplittableRandom random(BoardTask task, long seed) {
        return new SplittableRandom(seed ^ task.getKey().hashCode() * 0x5851F42D4C957F2DL);
    }

    /** Sorted by it, the first of the tasks are a fair choice by their weights. */
    private static double place(BoardTask task, long seed) {
        return -Math.log(1 - random(task, seed).nextDouble()) / task.getWeight();
    }

    static NamespacedId roll(NamespacedId board, BoardTask task, long period, SplittableRandom random) {
        String roll;
        if (task.getQuest() != null) {
            roll = WRITTEN;
        } else {
            List<String> targets = task.targets();
            String target = targets.get(random.nextInt(targets.size()));
            roll = random.nextInt(task.leastCount(), task.highestCount() + 1) + "-" + mark(target);
        }
        return new NamespacedId(NAMESPACE, board.getNamespace() + '/' + board.getPath() + '/' + task.getKey()
                + '/' + roll + '-' + Long.toString(period, 36));
    }

    private static String mark(String target) { return Integer.toHexString(target.hashCode()); }

    // ---- the quest ----

    /**
     * The quest behind the id of a task.
     *
     * @param written what a quest file says, for tasks that are such a quest
     * @param names   what players call a target, blank when nobody has named it
     * @return empty when the board, the template, the target or the quest is gone
     */
    public static Optional<Quest> resolve(NamespacedId id, Function<NamespacedId, Optional<QuestBoard>> boards,
                                          Function<NamespacedId, Optional<Quest>> written,
                                          Function<String, String> names) {
        Parts parts = parts(id).orElse(null);
        if (parts == null) return Optional.empty();
        QuestBoard board = boards.apply(parts.board()).orElse(null);
        BoardTask task = board == null ? null : board.task(parts.key()).filter(BoardTask::isUsable).orElse(null);
        if (task == null) return Optional.empty();
        String[] roll = parts.roll().split("-");
        if (roll[0].equals(WRITTEN) != (task.getQuest() != null)) return Optional.empty();
        if (task.getQuest() != null) {
            return written.apply(task.getQuest()).map(quest -> asTask(quest, id, board));
        }
        if (roll.length < 2) return Optional.empty();
        String target = task.targets().stream().filter(one -> mark(one).equals(roll[1])).findFirst().orElse(null);
        if (target == null) return Optional.empty();
        try {
            return Optional.of(made(id, board, task, target, Integer.parseInt(roll[0]), names));
        } catch (NumberFormatException notOurs) {
            return Optional.empty();
        }
    }

    private static Quest asTask(Quest quest, NamespacedId id, QuestBoard board) {
        Quest copy = new Quest(id, quest.getTitle());
        copy.setDescription(quest.getDescription());
        copy.setCompletionText(quest.getCompletionText());
        copy.setCategory(board.getName());
        copy.setTimeLimitSeconds(quest.getTimeLimitSeconds());
        copy.setObjectives(quest.getObjectives() == null ? List.of() : quest.getObjectives());
        copy.setRewards(quest.getRewards() == null ? List.of() : quest.getRewards());
        copy.setSecret(true);
        return copy;
    }

    private static Quest made(NamespacedId id, QuestBoard board, BoardTask task, String target, int count,
                              Function<String, String> names) {
        QuestObjective step = task.getStep().copy();
        step.setId(STEP);
        step.setTarget(target);
        step.setRequiredCount(Math.max(1, count));
        String called = nameOf(target, names);
        step.setDescription(filled(step.getDescription(), called, count));
        String title = task.getTitle().isBlank() ? called : filled(task.getTitle(), called, count);
        Quest quest = new Quest(id, title.isBlank() ? board.getName() : title);
        quest.setDescription(filled(task.getDescription(), called, count));
        quest.setCategory(board.getName());
        quest.setTimeLimitSeconds(task.getTimeLimitSeconds());
        quest.setObjectives(List.of(step));
        quest.setRewards(task.getRewards().stream()
                .map(reward -> task.isRewardsGrow() ? grown(reward, count, task.leastCount()) : reward).toList());
        quest.setSecret(true);
        return quest;
    }

    private static QuestReward grown(QuestReward reward, int count, int least) {
        if (reward.getType() == QuestReward.Type.COMMAND || reward.getType() == QuestReward.Type.TITLE) return reward;
        QuestReward grown = reward.copy();
        grown.setAmount((int) Math.round((double) reward.getAmount() * count / least));
        return grown;
    }

    /** "Fishing: @target" is just "Fishing" when any catch will do. */
    private static String filled(String text, String target, int count) {
        String named = target.isEmpty() ? text.replace(": @target", "") : text;
        return named.replace("@target", target).replace("@count", Integer.toString(count));
    }

    /** What a target is called; for what has no name of its own, its id in words: "Wither skeleton". */
    static String nameOf(String target, Function<String, String> names) {
        String name = names.apply(target);
        if (name != null && !name.isBlank()) return name;
        if (target.equals(QuestTargets.ANY) || target.indexOf(',') >= 0) return "";
        String word = target.substring(Math.max(target.lastIndexOf(':'), target.lastIndexOf('/')) + 1)
                .replace("#", "").replace('_', ' ').replace('-', ' ').trim();
        return word.isEmpty() ? "" : word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1);
    }
}

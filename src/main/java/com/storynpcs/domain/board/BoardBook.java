package com.storynpcs.domain.board;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The rules of boards, on what one player has. Nothing here saves; whoever calls it holds the lock
 * of the player and saves when something changed.
 */
public final class BoardBook {

    public enum State { OPEN, BEGUN, DONE }

    /** Why something is not possible. */
    public enum Refusal { NO_SUCH_TASK, ALREADY_BEGUN, ALREADY_DONE, NO_SWAPS_LEFT, NOTHING_ELSE, NOT_BEGUN, NO_ROOM, CHEST_CLOSED }

    private final PlayerProgression player;
    private final QuestBoard board;
    private final BoardRecord record;
    private boolean changed;

    public BoardBook(PlayerProgression player, QuestBoard board) {
        this.player = player;
        this.board = board;
        this.record = player.getBoards().computeIfAbsent(board.getId(), id -> new BoardRecord());
    }

    public List<NamespacedId> tasks() { return List.copyOf(record.getTasks()); }

    /** Whether there is something to save. */
    public boolean isChanged() { return changed; }

    /** A task that failed can be begun again. */
    public State stateOf(NamespacedId task) {
        if (player.getPendingQuestCompletions().containsKey(task)) return State.BEGUN;
        QuestProgressState state = player.getQuests().get(task);
        return state == null ? State.OPEN : switch (state.getStatus()) {
            case IN_PROGRESS -> State.BEGUN;
            case COMPLETED -> State.DONE;
            case NOT_STARTED, FAILED -> State.OPEN;
        };
    }

    public int done() { return (int) record.getTasks().stream().filter(task -> stateOf(task) == State.DONE).count(); }

    /** How many tasks open the chest. */
    public int needed() {
        int all = record.getTasks().size();
        return board.getTasksForChest() == 0 ? all : Math.min(all, board.getTasksForChest());
    }

    /** How many chests wait to be opened, the one of now with them. */
    public int chests() { return board.getChest().isEmpty() ? 0 : record.getOldChests() + (isEarned() ? 1 : 0); }

    public boolean isChestOpened() { return record.isChestOpened(); }

    private boolean isEarned() { return !record.isChestOpened() && needed() > 0 && done() >= needed(); }

    public int swapsLeft() { return Math.max(0, board.getSwap().getMost() - record.getSwaps()); }

    public int swapPrice() { return board.getSwap().priceAfter(record.getSwaps()); }

    /**
     * Brings new tasks when it is time, and others for those that are gone.
     *
     * @param allowed which templates the player can get
     * @param exists  whether there is still a quest behind a task
     */
    public void refresh(BoardReset.Period now, Predicate<BoardTask> allowed, Predicate<NamespacedId> exists,
                           long chance) {
        long since = now.start().getEpochSecond();
        if (record.getSince() != since) {
            // Whoever finishes a task of yesterday today has done it for today.
            Predicate<NamespacedId> today = task -> board.isKeepBegun() && (stateOf(task) == State.BEGUN
                    || stateOf(task) == State.DONE && player.getQuests().get(task).getLastCompletedAtEpochMillis() >= now.start().toEpochMilli());
            long doneBefore = record.getTasks().stream().filter(task -> stateOf(task) == State.DONE && !today.test(task)).count();
            if (!record.isChestOpened() && needed() > 0 && doneBefore >= needed() && !board.getChest().isEmpty()) {
                record.setOldChests(record.getOldChests() + 1);
            }
            drop(today.negate());
            record.setSince(since);
            record.setSwaps(0);
            record.setChestOpened(false);
            changed = true;
        }
        changed |= drop(task -> stateOf(task) != State.DONE && !exists.test(task));
        for (int i = record.getTasks().size() - 1; i >= 0 && record.getTasks().size() > board.getTasksPerPlayer(); i--) {
            NamespacedId last = record.getTasks().get(i);
            if (stateOf(last) == State.OPEN) changed |= drop(last::equals);
        }
        int missing = board.getTasksPerPlayer() - record.getTasks().size();
        if (missing > 0) {
            long seed = board.isSameForEveryone() ? board.getId().toString().hashCode() * 0x2545F4914F6CDD1DL ^ since : chance;
            changed |= record.getTasks().addAll(draw(allowed, missing, seed));
        }
    }

    private List<NamespacedId> draw(Predicate<BoardTask> allowed, int count, long seed) {
        return BoardRolls.draw(board.getId(), board.getTasks().stream().filter(BoardTask::isUsable).filter(allowed).toList(),
                record.getTasks(), count, Math.max(0, record.getSince() / 60), seed);
    }

    /** Takes away all that the player has from a board. */
    public static boolean clear(PlayerProgression player, NamespacedId board) {
        BoardRecord record = player.getBoards().remove(board);
        if (record == null) return false;
        record.getTasks().forEach(task -> forget(player, task));
        return true;
    }

    private boolean drop(Predicate<NamespacedId> which) {
        List<NamespacedId> dropped = record.getTasks().stream().filter(which).toList();
        dropped.forEach(task -> forget(player, task));
        return record.getTasks().removeAll(dropped);
    }

    /** As if the player had never begun it. */
    private static void forget(PlayerProgression player, NamespacedId task) {
        player.getPendingQuestCompletions().remove(task);
        player.getDeliveredQuestRewards().remove(task);
        QuestProgressState had = player.getQuests().remove(task);
        if (had != null && had.getStatus() == QuestProgressState.Status.COMPLETED) {
            player.setPastBoardTasks(player.getPastBoardTasks() + 1);
        }
        if (had != null) player.setQuestRevision(player.getQuestRevision() + 1);
    }

    /** Whether the player can begin it. Beginning is starting the quest with that id. */
    public Optional<Refusal> checkBegin(NamespacedId task) {
        if (!record.getTasks().contains(task)) return Optional.of(Refusal.NO_SUCH_TASK);
        return switch (stateOf(task)) {
            case OPEN -> Optional.empty();
            case BEGUN -> Optional.of(Refusal.ALREADY_BEGUN);
            case DONE -> Optional.of(Refusal.ALREADY_DONE);
        };
    }

    /** Another task instead of one that is not begun. The price is a matter of the caller. */
    public Optional<Refusal> swap(NamespacedId task, Predicate<BoardTask> allowed, long chance) {
        Optional<Refusal> refusal = checkBegin(task);
        if (refusal.isPresent()) return refusal;
        if (swapsLeft() == 0) return Optional.of(Refusal.NO_SWAPS_LEFT);
        List<NamespacedId> other = draw(allowed, 1, chance);
        if (other.isEmpty()) return Optional.of(Refusal.NOTHING_ELSE);
        forget(player, task);
        record.getTasks().set(record.getTasks().indexOf(task), other.getFirst());
        record.setSwaps(record.getSwaps() + 1);
        changed = true;
        return Optional.empty();
    }

    /** Back to a task that is not begun; what was done of it is lost. */
    public Optional<Refusal> giveUp(NamespacedId task) {
        if (!record.getTasks().contains(task)) return Optional.of(Refusal.NO_SUCH_TASK);
        if (stateOf(task) != State.BEGUN || player.getPendingQuestCompletions().containsKey(task)) {
            return Optional.of(Refusal.NOT_BEGUN);
        }
        forget(player, task);
        changed = true;
        return Optional.empty();
    }

    /** Takes a task that another player shares; it takes the place of one that is not begun. */
    public Optional<Refusal> takeOver(NamespacedId task) {
        List<NamespacedId> mine = record.getTasks();
        if (mine.contains(task)) return checkBegin(task);
        for (int i = mine.size() - 1; i >= 0; i--) {
            if (stateOf(mine.get(i)) == State.OPEN) {
                forget(player, mine.get(i));
                mine.set(i, task);
                changed = true;
                return Optional.empty();
            }
        }
        return Optional.of(Refusal.NO_ROOM);
    }

    /** Marks a chest as opened, an old one first. The caller gives what is in it. */
    public Optional<Refusal> openChest() {
        if (chests() == 0) return Optional.of(Refusal.CHEST_CLOSED);
        if (record.getOldChests() > 0) record.setOldChests(record.getOldChests() - 1);
        else record.setChestOpened(true);
        changed = true;
        return Optional.empty();
    }
}

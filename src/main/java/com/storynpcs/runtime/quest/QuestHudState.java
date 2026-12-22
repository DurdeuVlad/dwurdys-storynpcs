package com.storynpcs.runtime.quest;

import net.minecraft.network.chat.Component;

import java.util.List;

/** What the on-screen quest tracker shows. The server decides, the client draws. */
public final class QuestHudState {

    public record Line(Component text, int current, int required) {
        public boolean done() {
            return current >= required;
        }
    }

    public record Entry(Component title, List<Line> lines) {
        public Entry {
            lines = List.copyOf(lines);
        }
    }

    /**
     * Marks above NPCs as this player sees them.
     *
     * @param closedQuests announced quests the player cannot start right now
     * @param turnIns      NPC definitions waiting for this player to come and talk
     */
    public record Marks(List<String> closedQuests, List<String> turnIns) {
        public static final Marks NONE = new Marks(List.of(), List.of());

        public Marks {
            closedQuests = List.copyOf(closedQuests);
            turnIns = List.copyOf(turnIns);
        }
    }

    private volatile List<Entry> entries = List.of();
    private volatile Marks marks = Marks.NONE;

    public List<Entry> entries() {
        return entries;
    }

    public Marks marks() {
        return marks;
    }

    public void set(List<Entry> next, Marks nextMarks) {
        entries = List.copyOf(next);
        marks = nextMarks;
    }

    public void clear() {
        set(List.of(), Marks.NONE);
    }
}

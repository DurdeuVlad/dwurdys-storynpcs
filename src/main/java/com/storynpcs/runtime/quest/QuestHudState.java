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

    private volatile List<Entry> entries = List.of();

    public List<Entry> entries() {
        return entries;
    }

    public void set(List<Entry> next) {
        entries = List.copyOf(next);
    }
}

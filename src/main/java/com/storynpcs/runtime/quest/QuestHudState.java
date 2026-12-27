package com.storynpcs.runtime.quest;

import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.network.ClientboundRewardChoicePayload;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Optional;

/** What the on-screen quest tracker shows. The server decides, the client draws. */
public final class QuestHudState {

    public record Line(Component text, int current, int required) {
        public boolean done() {
            return current >= required;
        }
    }

    /** @param endsAt the game time at which the quest fails, or 0 */
    public record Entry(Component title, List<Line> lines, long endsAt) {
        public Entry {
            lines = List.copyOf(lines);
        }

        public Entry(Component title, List<Line> lines) { this(title, lines, 0); }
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

    /**
     * An arrow under one line of the tracker.
     *
     * @param entry which quest of the tracker, from 0
     * @param line  which of its lines, from 0
     */
    public record Arrow(int entry, int line, GuideSpot spot) {}

    /** @param suggestion the only entry is no quest of the player, but one that starts nearby */
    public record Guide(List<Arrow> arrows, boolean suggestion) {
        public static final Guide NONE = new Guide(List.of(), false);

        public Guide {
            arrows = List.copyOf(arrows);
        }

        public Optional<GuideSpot> at(int entry, int line) {
            return arrows.stream().filter(a -> a.entry() == entry && a.line() == line)
                    .map(Arrow::spot).findFirst();
        }
    }

    private volatile Guide guide = Guide.NONE;
    private volatile List<Entry> entries = List.of();
    private volatile Marks marks = Marks.NONE;
    /** Rewards to pick from that the player has not seen yet, or null. */
    private volatile ClientboundRewardChoicePayload offer;

    public void offer(ClientboundRewardChoicePayload choice) { offer = choice; }

    /** @return the offer, once; null when there is none */
    public ClientboundRewardChoicePayload takeOffer() {
        var taken = offer;
        offer = null;
        return taken;
    }

    public List<Entry> entries() {
        return entries;
    }

    public Marks marks() {
        return marks;
    }

    public Guide guide() {
        return guide;
    }

    public void setGuide(Guide next) {
        guide = next;
    }

    public void set(List<Entry> next, Marks nextMarks) {
        entries = List.copyOf(next);
        marks = nextMarks;
    }

    public void clear() {
        set(List.of(), Marks.NONE);
        setGuide(Guide.NONE);
        offer = null;
    }
}

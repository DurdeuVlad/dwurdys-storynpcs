package com.storynpcs.domain.ranking;

import java.util.List;

/**
 * What one board shows.
 *
 * @param target what the ranking is about by its name, such as "Goblin Chief"; blank for nothing special
 */
public record RankingSheet(State state, RankingBy by, String target, RankingPeriod period, List<Line> lines) {

    public enum State {
        READY,
        /** Something has to be chosen first, or what was chosen is gone. */
        NOT_SET_UP,
        TURNED_OFF
    }

    public static final RankingSheet BLANK =
            new RankingSheet(State.READY, RankingBy.QUESTS, "", RankingPeriod.ALL_TIME, List.of());

    /** @param value as it is written on the board */
    public record Line(int place, String name, String value) {}

    public RankingSheet { lines = List.copyOf(lines); }
}

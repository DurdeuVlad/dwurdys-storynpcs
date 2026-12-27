package com.storynpcs.domain.ranking;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Players in the order of what they reached. Equal values share a place, and the next place stays empty. */
public record Ranking(List<Place> places) {

    public static final Ranking EMPTY = new Ranking(List.of());

    /** What somebody reached. */
    public record Score(String name, long value) {}

    public record Place(int place, String name, long value) {}

    public Ranking { places = List.copyOf(places); }

    /** @param lowestFirst for times, where less is better */
    public static Ranking of(List<Score> scores, boolean lowestFirst) {
        Comparator<Score> byValue = Comparator.comparingLong(Score::value);
        List<Score> sorted = scores.stream().filter(score -> score.value() > 0)
                .sorted((lowestFirst ? byValue : byValue.reversed())
                        .thenComparing(Score::name, String.CASE_INSENSITIVE_ORDER)).toList();
        List<Place> places = new ArrayList<>(sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            Score score = sorted.get(i);
            boolean shared = i > 0 && sorted.get(i - 1).value() == score.value();
            places.add(new Place(shared ? places.get(i - 1).place() : i + 1, score.name(), score.value()));
        }
        return new Ranking(places);
    }

    public List<Place> top(int count) { return places.subList(0, Math.min(count, places.size())); }

    /** Where in the list this player is, or -1. */
    public int indexOf(String name) {
        for (int i = 0; i < places.size(); i++) if (places.get(i).name().equalsIgnoreCase(name)) return i;
        return -1;
    }

    /** The nearest one who is really ahead of the player at this index, or null for the first place. */
    public Place nextAbove(int index) {
        for (int i = index - 1; i >= 0; i--) if (places.get(i).place() < places.get(index).place()) return places.get(i);
        return null;
    }
}

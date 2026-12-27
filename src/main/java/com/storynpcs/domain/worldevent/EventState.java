package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What is going on in one event right now, and what is left of the last time. Enemies are only
 * counted here: the ones in the world are made from the counts, so nothing is lost or doubled
 * when a chunk unloads or the server stops.
 */
@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY, getterVisibility = JsonAutoDetect.Visibility.NONE,
        isGetterVisibility = JsonAutoDetect.Visibility.NONE)
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public final class EventState {

    public enum Phase {
        NOT_RUNNING,
        /** Before a stage begins. */
        PAUSE,
        STAGE,
        /** Lost, and the enemies hold the place. */
        OCCUPIED
    }

    public enum Result { NONE, WON, LOST }

    /** For what a player is still owed something. */
    public enum Owed { WON, BEST, LOST, FREED }

    private static final long MINUTE = 60_000;

    public Phase phase = Phase.NOT_RUNNING;
    /** Of the last time. */
    public Result result = Result.NONE;
    /** Real time in milliseconds; 0 when it never happened. */
    public long endedAt;

    // ---- of the one that runs ----

    public String dimension = "";
    public EventPoint middle;
    /** The height of the middle is only a guess until somebody is there. */
    public boolean groundUnknown;
    public int stage;
    /** Ticks since the phase began, counted only while somebody is online. */
    public int phaseTicks;
    public int totalTicks;
    public int emptyTicks;
    public boolean somebodyCame;
    /** The most players at once since the stage began; it is as strong as for so many. */
    public int players = 1;
    /** For each squad how many are not beaten yet, and how many there are in all. */
    public List<Integer> left = new ArrayList<>();
    public List<Integer> total = new ArrayList<>();
    /** HOLD: ticks, GATHER: items, ESCORT: points of the route that were reached. */
    public int progress;
    public EventPoint caravan;
    /** Of the leader; 0 for all of it. */
    public float caravanHealth;

    /** What each player did, in points. */
    public Map<UUID, Double> helped = new LinkedHashMap<>();

    // ---- in between ----

    /** For each start of the file, the ticks since its time came last. */
    public List<Integer> waited = new ArrayList<>();
    /** Rewards for players who were not there to take them. */
    public Map<UUID, List<Owed>> owed = new LinkedHashMap<>();

    public boolean isRunning() { return phase == Phase.PAUSE || phase == Phase.STAGE; }

    public boolean isOccupied() { return phase == Phase.OCCUPIED; }

    /** Nothing worth a file. */
    public boolean isEmpty() {
        return phase == Phase.NOT_RUNNING && endedAt == 0 && owed.isEmpty() && waited.stream().allMatch(ticks -> ticks == 0);
    }

    public boolean isResting(int cooldownMinutes, long now) {
        return cooldownMinutes > 0 && endedAt != 0 && now - endedAt < cooldownMinutes * MINUTE;
    }

    public void help(UUID player, double points) {
        if (points > 0) helped.merge(player, points, Double::sum);
    }

    /** Everybody who helped, those who did the most first. */
    public List<UUID> helpers() {
        return helped.entrySet().stream().sorted(Map.Entry.<UUID, Double>comparingByValue(Comparator.reverseOrder()))
                .map(Map.Entry::getKey).toList();
    }

    public int left() { return left.stream().mapToInt(Integer::intValue).sum(); }

    public int total() { return total.stream().mapToInt(Integer::intValue).sum(); }

    /** Sends out the squads of a new stage. */
    public void muster(List<EventSquad> squads, EventGrowth growth, int players) {
        this.players = Math.max(1, players);
        left = new ArrayList<>();
        for (EventSquad squad : squads) left.add(size(squad, growth, this.players));
        total = new ArrayList<>(left);
    }

    /** More players came: the stage gets as strong as if they had been there from the beginning. */
    public void grow(List<EventSquad> squads, EventGrowth growth, int players) {
        if (players <= this.players) return;
        for (int i = 0; i < Math.min(squads.size(), left.size()); i++) {
            int more = size(squads.get(i), growth, players) - size(squads.get(i), growth, this.players);
            left.set(i, left.get(i) + more);
            total.set(i, total.get(i) + more);
        }
        this.players = players;
    }

    private static int size(EventSquad squad, EventGrowth growth, int players) {
        return squad.isFixed() ? squad.getCount() : growth.count(squad.getCount(), players);
    }

    /** The file may have changed since the squads came: whoever is no longer in it is gone. */
    public void fit(int squads) {
        while (left.size() > squads) left.remove(left.size() - 1);
        while (total.size() > squads) total.remove(total.size() - 1);
        while (left.size() < squads) left.add(0);
        while (total.size() < left.size()) total.add(0);
    }

    public void beaten(int squad) {
        if (squad < left.size() && left.get(squad) > 0) left.set(squad, left.get(squad) - 1);
    }
}

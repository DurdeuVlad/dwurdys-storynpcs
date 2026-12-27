package com.storynpcs.domain.worldevent;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** What each player after the first adds. Bosses grow by the rules of their own file instead. */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class EventGrowth {

    private static final int MAX_PERCENT = 1000;

    /** More enemies, and more to gather. */
    @JsonProperty
    private int countPercent = 50;

    @JsonProperty
    private int healthPercent = 10;

    @JsonProperty
    private int damagePercent;

    /** More players than this change nothing any more. */
    @JsonProperty
    private int maxPlayers = 10;

    public int getCountPercent() { return countPercent; }
    public void setCountPercent(int percent) { this.countPercent = Checks.number(percent, 0, MAX_PERCENT, "countPercent"); }

    public int getHealthPercent() { return healthPercent; }
    public void setHealthPercent(int percent) { this.healthPercent = Checks.number(percent, 0, MAX_PERCENT, "healthPercent"); }

    public int getDamagePercent() { return damagePercent; }
    public void setDamagePercent(int percent) { this.damagePercent = Checks.number(percent, 0, MAX_PERCENT, "damagePercent"); }

    public int getMaxPlayers() { return maxPlayers; }
    public void setMaxPlayers(int players) { this.maxPlayers = Checks.number(players, 1, 100, "maxPlayers"); }

    /** How many come when one player would meet {@code forOne}. */
    public int count(int forOne, int players) { return (int) Math.round(forOne * factor(countPercent, players)); }

    public double health(int players) { return factor(healthPercent, players); }

    public double damage(int players) { return factor(damagePercent, players); }

    private double factor(int percent, int players) {
        return 1 + Math.max(0, Math.min(players, maxPlayers) - 1) * percent / 100.0;
    }
}

package com.storynpcs.domain.boss;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * What makes an NPC a boss: attacks that players can see coming, phases, and a fight that grows with
 * the number of players and starts over when nobody is left. An NPC without it fights as ever.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class BossFight {

    public static final int MAX_PHASES = 12;
    public static final int MIN_ARENA = 4;
    public static final int MAX_ARENA = 128;
    public static final int MAX_PLAYERS = 100;

    @JsonProperty
    private boolean enabled = true;
    private Integer arenaRadius;
    private Integer startRadius;
    private Integer resetSeconds;
    private Integer healthPerPlayerPercent;
    private Integer damagePerPlayerPercent;
    private Integer maxCountedPlayers;
    private Boolean skipPhases;

    private String startLine;
    private String resetLine;
    private String music;

    private List<BossAttack> attacks = new ArrayList<>();
    private List<BossPhase> phases = new ArrayList<>();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    /** How far from its home the fight goes; 0 for no limit. */
    public Integer getArenaRadius() { return arenaRadius; }
    public void setArenaRadius(Integer arenaRadius) { this.arenaRadius = arenaRadius; }
    /** The fight begins when a player comes this near; 0 when only a blow or the faction begins it. */
    public Integer getStartRadius() { return startRadius; }
    public void setStartRadius(Integer startRadius) { this.startRadius = startRadius; }
    /** How long no fighter is left before the boss starts over; 0 when it never does. */
    public Integer getResetSeconds() { return resetSeconds; }
    public void setResetSeconds(Integer resetSeconds) { this.resetSeconds = resetSeconds; }
    /** More health for each fighter after the first. */
    public Integer getHealthPerPlayerPercent() { return healthPerPlayerPercent; }
    public void setHealthPerPlayerPercent(Integer percent) { this.healthPerPlayerPercent = percent; }
    public Integer getDamagePerPlayerPercent() { return damagePerPlayerPercent; }
    public void setDamagePerPlayerPercent(Integer percent) { this.damagePerPlayerPercent = percent; }
    public Integer getMaxCountedPlayers() { return maxCountedPlayers; }
    public void setMaxCountedPlayers(Integer maxCountedPlayers) { this.maxCountedPlayers = maxCountedPlayers; }
    /** Whether one huge blow may skip a phase. Otherwise the blow ends where the next phase begins. */
    public Boolean getSkipPhases() { return skipPhases; }
    public void setSkipPhases(Boolean skipPhases) { this.skipPhases = skipPhases; }
    public String getStartLine() { return startLine; }
    public void setStartLine(String startLine) { this.startLine = startLine; }
    public String getResetLine() { return resetLine; }
    public void setResetLine(String resetLine) { this.resetLine = resetLine; }
    public String getMusic() { return music; }
    public void setMusic(String music) { this.music = music; }
    /** For every phase, beside those of the phase itself. */
    public List<BossAttack> getAttacks() { return attacks; }
    public void setAttacks(List<BossAttack> attacks) {
        this.attacks = attacks != null ? new ArrayList<>(attacks) : new ArrayList<>();
    }
    public List<BossPhase> getPhases() { return phases; }
    public void setPhases(List<BossPhase> phases) {
        this.phases = phases != null ? new ArrayList<>(phases) : new ArrayList<>();
    }

    // ---- what counts in the fight ----

    public int arena() { return arenaRadius != null ? arenaRadius : 32; }
    /** Never beyond the arena, or a fight would begin with nobody in it. */
    public int startsWithin() {
        int radius = startRadius != null ? startRadius : 0;
        return arena() == 0 ? radius : Math.min(radius, arena());
    }
    public int resetTicks() { return 20 * (resetSeconds != null ? resetSeconds : 8); }
    public boolean resets() { return resetTicks() > 0; }
    public int healthPerPlayer() { return healthPerPlayerPercent != null ? healthPerPlayerPercent : 50; }
    public int damagePerPlayer() { return damagePerPlayerPercent != null ? damagePerPlayerPercent : 5; }
    public int countedPlayers() { return maxCountedPlayers != null ? maxCountedPlayers : 20; }
    public boolean showsEveryPhase() { return !Boolean.TRUE.equals(skipPhases); }

    /** @return 1 for one player */
    public double healthFactor(int players) { return factor(healthPerPlayer(), players); }

    public double damageFactor(int players) { return factor(damagePerPlayer(), players); }

    private double factor(int percent, int players) {
        return 1 + Math.max(0, Math.min(players, countedPlayers()) - 1) * percent / 100.0;
    }

    /** The phase at this place, or null when there are none. */
    public BossPhase phase(int index) {
        return phases.isEmpty() ? null : phases.get(Math.max(0, Math.min(phases.size() - 1, index)));
    }

    /**
     * A blow that stops exactly where the next phase begins can end a hair above it, because health
     * is no exact number. Without this the boss would stay there for ever, and nothing could hurt it.
     */
    private static final double ROUNDING = 0.001;

    /**
     * The phase that comes now: the next one if its time has come, otherwise the same. One at a
     * time, so that each is seen.
     */
    public int phaseAfter(int index, double healthPercent, long ticksInPhase) {
        if (index + 1 >= phases.size()) return index;
        BossPhase next = phases.get(index + 1);
        boolean due = next.getBelowHealthPercent() != null
                && healthPercent <= next.getBelowHealthPercent() + ROUNDING
                || next.getAfterSeconds() != null && ticksInPhase >= 20L * next.getAfterSeconds();
        return due ? index + 1 : index;
    }

    /** What the boss can do in a phase: its own attacks first, then those of the whole fight. */
    public List<BossAttack> attacksIn(int phase) {
        BossPhase now = phase(phase);
        if (now == null || now.getAttacks().isEmpty()) return attacks;
        if (attacks.isEmpty()) return now.getAttacks();
        List<BossAttack> all = new ArrayList<>(now.getAttacks());
        all.addAll(attacks);
        return all;
    }

    /** @throws RuntimeException with what is wrong */
    public void validate() {
        if (arenaRadius != null && arenaRadius != 0) check(arenaRadius, "arenaRadius", MIN_ARENA, MAX_ARENA);
        check(startRadius, "startRadius", 0, MAX_ARENA);
        check(resetSeconds, "resetSeconds", 0, 600);
        check(healthPerPlayerPercent, "healthPerPlayerPercent", 0, BossPhase.MAX_PERCENT);
        check(damagePerPlayerPercent, "damagePerPlayerPercent", 0, BossPhase.MAX_PERCENT);
        check(maxCountedPlayers, "maxCountedPlayers", 1, MAX_PLAYERS);
        BossAttack.checkText(startLine, "startLine");
        BossAttack.checkText(resetLine, "resetLine");
        if (music != null && !music.isBlank()) BossAttack.checkSound(music, "music");
        validateAttacks(attacks);
        if (phases.size() > MAX_PHASES) throw new IllegalStateException("more than " + MAX_PHASES + " phases");
        int health = 101;
        for (int i = 0; i < phases.size(); i++) {
            BossPhase phase = phases.get(i);
            try {
                if (phase == null) throw new IllegalStateException("is empty");
                phase.validate(i == 0);
                if (i > 0 && phase.getBelowHealthPercent() != null) {
                    if (phase.getBelowHealthPercent() >= health) {
                        throw new IllegalStateException("begins at " + phase.getBelowHealthPercent()
                                + " percent health, but a phase before it already begins at " + health);
                    }
                    health = phase.getBelowHealthPercent();
                }
            } catch (RuntimeException wrong) {
                throw new IllegalStateException("phase " + (i + 1) + " " + wrong.getMessage(), wrong);
            }
        }
    }

    static void validateAttacks(List<BossAttack> attacks) {
        if (attacks.size() > BossPhase.MAX_ATTACKS) {
            throw new IllegalStateException("more than " + BossPhase.MAX_ATTACKS + " attacks");
        }
        for (int i = 0; i < attacks.size(); i++) {
            if (attacks.get(i) == null) throw new IllegalStateException("attack " + (i + 1) + " is empty");
            attacks.get(i).validate();
        }
    }

    private static void check(Integer value, String name, int min, int max) {
        if (value != null && (value < min || value > max)) {
            throw new IllegalStateException("boss " + name + " must be from " + min + " to " + max + ", not " + value);
        }
    }
}

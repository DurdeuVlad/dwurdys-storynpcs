package com.storynpcs.domain.boss;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.storynpcs.domain.common.NamespacedId;

import java.util.ArrayList;
import java.util.List;

/**
 * A part of a boss fight. The first phase begins with the fight; each later one when the health of
 * the boss is down to {@code belowHealthPercent}, or {@code afterSeconds} after the phase before it
 * began, whichever is first. Phases come in their order and never go back.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class BossPhase {

    public static final int MAX_SECONDS = 3600;
    public static final int MAX_SHIELD_SECONDS = 60;
    public static final int MAX_PERCENT = 1000;
    public static final int MAX_PAUSE_TICKS = 1200;
    public static final int MAX_ATTACKS = 16;

    private String name;
    private Integer belowHealthPercent;
    private Integer afterSeconds;

    private String line;
    private NamespacedId animation;
    private String sound;
    private String music;
    private BossLook look;

    private String helper;
    private Integer helperCount;

    private Integer shieldSeconds;
    private Integer damagePercent;
    private Integer damageTakenPercent;
    private Integer pauseTicks;
    private List<BossAttack> attacks = new ArrayList<>();

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Integer getBelowHealthPercent() { return belowHealthPercent; }
    public void setBelowHealthPercent(Integer belowHealthPercent) { this.belowHealthPercent = belowHealthPercent; }
    public Integer getAfterSeconds() { return afterSeconds; }
    public void setAfterSeconds(Integer afterSeconds) { this.afterSeconds = afterSeconds; }
    /** What it says when the phase begins. */
    public String getLine() { return line; }
    public void setLine(String line) { this.line = line; }
    public NamespacedId getAnimation() { return animation; }
    public void setAnimation(NamespacedId animation) { this.animation = animation; }
    public String getSound() { return sound; }
    public void setSound(String sound) { this.sound = sound; }
    /** Plays for the fighters from here on; empty goes on with what was playing. */
    public String getMusic() { return music; }
    public void setMusic(String music) { this.music = music; }
    public BossLook getLook() { return look; }
    public void setLook(BossLook look) { this.look = look; }
    /** Who comes to help when the phase begins: an NPC of this server or a kind of mob. */
    public String getHelper() { return helper; }
    public void setHelper(String helper) { this.helper = helper; }
    public Integer getHelperCount() { return helperCount; }
    public void setHelperCount(Integer helperCount) { this.helperCount = helperCount; }
    /** For how long nothing hurts the boss when the phase begins. */
    public Integer getShieldSeconds() { return shieldSeconds; }
    public void setShieldSeconds(Integer shieldSeconds) { this.shieldSeconds = shieldSeconds; }
    public Integer getDamagePercent() { return damagePercent; }
    public void setDamagePercent(Integer damagePercent) { this.damagePercent = damagePercent; }
    public Integer getDamageTakenPercent() { return damageTakenPercent; }
    public void setDamageTakenPercent(Integer damageTakenPercent) { this.damageTakenPercent = damageTakenPercent; }
    /** Between the end of one attack and the beginning of the next. */
    public Integer getPauseTicks() { return pauseTicks; }
    public void setPauseTicks(Integer pauseTicks) { this.pauseTicks = pauseTicks; }
    public List<BossAttack> getAttacks() { return attacks; }
    public void setAttacks(List<BossAttack> attacks) {
        this.attacks = attacks != null ? new ArrayList<>(attacks) : new ArrayList<>();
    }

    // ---- what counts in the fight ----

    public int helpers() { return helper == null || helper.isBlank() ? 0 : helperCount != null ? helperCount : 2; }
    /** Long enough to notice the change, which is also when the boss cannot be rushed. */
    public int shieldTicks() { return 20 * (shieldSeconds != null ? shieldSeconds : 2); }
    public double damageDealt() { return (damagePercent != null ? damagePercent : 100) / 100.0; }
    public double damageTaken() { return (damageTakenPercent != null ? damageTakenPercent : 100) / 100.0; }
    public int pause() { return pauseTicks != null ? pauseTicks : 40; }

    /** @throws RuntimeException with what is wrong */
    void validate(boolean first) {
        check(belowHealthPercent, "belowHealthPercent", 1, 100);
        check(afterSeconds, "afterSeconds", 1, MAX_SECONDS);
        check(helperCount, "helperCount", 1, BossAttack.MAX_HELPERS);
        check(shieldSeconds, "shieldSeconds", 0, MAX_SHIELD_SECONDS);
        check(damagePercent, "damagePercent", 0, MAX_PERCENT);
        check(damageTakenPercent, "damageTakenPercent", 1, MAX_PERCENT);
        check(pauseTicks, "pauseTicks", 0, MAX_PAUSE_TICKS);
        BossAttack.checkText(name, "phase name");
        BossAttack.checkText(line, "phase line");
        if (sound != null && !sound.isBlank()) BossAttack.checkSound(sound, "phase sound");
        if (music != null && !music.isBlank()) BossAttack.checkSound(music, "phase music");
        if (helper != null && !helper.isBlank() && NamespacedId.parse(helper).isEmpty()) {
            throw new IllegalStateException("boss phase helper is not an id: '" + helper + "'");
        }
        if (!first && belowHealthPercent == null && afterSeconds == null) {
            throw new IllegalStateException("needs 'belowHealthPercent' or 'afterSeconds', or it never begins");
        }
        if (look != null) look.validate();
        BossFight.validateAttacks(attacks);
    }

    private static void check(Integer value, String name, int min, int max) {
        if (value != null && (value < min || value > max)) {
            throw new IllegalStateException(name + " must be from " + min + " to " + max + ", not " + value);
        }
    }
}

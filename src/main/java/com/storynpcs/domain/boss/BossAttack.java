package com.storynpcs.domain.boss;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.storynpcs.domain.ability.NpcAbility;
import com.storynpcs.domain.common.NamespacedId;

/**
 * One attack of a boss. Only the type is needed: what a file leaves out has a value that suits the
 * type, see the methods without {@code get}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BossAttack {

    /** What only some types use. */
    public enum Field { AIM, DAMAGE, RADIUS, ANGLE, LENGTH, WIDTH, COUNT, BLOCK, HELPER, DURATION, SHIELD, SPELL }

    public static final int MAX_WARNING_TICKS = 200;
    public static final int MAX_COOLDOWN_TICKS = 6000;
    public static final double MAX_DAMAGE = 1000;
    public static final double MIN_RADIUS = 0.5;
    public static final double MAX_RADIUS = 24;
    public static final double MAX_LENGTH = 32;
    public static final double MAX_WIDTH = 12;
    public static final double MAX_KNOCKBACK = 5;
    /** Every rock is a mark on the ground of every player nearby. */
    public static final int MAX_ROCKS = 40;
    public static final int MAX_HELPERS = 16;
    public static final int MAX_HELPERS_ALIVE = 32;
    public static final int MAX_DURATION_TICKS = 1200;
    public static final double MAX_SHIELD_HEALTH = 100_000;
    public static final int MAX_WEIGHT = 100;
    public static final double MAX_DISTANCE = 64;
    public static final int MAX_EFFECT_LEVEL = 10;
    public static final int MAX_TEXT = 256;

    private BossAttackType type;

    private Integer warningTicks;
    private Integer cooldownTicks;
    private Integer weight;
    private Double minDistance;
    private Double maxDistance;

    private BossAim aim;
    private Double damage;
    private Double radius;
    private Integer angle;
    private Double length;
    private Double width;
    private Integer count;
    private Double knockback;
    private String effect;
    private Integer effectTicks;
    private Integer effectLevel;

    private String helper;
    private Integer maxAlive;
    private Integer durationTicks;
    private Double shieldHealth;
    private Boolean whileHelpersLive;
    private String spell;
    private Integer spellLevel;

    private String block;
    private Integer color;
    private NamespacedId animation;
    private String sound;
    private String line;

    public BossAttack() {}

    public BossAttack(BossAttackType type) { this.type = type; }

    public BossAttackType getType() { return type; }
    public void setType(BossAttackType type) { this.type = type; }

    public Integer getWarningTicks() { return warningTicks; }
    public void setWarningTicks(Integer warningTicks) { this.warningTicks = warningTicks; }
    public Integer getCooldownTicks() { return cooldownTicks; }
    public void setCooldownTicks(Integer cooldownTicks) { this.cooldownTicks = cooldownTicks; }
    public Integer getWeight() { return weight; }
    public void setWeight(Integer weight) { this.weight = weight; }
    public Double getMinDistance() { return minDistance; }
    public void setMinDistance(Double minDistance) { this.minDistance = minDistance; }
    public Double getMaxDistance() { return maxDistance; }
    public void setMaxDistance(Double maxDistance) { this.maxDistance = maxDistance; }
    public BossAim getAim() { return aim; }
    public void setAim(BossAim aim) { this.aim = aim; }
    public Double getDamage() { return damage; }
    public void setDamage(Double damage) { this.damage = damage; }
    public Double getRadius() { return radius; }
    public void setRadius(Double radius) { this.radius = radius; }
    public Integer getAngle() { return angle; }
    public void setAngle(Integer angle) { this.angle = angle; }
    public Double getLength() { return length; }
    public void setLength(Double length) { this.length = length; }
    public Double getWidth() { return width; }
    public void setWidth(Double width) { this.width = width; }
    public Integer getCount() { return count; }
    public void setCount(Integer count) { this.count = count; }
    public Double getKnockback() { return knockback; }
    public void setKnockback(Double knockback) { this.knockback = knockback; }
    public String getEffect() { return effect; }
    public void setEffect(String effect) { this.effect = blankToNull(effect); }
    public Integer getEffectTicks() { return effectTicks; }
    public void setEffectTicks(Integer effectTicks) { this.effectTicks = effectTicks; }
    public Integer getEffectLevel() { return effectLevel; }
    public void setEffectLevel(Integer effectLevel) { this.effectLevel = effectLevel; }
    /** An NPC of this server, or a kind of mob such as {@code minecraft:skeleton}. */
    public String getHelper() { return helper; }
    public void setHelper(String helper) { this.helper = blankToNull(helper); }
    public Integer getMaxAlive() { return maxAlive; }
    public void setMaxAlive(Integer maxAlive) { this.maxAlive = maxAlive; }
    public Integer getDurationTicks() { return durationTicks; }
    public void setDurationTicks(Integer durationTicks) { this.durationTicks = durationTicks; }
    /** How much damage breaks the shield; 0 when only time does. */
    public Double getShieldHealth() { return shieldHealth; }
    public void setShieldHealth(Double shieldHealth) { this.shieldHealth = shieldHealth; }
    /** The shield is gone as soon as the last helper is. */
    public Boolean getWhileHelpersLive() { return whileHelpersLive; }
    public void setWhileHelpersLive(Boolean whileHelpersLive) { this.whileHelpersLive = whileHelpersLive; }
    /** A spell of another mod, such as {@code irons_spellbooks:fireball}. */
    public String getSpell() { return spell; }
    public void setSpell(String spell) { this.spell = blankToNull(spell); }
    public Integer getSpellLevel() { return spellLevel; }
    public void setSpellLevel(Integer spellLevel) { this.spellLevel = spellLevel; }
    public String getBlock() { return block; }
    public void setBlock(String block) { this.block = blankToNull(block); }
    public Integer getColor() { return color; }
    public void setColor(Integer color) { this.color = color; }
    public NamespacedId getAnimation() { return animation; }
    public void setAnimation(NamespacedId animation) { this.animation = animation; }
    /** {@code none} for no sound. */
    public String getSound() { return sound; }
    public void setSound(String sound) { this.sound = blankToNull(sound); }
    public String getLine() { return line; }
    public void setLine(String line) { this.line = blankToNull(line); }

    private static String blankToNull(String text) { return text == null || text.isBlank() ? null : text.trim(); }

    // ---- what counts in the fight ----

    /** Long enough to see it and walk out: a second and a half for the usual sizes. */
    public int warning() {
        if (warningTicks != null) return warningTicks;
        return switch (type) {
            case CIRCLE, CHARGE -> 30;
            case CONE -> 25;
            case ROCKS -> 35;
            case HELPERS, SPELL -> 20;
            case SHIELD -> 10;
        };
    }

    public int cooldown() {
        if (cooldownTicks != null) return cooldownTicks;
        return switch (type) {
            case CIRCLE, CONE, SPELL -> 120;
            case CHARGE -> 160;
            case ROCKS -> 240;
            case HELPERS -> 600;
            case SHIELD -> 500;
        };
    }

    /** How often it is picked, compared to the others. */
    public int chance() { return weight != null ? weight : 10; }

    public BossAim aimedAt() {
        if (aim != null && (aim != BossAim.SELF || type == BossAttackType.CIRCLE)) return aim;
        return type == BossAttackType.CIRCLE ? BossAim.SELF : BossAim.TARGET;
    }

    public double hurts() {
        if (damage != null) return damage;
        return switch (type) {
            case CIRCLE, CONE -> 8;
            case CHARGE -> 10;
            case ROCKS -> 6;
            case HELPERS, SHIELD, SPELL -> 0;
        };
    }

    /** Of the circle or of one rock; for the cone, how far it reaches. */
    public double size() {
        if (radius != null) return radius;
        return switch (type) {
            case CIRCLE -> 5;
            case CONE -> 8;
            case ROCKS -> 2;
            default -> 1;
        };
    }

    public int opening() { return angle != null ? angle : 90; }

    /** How far the boss runs; how far from it rocks fall or helpers appear. */
    public double reach() {
        if (length != null) return length;
        return switch (type) {
            case CHARGE -> 14;
            case ROCKS -> 12;
            default -> 6;
        };
    }

    public double breadth() { return width != null ? width : 3; }

    public int many() {
        if (count != null) return count;
        return type == BossAttackType.ROCKS ? 8 : 2;
    }

    public double pushes() {
        if (knockback != null) return knockback;
        return switch (type) {
            case CIRCLE, CHARGE -> 1;
            case CONE -> 0.6;
            default -> 0;
        };
    }

    public int effectFor() { return effectTicks != null ? effectTicks : 60; }

    /** Counted from 1, the way players read it on a potion. */
    public int effectStrength() { return effectLevel != null ? effectLevel : 1; }

    /** Never fewer than come at once. */
    public int mostAlive() { return Math.max(many(), maxAlive != null ? maxAlive : 4); }

    public int lasts() { return durationTicks != null ? durationTicks : 120; }

    public double shieldStrength() { return shieldHealth != null ? shieldHealth : 0; }

    public boolean endsWithHelpers() { return Boolean.TRUE.equals(whileHelpersLive); }

    /** Counted from 1, as players read it on a scroll. */
    public int spellStrength() { return spellLevel != null ? spellLevel : 1; }

    public String fallingBlock() { return block != null ? block : "minecraft:cobblestone"; }

    public int markColor() { return color != null ? color : 0xFF3B1F; }

    public NamespacedId plays() { return animation != null ? animation : type.animation(); }

    public String heard() { return sound != null ? sound : type.sound(); }

    /** Whether it makes sense at this distance from the boss to its target. */
    public boolean fitsDistance(double distance) {
        if (minDistance != null && distance < minDistance) return false;
        if (maxDistance != null) return distance <= maxDistance;
        return switch (type) {
            // Nobody has to step out of a circle that nobody stands in.
            case CIRCLE -> aimedAt() != BossAim.SELF || distance <= size() + 1;
            case CONE -> distance <= size();
            case CHARGE -> minDistance != null ? distance <= reach() : distance >= 3 && distance <= reach();
            default -> true;
        };
    }

    /** @throws IllegalStateException with what is wrong */
    public void validate() {
        if (type == null) throw new IllegalStateException("a boss attack needs a 'type'");
        check(warningTicks, "warningTicks", 0, MAX_WARNING_TICKS);
        check(cooldownTicks, "cooldownTicks", 0, MAX_COOLDOWN_TICKS);
        check(weight, "weight", 1, MAX_WEIGHT);
        check(minDistance, "minDistance", 0, MAX_DISTANCE);
        check(maxDistance, "maxDistance", 0, MAX_DISTANCE);
        check(damage, "damage", 0, MAX_DAMAGE);
        check(radius, "radius", MIN_RADIUS, MAX_RADIUS);
        check(angle, "angle", 10, 360);
        check(length, "length", 2, MAX_LENGTH);
        check(width, "width", 1, MAX_WIDTH);
        check(count, "count", 1, type == BossAttackType.HELPERS ? MAX_HELPERS : MAX_ROCKS);
        check(knockback, "knockback", 0, MAX_KNOCKBACK);
        check(effectTicks, "effectTicks", 1, MAX_DURATION_TICKS);
        check(effectLevel, "effectLevel", 1, MAX_EFFECT_LEVEL);
        check(maxAlive, "maxAlive", 1, MAX_HELPERS_ALIVE);
        check(durationTicks, "durationTicks", 1, MAX_DURATION_TICKS);
        check(shieldHealth, "shieldHealth", 0, MAX_SHIELD_HEALTH);
        check(color, "color", 0, 0xFFFFFF);
        if (type == BossAttackType.HELPERS && helper == null) {
            throw new IllegalStateException(owner() + "needs a 'helper', such as minecraft:skeleton or an NPC of yours");
        }
        check(spellLevel, "spellLevel", 1, NpcAbility.MAX_SPELL_LEVEL);
        if (type == BossAttackType.SPELL && spell == null) {
            throw new IllegalStateException(owner() + "needs a 'spell', such as irons_spellbooks:fireball");
        }
        checkId(effect, "effect");
        checkId(spell, "spell");
        checkId(helper, "helper");
        checkId(block, "block");
        checkSound(sound, "sound");
        checkText(line, "line");
    }

    @JsonIgnore
    private String owner() { return "boss attack " + type + " "; }

    private void check(Number value, String name, double min, double max) {
        if (value != null && !(value.doubleValue() >= min && value.doubleValue() <= max)) {
            throw new IllegalStateException(owner() + name + " must be from " + plain(min) + " to " + plain(max)
                    + ", not " + value);
        }
    }

    static String plain(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }

    private void checkId(String id, String name) {
        if (id != null && NamespacedId.parse(id).isEmpty()) {
            throw new IllegalStateException(owner() + name + " is not an id: '" + id + "'");
        }
    }

    static void checkSound(String sound, String name) {
        if (sound != null && !sound.equals("none") && NamespacedId.parse(sound).isEmpty()) {
            throw new IllegalStateException("boss " + name + " is not a sound: '" + sound + "'");
        }
    }

    static void checkText(String text, String name) {
        if (text != null && text.length() > MAX_TEXT) {
            throw new IllegalStateException("boss " + name + " is longer than " + MAX_TEXT + " characters");
        }
    }
}

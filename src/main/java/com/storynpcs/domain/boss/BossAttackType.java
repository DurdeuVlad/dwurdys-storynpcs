package com.storynpcs.domain.boss;

import com.storynpcs.domain.common.NamespacedId;

import java.util.EnumSet;
import java.util.Set;

import static com.storynpcs.domain.boss.BossAttack.Field;

/** What a boss can do in a fight. Each type comes with values that make a fair attack when a file names nothing else. */
public enum BossAttackType {
    /** Hits everybody in a circle, around the boss or where somebody stood. */
    CIRCLE("slam_ready", "slam", "minecraft:entity.generic.explode", EnumSet.of(Field.AIM, Field.DAMAGE, Field.RADIUS)),
    /** Hits everybody in front of the boss. */
    CONE("roar_ready", "roar", "minecraft:entity.ravager.roar", EnumSet.of(Field.AIM, Field.DAMAGE, Field.RADIUS, Field.ANGLE)),
    /** The boss runs along a line and hits everybody in its way. */
    CHARGE("charge_ready", "charge", "minecraft:entity.ravager.step", EnumSet.of(Field.AIM, Field.DAMAGE, Field.LENGTH, Field.WIDTH)),
    /** Rocks fall on the fighters and around them. */
    ROCKS("call_down", "slam", "minecraft:entity.generic.explode",
            EnumSet.of(Field.DAMAGE, Field.RADIUS, Field.LENGTH, Field.COUNT, Field.BLOCK)),
    /** Calls NPCs or mobs to help. */
    HELPERS("call_down", null, "minecraft:entity.evoker.prepare_summon", EnumSet.of(Field.HELPER, Field.COUNT, Field.LENGTH)),
    /** Nothing hurts the boss for a while. */
    SHIELD("guard_up", null, "minecraft:block.beacon.activate", EnumSet.of(Field.DURATION, Field.SHIELD)),
    /** Casts a spell of another mod. It is no mark: the spell shows itself. */
    SPELL("call_down", null, "none", EnumSet.of(Field.AIM, Field.SPELL));

    private final NamespacedId animation;
    private final NamespacedId strike;
    private final String sound;
    private final Set<Field> fields;

    BossAttackType(String animation, String strike, String sound, Set<Field> fields) {
        this.animation = NamespacedId.of("storynpcs", animation);
        this.strike = strike == null ? null : NamespacedId.of("storynpcs", strike);
        this.sound = sound;
        this.fields = fields;
    }

    /** What the boss plays while it warns, unless the author chose something else. */
    public NamespacedId animation() { return animation; }

    /** What follows when the attack lands, or null. */
    public NamespacedId strike() { return strike; }

    /** What is heard when the attack lands, unless the author chose something else. */
    public String sound() { return sound; }

    public boolean uses(Field field) { return fields.contains(field); }

    /** Whether it leaves a mark on the ground that players can step out of. */
    public boolean marksGround() { return uses(Field.DAMAGE); }
}

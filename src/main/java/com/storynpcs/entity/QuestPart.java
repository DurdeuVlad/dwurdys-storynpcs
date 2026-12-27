package com.storynpcs.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.jetbrains.annotations.Nullable;

/**
 * What an NPC does in a running step of a quest: it walks along with a player, or it is defended.
 * Enemies can hurt it then, whatever its stance is, and players can't.
 */
public interface QuestPart {

    /** Whether the NPC exists only for this, as a copy of the one that stands in the world. */
    boolean isCopy();

    /** Whom the NPC walks with; null when it stays where it is. */
    default @Nullable ServerPlayer leader() { return null; }

    /**
     * It has lost all its health.
     *
     * @return whether that was all, so that it does not die
     */
    boolean onFall(DamageSource source);
}

package com.storynpcs.entity;

import net.minecraft.nbt.CompoundTag;

/**
 * ADR-007 ModRev-equivalent (issue #122): every NPC NBT save carries a data
 * revision so future format changes can distinguish pre-change saves during
 * migration. The target writes {@code ModRev: 18}; StoryNPCs writes
 * {@code StoryNpcsRev} and bumps {@link #CURRENT} on any breaking
 * persistence-format change.
 */
public final class EntityDataRevision {

    public static final String KEY = "StoryNpcsRev";
    public static final int CURRENT = 4;
    /** Since then the mod comes with its own buildings; what builders put up before looks different. */
    public static final int OWN_BUILDINGS = 2;
    /** Since then an NPC can have more than {@link HealthLimit#OF_THE_GAME} health. */
    public static final int MORE_HEALTH = 3;
    /** Since then an NPC that keeps chunks loaded has a claim of its own instead of using that of /forceload. */
    public static final int OWN_CHUNK_TICKETS = 4;
    /** Revision carried by saves written before the marker existed. */
    public static final int PRE_MARKER = 0;

    private EntityDataRevision() {}

    public static void write(CompoundTag tag) {
        tag.putInt(KEY, CURRENT);
    }

    /** Read the stored revision; pre-marker saves read as {@link #PRE_MARKER}. */
    public static int read(CompoundTag tag) {
        return tag.contains(KEY) ? tag.getInt(KEY) : PRE_MARKER;
    }
}

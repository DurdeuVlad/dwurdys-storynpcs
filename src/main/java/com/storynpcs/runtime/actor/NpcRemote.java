package com.storynpcs.runtime.actor;

import net.minecraft.world.entity.EntitySpawnReason;
import com.storynpcs.StoryNpcs;
import com.storynpcs.creator.link.LinkedNpcGraph;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.orchestration.NaturalSpawnRuntime;
import com.storynpcs.runtime.spawner.NpcSpawnerRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What an operator does to an NPC that already stands in the world. */
public final class NpcRemote {

    private NpcRemote() {}

    /**
     * Puts a fresh one in its place, where it was first set down: healed, calm and
     * without anything it picked up on the way. It stays the same NPC for its
     * spawner and for those who follow it.
     *
     * @return the fresh one, or null when the world did not take it
     */
    public static StoryNpcEntity reset(StoryNpcs mod, StoryNpcEntity npc) {
        ServerLevel level = (ServerLevel) npc.level();
        BlockPos start = npc.getStartPosition() != null ? npc.getStartPosition() : npc.blockPosition();
        StoryNpcEntity fresh = StoryNpcRegistry.STORY_NPC.get().create(level, EntitySpawnReason.LOAD);
        if (fresh == null) return null;
        UUID id = npc.getUUID();
        Map<UUID, UUID> links = Map.copyOf(mod.getLinkedNpcRuntime().links());
        CompoundTag kept = npc.getPersistentData();
        for (String key : kept.keySet()) {
            if (key.equals(NpcSpawnerRuntime.OWNER_KEY) || key.equals(StoryNpcEntity.TRANSIENT_KEY)
                    || key.equals(StoryNpcEntity.NATURAL_KEY) || key.startsWith(NaturalSpawnRuntime.TAG_PREFIX)) {
                fresh.getPersistentData().put(key, kept.get(key).copy());
            }
        }
        npc.discard();
        fresh.setUUID(id);
        fresh.setPos(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
        fresh.setDefinitionId(npc.getDefinitionId());
        fresh.setStartPosition(start);
        if (!level.addFreshEntity(fresh)) return null;
        links.forEach((follower, leader) -> {
            if (follower.equals(id) || leader.equals(id)) {
                mod.getLinkedNpcRuntime().link(follower, leader, Set.of(follower, leader));
            }
        });
        return fresh;
    }

    /** Makes an NPC follow another one, instead of whom it followed before. Null on success. */
    public static LinkedNpcGraph.Reject follow(StoryNpcs mod, UUID npc, UUID leader) {
        return mod.getLinkedNpcRuntime().link(npc, leader, Set.of(npc, leader));
    }
}

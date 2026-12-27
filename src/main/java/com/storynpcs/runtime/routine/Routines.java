package com.storynpcs.runtime.routine;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.routine.Routine;
import com.storynpcs.domain.routine.RoutinePlace;
import com.storynpcs.domain.routine.RoutineStep;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.quest.RememberedPlaces;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * What the daily routines of all NPCs share: who has which seat and bed, and NPCs that should be near
 * a player by now but stand in a part of the world that is not loaded. Runs on the server thread.
 */
public final class Routines {

    /** Lets go of the chunk by itself after ten seconds; by then the NPC has gone where it belongs. */
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("storynpcs_routine", Comparator.comparingLong(ChunkPos::toLong), 200);
    /** Near enough that those in the chunk move. */
    private static final int RADIUS = 2;
    private static final int PERIOD = 100;
    /** Chunks of so many NPCs at a time, or a village would come home in one tick. */
    private static final int FETCHES = 4;
    /** Whoever did not turn up is not asked for again for a minute. */
    private static final int PATIENCE = 1_200;

    private final Supplier<DefinitionRegistry> registry;
    private final Map<GlobalPos, StoryNpcEntity> taken = new HashMap<>();
    private final Map<UUID, Integer> asked = new HashMap<>();

    public Routines(Supplier<DefinitionRegistry> registry) { this.registry = registry; }

    public void clear() {
        taken.clear();
        asked.clear();
    }

    // ---- seats and beds ----

    boolean isTaken(StoryNpcEntity npc, BlockPos pos) {
        StoryNpcEntity owner = taken.get(GlobalPos.of(npc.level().dimension(), pos));
        return owner != null && owner != npc && !owner.isRemoved() && owner.isAlive() && owner.getRoutine().hasSpotAt(pos);
    }

    void take(StoryNpcEntity npc, BlockPos pos) { taken.put(GlobalPos.of(npc.level().dimension(), pos.immutable()), npc); }

    void giveBack(StoryNpcEntity npc, BlockPos pos) { taken.remove(GlobalPos.of(npc.level().dimension(), pos), npc); }

    // ---- NPCs far away ----

    /** Loads the place for a moment. @return whether NPCs move there now */
    static boolean load(ServerLevel level, BlockPos pos) {
        if (level.isPositionEntityTicking(pos) && level.areEntitiesLoaded(ChunkPos.asLong(pos))) return true;
        ChunkPos chunk = new ChunkPos(pos);
        level.getChunkSource().addRegionTicket(TICKET, chunk, RADIUS, chunk);
        return false;
    }

    /** Whether somebody is near enough to notice who comes and goes. */
    static boolean isSeen(ServerLevel level, Vec3 at) { return isSeen(level, at, ServerSettings.ROUTINES_CATCH_UP_BLOCKS.get()); }

    static boolean isSeen(ServerLevel level, Vec3 at, double from) {
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator() && player.distanceToSqr(at) <= from * from) return true;
        }
        return false;
    }

    /** Once in five seconds: wakes the parts of the world where somebody waits who should be near a player now. */
    public void onServerTick(MinecraftServer server) {
        int tick = server.getTickCount();
        if (tick % PERIOD != 0) return;
        taken.values().removeIf(StoryNpcEntity::isRemoved);
        asked.values().removeIf(since -> tick - since > PATIENCE);
        if (!ServerSettings.ROUTINES_ENABLED.get() || !ServerSettings.ROUTINES_FETCH.get()
                || server.getPlayerCount() == 0) return;
        int fetched = 0;
        for (var entry : RememberedPlaces.of(server).npcs().entrySet()) {
            if (fetched >= FETCHES) return;
            if (asked.containsKey(entry.getKey())) continue;
            RememberedPlaces.NpcPlace last = entry.getValue();
            Routine routine = NamespacedId.parse(last.npcId()).flatMap(registry.get()::getNpc)
                    .map(NpcDefinition::getRoutine).filter(Routine::isUsed).orElse(null);
            if (routine == null) continue;
            ResourceLocation dimension = ResourceLocation.tryParse(last.dimension());
            ServerLevel level = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (level == null || level.isPositionEntityTicking(last.pos())) continue;
            RoutineStep step = routine.stepAt(level.getDayTime(), level.isRaining());
            if (step == null) continue;
            Vec3 where = whereabouts(step, last);
            if (where.closerThan(Vec3.atBottomCenterOf(last.pos()), 16) || !isSeen(level, where, 96)) continue;
            asked.put(entry.getKey(), tick);
            load(level, last.pos());
            fetched++;
        }
    }

    private static Vec3 whereabouts(RoutineStep step, RememberedPlaces.NpcPlace last) {
        Vec3 home = Vec3.atBottomCenterOf(last.home());
        RoutinePlace place = step.getPlace();
        Vec3 spot = place == null ? home : new Vec3(place.x(), place.y(), place.z());
        return spot.closerThan(home, RoutinePlace.MAX_DISTANCE) ? spot : home;
    }

}

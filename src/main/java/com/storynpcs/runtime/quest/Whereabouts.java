package com.storynpcs.runtime.quest;

import com.storynpcs.block.LocationBlockEntity;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.spawner.NpcSpawnerRuntime;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Knows where every NPC and every quest location block is, loaded or not, without searching
 * the world. Runs on the server thread.
 */
public final class Whereabouts {

    /** Positions may be this old, so that many players asking in one second cost one look. */
    private static final int LOOK_PERIOD_TICKS = 20;
    /** An NPC this much further away than a spawner places its NPCs has left the spawner. */
    private static final double SPAWNER_SURROUNDINGS = 32.0;

    /**
     * One NPC in the world, or the place where a spawner sends the next one.
     *
     * @param present false while it is beaten and has not come back yet
     */
    public record Known(GuideSpot spot, boolean present) {}

    private final Supplier<DefinitionRegistry> registry;
    private final Map<UUID, StoryNpcEntity> loaded = new HashMap<>();
    private Map<String, List<Known>> byNpc = Map.of();
    private int lookedAtTick = Integer.MIN_VALUE;

    public Whereabouts(Supplier<DefinitionRegistry> registry) {
        this.registry = registry;
    }

    public void register(IEventBus events) {
        events.addListener(this::onJoin);
        events.addListener(this::onLeave);
        events.addListener(this::onLevelSave);
        events.addListener(this::onServerStopping);
    }

    public void clear() {
        loaded.clear();
        forgetLastLook();
    }

    /** The next question is answered from the world as it is then. */
    public void forgetLastLook() {
        byNpc = Map.of();
        lookedAtTick = Integer.MIN_VALUE;
    }

    // ---- answers ----

    /** Every NPC in the world by its definition id. Those that no longer exist are left out. */
    public Map<String, List<Known>> npcs(MinecraftServer server) {
        int tick = server.getTickCount();
        if (lookedAtTick != Integer.MIN_VALUE && tick >= lookedAtTick && tick - lookedAtTick < LOOK_PERIOD_TICKS) {
            return byNpc;
        }
        Map<String, List<Known>> found = new HashMap<>();
        for (StoryNpcEntity npc : loaded.values()) {
            if (npc.isRemoved() || !npc.isAlive() || npc.getDefinitionId() == null
                    || npc.getQuestPart() != null && npc.getQuestPart().isCopy()) continue;
            found.computeIfAbsent(npc.getDefinitionId(), id -> new ArrayList<>()).add(new Known(
                    GuideSpot.npc(dimension(npc.level()), npc.getX(), npc.getY(), npc.getZ()),
                    !npc.isHiddenDefeat()));
        }
        RememberedPlaces places = RememberedPlaces.of(server);
        List<UUID> gone = new ArrayList<>();
        places.npcs().forEach((uuid, place) -> {
            if (loaded.containsKey(uuid)) return;
            ServerLevel level = level(server, place.dimension());
            if (level == null) return;
            if (level.areEntitiesLoaded(ChunkPos.asLong(place.pos()))) {
                gone.add(uuid); // its chunk is there, and it is not
                return;
            }
            found.computeIfAbsent(place.npcId(), id -> new ArrayList<>())
                    .add(new Known(spot(place.dimension(), place.pos()), true));
        });
        gone.forEach(places::forget);
        addSpawners(found);
        byNpc = found;
        lookedAtTick = tick;
        return found;
    }

    /** The NPCs with this definition id that are loaded now. */
    List<StoryNpcEntity> loaded(String npcId) {
        return loaded.values().stream().filter(npc -> npcId.equals(npc.getDefinitionId())
                && !npc.isRemoved() && npc.isAlive()).toList();
    }

    /** Decides again which players see these NPCs. */
    void showAgain(String npcId) { loaded(npcId).forEach(StoryNpcEntity::refreshViewers); }

    /** A spawner stands for its NPC while none of them is near it. */
    private void addSpawners(Map<String, List<Known>> found) {
        for (SpawnerRule rule : registry.get().getAllSpawnerRules()) {
            if (!rule.isEnabled() || !rule.isAnchored()) continue;
            String copy = NpcSpawnerRuntime.spawnedIdFor(rule.getId()).toString();
            String npcId = registry.get().getTemplate(rule.getTemplateId()).isPresent()
                    ? copy : rule.getTemplateId().toString();
            GuideSpot anchor = new GuideSpot(rule.getDimension(), rule.getAnchorX() + 0.5, rule.getAnchorY(),
                    rule.getAnchorZ() + 0.5, Math.max(GuideSpot.NPC_RADIUS, rule.getPlacementRadiusBlocks()));
            List<Known> npcs = found.computeIfAbsent(npcId, id -> new ArrayList<>());
            boolean near = npcs.stream().map(Known::spot).anyMatch(s -> s.isIn(anchor.dimension())
                    && s.distanceTo(anchor.x(), anchor.y(), anchor.z()) <= anchor.radius() + SPAWNER_SURROUNDINGS);
            if (!near) npcs.add(new Known(anchor, true));
        }
    }

    /** The quest location blocks with this name. */
    public List<GuideSpot> locations(MinecraftServer server, String name) {
        RememberedPlaces places = RememberedPlaces.of(server);
        List<GuideSpot> found = new ArrayList<>();
        List<RememberedPlaces.BlockPlace> gone = new ArrayList<>();
        places.locations().forEach((place, location) -> {
            if (!location.name().equalsIgnoreCase(name.trim())) return;
            ServerLevel level = level(server, place.dimension());
            if (level == null) return;
            if (level.isLoaded(place.pos()) && !(level.getBlockEntity(place.pos()) instanceof LocationBlockEntity)) {
                gone.add(place);
                return;
            }
            found.add(new GuideSpot(place.dimension(), place.pos().getX() + 0.5, place.pos().getY(),
                    place.pos().getZ() + 0.5, location.range() + 0.5));
        });
        gone.forEach(places::forget);
        return found;
    }

    // ---- keeping track ----

    /** A quest location block was loaded, or has new settings. */
    public static void remember(LocationBlockEntity block) {
        if (block.getLevel() instanceof ServerLevel level) {
            RememberedPlaces.of(level.getServer()).remember(
                    new RememberedPlaces.BlockPlace(dimension(level), block.getBlockPos().immutable()),
                    new RememberedPlaces.Location(block.settings().getName(), block.settings().getRange()));
        }
    }

    private void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof StoryNpcEntity npc) {
            loaded.put(npc.getUUID(), npc);
        }
    }

    private void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof StoryNpcEntity npc)
                || !loaded.remove(npc.getUUID(), npc)) {
            return;
        }
        // An NPC whose chunk unloads leaves with no reason set yet.
        Entity.RemovalReason reason = npc.getRemovalReason();
        if ((reason == null || reason.shouldSave()) && staysInWorld(npc)) remember(npc);
        else if (level.getServer().isRunning()) RememberedPlaces.of(level.getServer()).forget(npc.getUUID());
    }

    private void onLevelSave(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level) rememberAllIn(level);
    }

    private void onServerStopping(ServerStoppingEvent event) {
        for (ServerLevel level : event.getServer().getAllLevels()) rememberAllIn(level);
    }

    private void rememberAllIn(ServerLevel level) {
        for (StoryNpcEntity npc : loaded.values()) {
            if (npc.level() == level && npc.isAlive() && staysInWorld(npc)) remember(npc);
        }
    }

    /** Whether it is written to disk with its chunk, be it alone or with the seat it sits on. */
    private static boolean staysInWorld(StoryNpcEntity npc) {
        return !npc.getPersistentData().getBoolean(StoryNpcEntity.TRANSIENT_KEY) || npc.isHired();
    }

    private static void remember(StoryNpcEntity npc) {
        MinecraftServer server = npc.getServer();
        if (server == null || npc.getDefinitionId() == null) return;
        BlockPos home = npc.homePosition();
        RememberedPlaces.of(server).remember(npc.getUUID(), new RememberedPlaces.NpcPlace(npc.getDefinitionId(),
                dimension(npc.level()), npc.blockPosition().immutable(), home == null ? npc.blockPosition() : home));
    }

    // ---- helpers ----

    private static GuideSpot spot(String dimension, BlockPos pos) {
        return GuideSpot.npc(dimension, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
    }

    public static String dimension(Level level) {
        return level.dimension().location().toString();
    }

    private static ServerLevel level(MinecraftServer server, String dimension) {
        ResourceLocation id = ResourceLocation.tryParse(dimension);
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }
}

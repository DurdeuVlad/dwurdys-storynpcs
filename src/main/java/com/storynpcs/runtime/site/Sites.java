package com.storynpcs.runtime.site;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.site.Look;
import com.storynpcs.domain.site.Site;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.history.FileHistory;
import com.storynpcs.network.ClientboundFadePayload;
import com.storynpcs.zone.WorldCopy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Who sees which look of which site. A player sees a site in a look as if the blocks stood in the world: they
 * walk on them and run into them, while the player beside them may see something else. Server thread only.
 */
public final class Sites {

    /** How often it is looked whether a player meets other conditions now. */
    private static final int PERIOD_TICKS = 10;
    /** From here on the change of a site is an event for a player, and not something behind the horizon. */
    private static final double NEAR = 48;
    /** Chunks beyond the view distance, so that nobody is sent a chunk before it is known what they see there. */
    private static final int AHEAD = 3;

    /** What one player sees. */
    private static final class Seer {
        ChunkPos chunk;
        String dimension = "";
        /** The look of every site around, also where that is the world. */
        Map<NamespacedId, String> looks = new HashMap<>();
        long revision = -1;
        /** When the screen is black, in server ticks; 0 for no change under way. */
        int changesAt;
        /** What staff want to look at, whatever they did. */
        final Map<NamespacedId, String> tries = new HashMap<>();
    }

    /** A look as it was read, and from what. */
    private record Loaded(long changedAt, long size, RegionArea area, LookBlocks blocks) {}

    private final StoryNpcs mod;
    private final SiteWorkshop workshop;
    private final Map<UUID, Seer> seers = new HashMap<>();
    private final Map<Path, Loaded> loaded = new HashMap<>();
    /** By site and look; one without a file is missing. */
    private Map<NamespacedId, Map<String, LookBlocks>> looks = Map.of();
    /** Where every site was when its looks were read. */
    private Map<NamespacedId, RegionArea> areas = Map.of();
    private @Nullable SiteFiles files;
    /** Null before the first player or NPC asked. */
    private @Nullable MinecraftServer server;
    private long madeAt = -1;
    private long revision;

    public Sites(StoryNpcs mod) {
        this.mod = mod;
        this.workshop = new SiteWorkshop(mod, this);
    }

    /** Where looks are built. */
    public SiteWorkshop workshop() { return workshop; }

    // ---- files ----

    public void openFiles(Path definitionsRoot, FileHistory history) {
        files = new SiteFiles(definitionsRoot, history);
        madeAt = -1;
    }

    /** Null before a world is open. */
    public @Nullable SiteFiles files() { return files; }

    /** Goes up when somebody may see something else than before. */
    public long revision() { return revision; }

    /** Asked for every block around every NPC, so it has to stay cheap. */
    public boolean inUse() { return mod.getRegistry().hasSites() && ServerSettings.SITES_ENABLED.get(); }

    /** After a file of a look changed. */
    public void reload() { madeAt = -1; }

    /** Reads what changed. The looks have to be there before the first NPC falls through a floor. */
    private void refresh(MinecraftServer server) {
        this.server = server;
        long changes = mod.getRegistry().siteChanges();
        if (changes == madeAt || files == null) return;
        madeAt = changes;
        revision++;
        Map<NamespacedId, Map<String, LookBlocks>> all = new HashMap<>();
        Set<Path> used = new LinkedHashSet<>();
        Map<NamespacedId, RegionArea> now = new HashMap<>();
        for (Site site : mod.getRegistry().getAllSites()) {
            RegionArea before = areas.get(site.getId());
            if (before != null && !before.equals(site.getArea())) cut(site, before);
            now.put(site.getId(), site.getArea());
            Map<String, LookBlocks> of = new HashMap<>();
            for (Look look : site.getLooks()) {
                Path file = files.file(site.getId(), look.getKey());
                LookBlocks blocks = read(server, site, look.getKey(), file);
                if (blocks == null) continue;
                used.add(file);
                of.put(look.getKey(), blocks);
            }
            all.put(site.getId(), of);
        }
        loaded.keySet().retainAll(used);
        looks = all;
        areas = now;
    }

    /** The area of a site has changed: the blocks of its looks stay where they are in the world. */
    private void cut(Site site, RegionArea before) {
        for (Look look : site.getLooks()) {
            if (!files.has(site.getId(), look.getKey())) continue;
            try {
                Schematic blocks = files.read(site.getId(), look.getKey());
                if (LookBlocks.fits(before, blocks)) files.write(site.getId(), look.getKey(), LookBlocks.cut(blocks, before, site.getArea()));
            } catch (IOException | RuntimeException e) {
                StoryNpcs.LOGGER.error("The look '{}' of the site {} cannot be fitted to its new area: {}", look.getKey(), site.getId(), e.toString());
            }
        }
    }

    private @Nullable LookBlocks read(MinecraftServer server, Site site, String look, Path file) {
        try {
            if (!Files.isRegularFile(file)) return null;
            long changedAt = Files.getLastModifiedTime(file).toMillis(), size = Files.size(file);
            Loaded before = loaded.get(file);
            if (before != null && before.changedAt == changedAt && before.size == size && before.area.equals(site.getArea())) return before.blocks;
            Schematic blocks = files.read(site.getId(), look);
            if (!LookBlocks.fits(site.getArea(), blocks)) {
                StoryNpcs.LOGGER.warn("The look '{}' of the site {} is not shown: its blocks were saved for an area of another size", look, site.getId());
                return null;
            }
            Set<String> unknown = new LinkedHashSet<>();
            var states = WorldCopy.palette(server.overworld(), blocks.palette(), Rotation.NONE, unknown);
            if (!unknown.isEmpty()) {
                StoryNpcs.LOGGER.warn("The look '{}' of the site {} has blocks that do not exist here: {}", look, site.getId(), String.join(", ", unknown));
            }
            LookBlocks made = new LookBlocks(site.getId(), look, site.getArea(), blocks, states);
            loaded.put(file, new Loaded(changedAt, size, site.getArea(), made));
            return made;
        } catch (IOException | RuntimeException e) {
            StoryNpcs.LOGGER.error("The look '{}' of the site {} cannot be read: {}", look, site.getId(), e.toString());
            return null;
        }
    }

    /** Whether the blocks of a look are there and can be shown. */
    public boolean hasBlocks(MinecraftServer server, NamespacedId site, String look) {
        refresh(server);
        return looks.getOrDefault(site, Map.of()).containsKey(look);
    }

    public @Nullable LookBlocks blocks(MinecraftServer server, NamespacedId site, String look) {
        refresh(server);
        return looks.getOrDefault(site, Map.of()).get(look);
    }

    // ---- who sees what ----

    /** The look in which a player sees a site: its key, or {@link Look#WORLD}. */
    public String lookOf(UUID player, NamespacedId site) {
        if (!ServerSettings.SITES_ENABLED.get()) return Look.WORLD;
        Seer seer = seers.get(player);
        // While the screen goes black, everything stays as it is.
        String seen = seer == null ? null : seer.looks.get(site);
        return seen != null ? seen : wanted(player, site);
    }

    /** What a player should see by now. */
    private String wanted(UUID player, NamespacedId id) {
        Seer seer = seers.get(player);
        String tried = seer == null ? null : seer.tries.get(id);
        Site site = mod.getRegistry().getSite(id).filter(Site::isEnabled).orElse(null);
        if (site == null) return Look.WORLD;
        if (tried != null && site.knows(tried)) return tried;
        return mod.getApplicationService().lookOf(site.isFollowLeader() ? leaderOf(player) : player, id);
    }

    /** The leader of the party, if they are online; otherwise the player. */
    private UUID leaderOf(UUID id) {
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(id);
        if (player == null) return id;
        return mod.getParties().of(player).map(party -> party.leader())
                .filter(leader -> server.getPlayerList().getPlayer(leader) != null).orElse(id);
    }

    /**
     * Lets staff see a look, whatever they did.
     *
     * @param look {@link Look#AUTO} to see what is meant for them again
     */
    public void tryOut(ServerPlayer player, NamespacedId site, String look) {
        Seer seer = seerOf(player);
        if (Look.AUTO.equals(look)) seer.tries.remove(site); else seer.tries.put(site, look);
        seer.chunk = null;
    }

    public Optional<String> tried(ServerPlayer player, NamespacedId site) {
        Seer seer = seers.get(player.getUUID());
        return Optional.ofNullable(seer == null ? null : seer.tries.get(site));
    }

    /** What an NPC sees: the look it belongs to, if it is only there for those who see one. */
    public @Nullable SiteView viewOf(StoryNpcEntity npc, NpcDefinition definition) {
        if (!inUse() || !(npc.level() instanceof ServerLevel level) || definition.getAvailability() == null) return null;
        refresh(level.getServer());
        List<LookBlocks> own = new ArrayList<>();
        for (DialogueCondition condition : definition.getAvailability().getConditions()) {
            if (condition.getType() != DialogueCondition.Type.SITE_LOOK || "!=".equals(condition.getOperator())) continue;
            NamespacedId.parse(condition.getTarget()).flatMap(mod.getRegistry()::getSite)
                    .filter(site -> site.isEnabled() && isIn(site, level))
                    .map(site -> looks.getOrDefault(site.getId(), Map.of()).get(condition.getValue().trim()))
                    .ifPresent(own::add);
        }
        return own.isEmpty() ? null : new SiteView(own);
    }

    private static boolean isIn(Site site, Level level) {
        return level.dimension().identifier().toString().equals(site.getDimension().toString());
    }

    // ---- every tick ----

    public void onServerTick(MinecraftServer server) {
        workshop.tick(server);
        if (!inUse() && seers.isEmpty()) return;
        refresh(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player instanceof FakePlayer) continue;
            Seer seer = seerOf(player);
            if (!inUse()) {
                show(player, seer, Map.of()); // switched off just now
            } else if (seer.changesAt > 0) {
                if (server.getTickCount() >= seer.changesAt) show(player, seer, wantedAround(player));
            } else if (!player.chunkPosition().equals(seer.chunk) || seer.revision != revision
                    || (server.getTickCount() + player.getId()) % PERIOD_TICKS == 0) {
                look(player, seer);
            }
        }
        if (!inUse()) seers.clear();
    }

    /** Somebody new has been here since before the first site: they have the chunks already, as they are in the world. */
    private Seer seerOf(ServerPlayer player) {
        return seers.computeIfAbsent(player.getUUID(), id -> {
            Seer seer = new Seer();
            seer.dimension = player.level().dimension().identifier().toString();
            return seer;
        });
    }

    /** Before the first chunk of a world is on its way. */
    public void onArrival(ServerPlayer player) {
        if (!inUse() || player instanceof FakePlayer) return;
        refresh(player.level().getServer());
        Seer seer = seers.computeIfAbsent(player.getUUID(), id -> new Seer());
        seer.looks = new HashMap<>();
        show(player, seer, wantedAround(player));
    }

    public void forget(UUID player) { seers.remove(player); }

    public void clear() {
        workshop.close();
        areas = Map.of();
        seers.clear();
        loaded.clear();
        looks = Map.of();
        files = null;
        server = null;
        madeAt = -1;
        revision++;
    }

    /** The look of every site that a player could see from where they are. */
    private Map<NamespacedId, String> wantedAround(ServerPlayer player) {
        if (!inUse()) return Map.of();
        Map<NamespacedId, String> wanted = new LinkedHashMap<>();
        double reach = (player.level().getServer().getPlayerList().getViewDistance() + AHEAD) * 16.0;
        for (Site site : mod.getRegistry().getAllSites()) {
            if (!site.isEnabled() || !isIn(site, player.level())) continue;
            if (outside(site.getArea(), player) <= reach) wanted.put(site.getId(), wanted(player.getUUID(), site.getId()));
        }
        return wanted;
    }

    /** How far a player is from an area, seen from above. */
    private static double outside(RegionArea area, ServerPlayer player) {
        double x = Math.max(Math.max(area.x1() - player.getX(), player.getX() - area.x2() - 1), 0);
        double z = Math.max(Math.max(area.z1() - player.getZ(), player.getZ() - area.z2() - 1), 0);
        return Math.max(x, z);
    }

    private void look(ServerPlayer player, Seer seer) {
        seer.chunk = player.chunkPosition();
        Map<NamespacedId, String> wanted = wantedAround(player);
        boolean sameWorld = seer.dimension.equals(player.level().dimension().identifier().toString());
        if (sameWorld && seer.revision == revision && wanted.equals(seer.looks)) return;
        boolean fades = sameWorld && changes(player, seer.looks, wanted).stream().anyMatch(site -> site.isFade());
        if (fades && ServerSettings.SITES_FADE.get()) {
            PacketDistributor.sendToPlayer(player, ClientboundFadePayload.ofChange());
            seer.changesAt = player.level().getServer().getTickCount() + ClientboundFadePayload.TICKS_TO_BLACK + 1;
        } else {
            show(player, seer, wanted);
        }
    }

    /** The sites near a player that they have seen in another look until now. */
    private List<Site> changes(ServerPlayer player, Map<NamespacedId, String> before, Map<NamespacedId, String> after) {
        return after.entrySet().stream().filter(one -> before.containsKey(one.getKey()) && !before.get(one.getKey()).equals(one.getValue()))
                .flatMap(one -> mod.getRegistry().getSite(one.getKey()).stream())
                .filter(site -> outside(site.getArea(), player) <= NEAR).toList();
    }

    private void show(ServerPlayer player, Seer seer, Map<NamespacedId, String> wanted) {
        String dimension = player.level().dimension().identifier().toString();
        boolean sameWorld = seer.dimension.equals(dimension);
        List<Site> changed = sameWorld ? changes(player, seer.looks, wanted) : List.of();
        List<LookBlocks> own = new ArrayList<>();
        wanted.forEach((site, key) -> {
            LookBlocks blocks = looks.getOrDefault(site, Map.of()).get(key);
            if (blocks != null) own.add(blocks);
        });
        seer.dimension = dimension;
        seer.revision = revision;
        seer.changesAt = 0;
        seer.looks = wanted;
        SeesSitesHere eyes = (SeesSitesHere) player;
        SiteView before = eyes.storynpcs$siteView(), after = own.isEmpty() ? null : new SiteView(own);
        if (!Objects.equals(before, after)) {
            eyes.storynpcs$setSiteView(after);
            if (sameWorld) SitePackets.change(player, before, after);
            free(player);
        }
        if (changed.isEmpty()) return;
        for (Site site : changed) {
            showWhoIsThere(player, site);
            site.look(wanted.get(site.getId())).ifPresent(look -> announce(player, look));
        }
    }

    /** Those who live in one look come and go at the same moment as its walls. */
    private static void showWhoIsThere(ServerPlayer player, Site site) {
        RegionArea area = site.getArea();
        AABB box = new AABB(area.x1(), area.y1(), area.z1(), area.x2() + 1, area.y2() + 1, area.z2() + 1).inflate(NEAR);
        player.level().getEntitiesOfClass(StoryNpcEntity.class, box).forEach(StoryNpcEntity::refreshAvailability);
    }

    private static void announce(ServerPlayer player, Look look) {
        if (!ServerSettings.SITES_MESSAGES.get()) return;
        if (!look.getMessage().isBlank()) player.sendSystemMessage(Component.literal(look.getMessage()));
        Identifier sound = look.getSound().isBlank() ? null : Identifier.tryParse(look.getSound());
        if (sound != null) {
            var event = BuiltInRegistries.SOUND_EVENT.getOptional(sound)
                    .orElseGet(() -> SoundEvent.createVariableRangeEvent(sound));
            player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(event), SoundSource.AMBIENT,
                    player.getX(), player.getY(), player.getZ(), 1.0F, 1.0F, player.getRandom().nextLong()));
        }
    }

    /**
     * A wall has come up where the player stands: puts them on top of it. Or the floor is gone, such as the upper
     * floor of a house that burned down: puts them on the ground below, because no story should end with a fall.
     */
    private static void free(ServerPlayer player) {
        if (player.isSpectator() || player.isPassenger() || player.noPhysics) return;
        AABB body = player.getBoundingBox().deflate(1.0E-4);
        double y = Math.floor(player.getY());
        if (hits(player, body)) {
            while (y <= player.level().getMaxY() && hits(player, body.move(0, y - player.getY(), 0))) y++;
        } else {
            if (!player.onGround() || player.getAbilities().flying || !player.level().hasChunkAt(player.blockPosition())
                    || hits(player, body.move(0, -1, 0))) return;
            while (y > player.level().getMinY() && !hits(player, body.move(0, y - 1 - player.getY(), 0))) y--;
            if (y <= player.level().getMinY()) return; // nothing there at all
        }
        player.teleportTo(player.getX(), y, player.getZ());
        player.resetFallDistance();
    }

    private static boolean hits(ServerPlayer player, AABB body) {
        return player.level().getBlockCollisions(player, body).iterator().hasNext();
    }

    // ---- doors ----

    /** Changes a block of a look for everybody who sees it, such as a door. */
    void set(ServerLevel level, LookBlocks look, BlockPos pos, BlockState state) {
        look.set(pos, state);
        for (ServerPlayer player : level.players()) {
            SiteView view = ((SeesSitesHere) player).storynpcs$siteView();
            if (view != null && view.looks().contains(look) && player.getChunkTrackingView().contains(ChunkPos.containing(pos))) {
                SitePackets.block(player, pos, state);
            }
        }
    }

    /** What those who see a look hear, and nobody else. */
    void play(ServerLevel level, LookBlocks look, BlockPos pos, SoundEvent sound, @Nullable ServerPlayer except) {
        for (ServerPlayer player : level.players()) {
            SiteView view = ((SeesSitesHere) player).storynpcs$siteView();
            if (player == except || view == null || !view.looks().contains(look) || !pos.closerToCenterThan(player.position(), 16)) continue;
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(Holder.direct(sound), SoundSource.BLOCKS,
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1.0F, 0.95F + level.getRandom().nextFloat() * 0.1F, level.getRandom().nextLong()));
        }
    }
}

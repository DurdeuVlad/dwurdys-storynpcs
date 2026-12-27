package com.storynpcs.runtime.region;

import com.storynpcs.runtime.PlayerSound;
import com.storynpcs.StoryNpcs;
import com.storynpcs.api.event.RegionEvent;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.region.Region;
import com.storynpcs.network.ClientboundRegionMusicPayload;
import com.storynpcs.network.ClientboundRegionNamePayload;
import com.storynpcs.runtime.ConditionHints;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Notices players who come into regions and go out of them, and turns away those who may not enter. */
public final class RegionVisits {

    private static final int PERIOD_TICKS = 5;

    private record Place(ServerLevel level, Vec3 at) {}

    private static final class Visit {
        private Set<NamespacedId> in = Set.of();
        /** The region whose name the player saw last, while they are still there. */
        private NamespacedId named;
        private String music = "";
        /** Where to go back to when a region is closed; null right after joining and respawning. */
        private Place allowed;
        private final Map<NamespacedId, Integer> greeted = new HashMap<>();
    }

    private final StoryNpcs mod;
    private final Regions regions;
    private final Map<UUID, Visit> visits = new HashMap<>();

    public RegionVisits(StoryNpcs mod, Regions regions) {
        this.mod = mod;
        this.regions = regions;
    }

    public void onServerTick(MinecraftServer server) {
        if (server.getTickCount() % PERIOD_TICKS != 0) return;
        if (!regions.inUse() && visits.isEmpty()) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player instanceof FakePlayer || !player.isAlive()) continue;
            look(player, visits.computeIfAbsent(player.getUUID(), id -> new Visit()));
        }
        if (!regions.inUse()) visits.clear();
    }

    private void look(ServerPlayer player, Visit visit) {
        List<Region> here = regions.at(player.level(), player.blockPosition());
        if (visit.allowed != null && !player.isSpectator()) {
            for (Region region : here) {
                // One made around somebody has nowhere to send them back to.
                if (visit.in.contains(region.getId()) || isAt(visit.allowed, region)) continue;
                Optional<Component> refusal = refusal(player, region);
                if (refusal.isPresent()) {
                    turnBack(player, visit.allowed, refusal.get());
                    return;
                }
            }
        }
        // Not while falling, or a player who falls into a closed region would do so for ever.
        if (visit.allowed == null || player.onGround() || player.isInWater() || player.isPassenger()
                || player.isFallFlying() || player.getAbilities().flying) {
            visit.allowed = new Place(player.level(), player.position());
        }
        Set<NamespacedId> now = new LinkedHashSet<>();
        for (Region region : here) now.add(region.getId());
        Set<NamespacedId> before = visit.in;
        visit.in = now;
        for (NamespacedId id : before) {
            if (!now.contains(id)) leave(player, id);
        }
        Region first = here.stream().filter(Region::isShowName).findFirst().orElse(null);
        boolean named = first != null && first.getId().equals(visit.named);
        visit.named = first == null ? null : first.getId();
        for (Region region : here) {
            boolean entered = !before.contains(region.getId());
            if (entered) enter(player, region, visit, region == first);
            else if (region == first && !named) name(player, region, visit, false);
        }
        play(player, visit, here);
    }

    // ---- closed regions ----

    private static boolean isAt(Place place, Region region) {
        var block = net.minecraft.core.BlockPos.containing(place.at());
        return place.level().dimension().identifier().toString().equals(region.getDimension().toString())
                && region.contains(block.getX(), block.getY(), block.getZ());
    }

    /** Why a player may not go in; empty when they may. */
    private Optional<Component> refusal(ServerPlayer player, Region region) {
        if (!region.isRestricted() || !ServerSettings.REGIONS_ENTER_LIMITS.get() || regions.isFree(player)) {
            return Optional.empty();
        }
        Component why = null;
        if (region.getEnterLevel() > mod.getPlayerLevels().of(player)) {
            why = PlayerText.of("message.storynpcs.region.closed_level", region.getName(), region.getEnterLevel());
        } else {
            for (var condition : region.getEnterConditions()) {
                if (mod.getApplicationService().meetsConditions(player.getUUID(), List.of(condition))) continue;
                why = ConditionHints.of(mod, condition).orElseGet(() ->
                        PlayerText.of("message.storynpcs.region.closed", region.getName()));
                break;
            }
        }
        return why == null ? Optional.empty()
                : Optional.of(region.getClosedMessage().isBlank() ? why : Component.literal(region.getClosedMessage()));
    }

    private static void turnBack(ServerPlayer player, Place place, Component why) {
        player.stopRiding();
        player.setPortalCooldown();
        player.teleportTo(place.level(), place.at().x, place.at().y, place.at().z, Set.of(),
                player.getYRot(), player.getXRot(), true);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.sendSystemMessage(why.copy().withStyle(ChatFormatting.RED), true);
    }

    // ---- coming and going ----

    private void enter(ServerPlayer player, Region region, Visit visit, boolean isFirst) {
        mod.getEventPublisher().publish(
                new RegionEvent(player.getUUID(), region.getId(), RegionEvent.Kind.ENTERED));
        boolean found = region.isDiscoverable() && ServerSettings.REGIONS_DISCOVERY.get() && !player.isSpectator()
                && mod.getApplicationService().findRegion(player.getUUID(), region.getId());
        if (found && region.getFoundXp() > 0) player.giveExperiencePoints(region.getFoundXp());
        if (isFirst || found) {
            name(player, region, visit, found);
        } else {
            greet(player, region, visit);
        }
    }

    private void name(ServerPlayer player, Region region, Visit visit, boolean found) {
        boolean greeted = greet(player, region, visit);
        if (!greeted && !found || !ServerSettings.REGIONS_SHOW_NAMES.get() || !region.isShowName()) return;
        var levels = ServerSettings.LEVELS_ENABLED.get() ? region.getLevels() : Optional.<com.storynpcs.domain.level.LevelRange>empty();
        send(player, new ClientboundRegionNamePayload(region.getName(), region.getSubtitle(), region.getColor(),
                levels.map(range -> range.min()).orElse(0), levels.map(range -> range.max()).orElse(0),
                found, found ? region.getFoundXp() : 0));
    }

    /** The text and sound of a region; false when the player was there a moment ago. */
    private boolean greet(ServerPlayer player, Region region, Visit visit) {
        int now = player.level().getServer().getTickCount();
        Integer last = visit.greeted.get(region.getId());
        if (last != null && now - last < 20 * ServerSettings.REGIONS_ANNOUNCE_AGAIN_SECONDS.get()) return false;
        visit.greeted.put(region.getId(), now);
        if (!region.getEnterMessage().isBlank()) player.sendSystemMessage(Component.literal(region.getEnterMessage()));
        Identifier sound = region.getEnterSound().isBlank() ? null : Identifier.tryParse(region.getEnterSound());
        if (sound != null) {
            BuiltInRegistries.SOUND_EVENT.getOptional(sound).ifPresent(event ->
                    PlayerSound.play(player, event, SoundSource.AMBIENT, 1.0F, 1.0F));
        }
        return true;
    }

    private void leave(ServerPlayer player, NamespacedId id) {
        mod.getEventPublisher().publish(new RegionEvent(player.getUUID(), id, RegionEvent.Kind.LEFT));
        mod.getRegistry().getRegion(id).map(Region::getLeaveMessage).filter(text -> !text.isBlank())
                .ifPresent(text -> player.sendSystemMessage(Component.literal(text)));
    }

    private static void play(ServerPlayer player, Visit visit, List<Region> here) {
        String music = !ServerSettings.REGIONS_MUSIC.get() ? ""
                : here.stream().map(Region::getMusic).filter(sound -> !sound.isBlank()).findFirst().orElse("");
        if (music.equals(visit.music)) return;
        visit.music = music;
        send(player, new ClientboundRegionMusicPayload(music));
    }

    private static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && player.connection.hasChannel(payload)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    // ---- players ----

    /** Whoever respawns inside a closed region must be able to stay. */
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        Visit visit = visits.get(event.getEntity().getUUID());
        if (visit != null) visit.allowed = null;
    }

    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        visits.remove(event.getEntity().getUUID());
        regions.forget(event.getEntity().getUUID());
    }

    public void clear() {
        visits.clear();
        regions.clear();
    }
}

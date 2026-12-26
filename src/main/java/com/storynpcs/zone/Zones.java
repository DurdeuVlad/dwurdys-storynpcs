package com.storynpcs.zone;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.storage.LevelResource;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionException;

/** The zones of the running world, and the one that is being built, saved or taken away. Server thread only. */
public final class Zones {

    private static final String TEXT = "command.storynpcs.zone.";

    private final StoryNpcs mod;
    private MinecraftServer server;
    private PlacedZones placed;
    private ZoneJob job;
    /** Places that turned out not to be good, by dimension, so that a search does not offer them again. */
    private final Map<String, List<ZoneFrame>> unsuitable = new HashMap<>();

    public Zones(StoryNpcs mod) { this.mod = mod; }

    static MutableComponent text(String key, Object... args) { return Component.translatable(TEXT + key, args); }

    static ZoneDefinitions definitions(StoryNpcs mod) {
        return new ZoneDefinitions(mod.getLoader().getLastLoadedRootPath(), mod.getLoader(),
                mod.getSkinSync().store(), mod.getApplicationService().fileHistory());
    }

    /** Not kept: the game folder is not known yet when the mod is made for a test. */
    ZoneStore store() { return ZoneStore.ofServer(); }

    private PlacedZones placed(MinecraftServer now) {
        if (server != now) {
            server = now;
            job = null; // the world it belonged to is gone
            unsuitable.clear();
            placed = new PlacedZones(now.getWorldPath(LevelResource.ROOT).resolve("storynpcs").resolve("zones"));
        }
        return placed;
    }

    public Collection<PlacedZone> all(MinecraftServer server) { return placed(server).all(); }

    public Optional<PlacedZone> get(MinecraftServer server, String name) { return placed(server).get(name); }

    void markUnsuitable(String dimension, ZoneFrame frame) {
        unsuitable.computeIfAbsent(dimension, key -> new ArrayList<>()).add(frame);
    }

    /** Where a search has no need to look: other zones stand there, or the place was looked at before. */
    List<ZoneFrame> notHere(MinecraftServer server, String dimension) {
        List<ZoneFrame> frames = new ArrayList<>();
        for (PlacedZone zone : all(server)) if (zone.dimension().equals(dimension)) frames.add(zone.frame());
        frames.addAll(unsuitable.getOrDefault(dimension, List.of()));
        return frames;
    }

    /** The zone that something is happening with, or null. */
    public String busyWith() { return job == null ? null : job.name(); }

    // ---- starting something ----

    void build(CommandSourceStack source, ZoneBuilding.Order order) throws ZoneJob.Refused {
        PlacedZones here = placed(source.getServer());
        refuseIfBusy();
        if (!ServerSettings.BUILD_ENABLED.get()) {
            throw new ZoneJob.Refused(text("turned_off", ServerSettings.BUILD_ENABLED.name()));
        }
        String name = order.as() != null ? order.as() : order.zone().name();
        if (order.as() != null && here.isTaken(name)) throw new ZoneJob.Refused(text("name_used", name));
        for (int number = 2; here.isTaken(name); number++) name = order.zone().name() + "_" + number;
        job = new ZoneBuilding(mod, here, source, order, name);
    }

    void takeAway(CommandSourceStack source, PlacedZone zone) throws ZoneJob.Refused {
        PlacedZones here = placed(source.getServer());
        refuseIfBusy();
        ServerLevel level = levelOf(source.getServer(), zone);
        if (level == null) throw new ZoneJob.Refused(text("no_dimension", zone.shownName(), zone.dimension()));
        job = new ZoneLeaving(mod, here, source, level, zone);
    }

    void save(ZoneSaving saving) throws ZoneJob.Refused {
        refuseIfBusy();
        job = saving;
    }

    private void refuseIfBusy() throws ZoneJob.Refused {
        if (job != null) throw new ZoneJob.Refused(text("busy", job.name()));
    }

    static ServerLevel levelOf(MinecraftServer server, PlacedZone zone) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(zone.dimension())));
    }

    /** The game lets everybody look south when they join for the first time, which can be away from the village. */
    public void welcome(ServerPlayer player) {
        if (player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) > 0) return;
        String dimension = player.level().dimension().location().toString();
        for (PlacedZone zone : all(player.server)) {
            var arrival = zone.arrival();
            if (!zone.dimension().equals(dimension)
                    || player.distanceToSqr(arrival.x(), arrival.y(), arrival.z()) > 4.0) continue;
            player.connection.teleport(player.getX(), player.getY(), player.getZ(), arrival.yaw(), 0.0F);
            return;
        }
    }

    // ---- working on it ----

    public void tick(MinecraftServer now) {
        if (mod.getLoader() == null || mod.getApplicationService() == null || mod.getSkinSync() == null) return;
        PlacedZones here = placed(now);
        if (job == null) {
            finishLeftovers(now, here);
            return;
        }
        ZoneJob current = job;
        boolean done = true;
        try {
            done = current.tick();
        } catch (ZoneJob.Refused refused) {
            current.failed(refused.reason());
        } catch (Exception | StackOverflowError e) {
            Throwable cause = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
            StoryNpcs.LOGGER.error("Something went wrong with the zone {}", current.name(), cause);
            current.failed(text("failed", current.name(), String.valueOf(cause.getMessage())));
            if (current instanceof ZoneLeaving) stuck = current.name();
        }
        if (!done) return;
        current.close();
        job = null;
    }

    /** A zone that could not be taken away is tried again after a restart, not in every tick. */
    private String stuck;

    /** A server that stopped in the middle left half a zone behind. */
    private void finishLeftovers(MinecraftServer now, PlacedZones here) {
        for (PlacedZone zone : here.all()) {
            if (zone.phase() == PlacedZone.Phase.STANDING || zone.name().equals(stuck)) continue;
            ServerLevel level = levelOf(now, zone);
            if (level == null) continue;
            StoryNpcs.LOGGER.warn("The zone {} was not finished. Its land is put back as it was.", zone.name());
            job = new ZoneLeaving(mod, here, now.createCommandSourceStack(), level, zone);
            return;
        }
    }
}

package com.storynpcs.runtime.orchestration;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.creator.scene.CameraShot;
import com.storynpcs.creator.scene.SceneCamera;
import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.network.ClientboundCutsceneLinePayload;
import com.storynpcs.network.ClientboundCutscenePayload;
import com.storynpcs.runtime.party.Parties;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/** Who sees a scene through its camera right now. They cannot do anything meanwhile, so nothing happens to them. */
public final class Cutscenes {

    /** Someone who only answers late still gets the end from the server. */
    private static final int TICKS_SPARE = 20;
    /** How far the nearest player may be when nobody started the scene. */
    private static final double STARTER_NEAR = 64;

    /** What an NPC says so many ticks after the camera began. */
    record Line(long tick, String name, String text) {}

    /** @param own lines at their own time for whoever sees it from the start while it already plays; null to hear them with everybody */
    private record Watching(NamespacedId scene, ServerLevel level, long since, long until, boolean skippable, @Nullable Deque<Line> own) {}

    private final Parties parties;
    private final Map<UUID, Watching> watching = new HashMap<>();

    public Cutscenes(Parties parties) { this.parties = parties; }

    public void register(IEventBus bus) {
        bus.addListener(EventPriority.HIGHEST, (LivingIncomingDamageEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player && isSafe(player)) event.setCanceled(true);
        });
        bus.addListener((LivingChangeTargetEvent event) -> {
            if (event.getNewAboutToBeSetTarget() instanceof ServerPlayer player && isSafe(player)) event.setCanceled(true);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> watching.remove(event.getEntity().getUUID()));
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) release(player);
        });
        bus.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) release(player);
        });
    }

    public boolean isWatching(ServerPlayer player) { return watching.containsKey(player.getUUID()); }

    private boolean isSafe(ServerPlayer player) {
        return !watching.isEmpty() && ServerSettings.SCENES_PROTECT.get() && isWatching(player);
    }

    private static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
    }

    // ---- beginning and end ----

    /**
     * Shows a scene to everybody who should see it.
     *
     * @param starter who started it; null for nobody in particular
     * @param chosen  exactly these players; null to go by what the scene says
     * @param own     lines that a player hears at their own time, see {@link Watching}; null when they hear them with everybody
     * @param find    the entity that a shot follows, seen from a player; null when it is not there
     */
    void begin(SceneDefinition scene, ServerLevel level, BlockPos center, @Nullable ServerPlayer starter,
               @Nullable Collection<ServerPlayer> chosen, int passed,
               @Nullable Function<ServerPlayer, List<Line>> own, BiFunction<ServerPlayer, String, Integer> find) {
        SceneCamera camera = scene.getCamera();
        int length = (int) Math.round(camera.length() * 20);
        if (!camera.isUsed() || !ServerSettings.SCENES_CAMERA.get() || passed >= length) return;
        boolean skippable = switch (ServerSettings.SCENES_SKIP.get()) {
            case AS_MADE -> camera.isSkippable();
            case ALWAYS -> true;
            case NEVER -> false;
        };
        for (ServerPlayer player : chosen != null ? chosen : watchers(camera, level, center.getCenter(), starter)) {
            if (player instanceof FakePlayer || player.serverLevel() != level || !player.isAlive()) continue;
            List<Integer> targets = camera.getShots().stream().map(CameraShot::lookAt).map(who -> {
                Integer entity = who.isEmpty() ? null : who.equalsIgnoreCase(SceneStep.PLAYER) ? Integer.valueOf(player.getId()) : find.apply(player, who);
                return entity == null ? -1 : entity;
            }).toList();
            watching.put(player.getUUID(), new Watching(scene.getId(), level, level.getGameTime() - passed,
                    level.getGameTime() + length - passed + TICKS_SPARE, skippable, own == null ? null : new ArrayDeque<>(own.apply(player))));
            send(player, new ClientboundCutscenePayload(camera.getShots(), targets, passed, length,
                    skippable, camera.isBars(), camera.isFade()));
        }
    }

    private Collection<ServerPlayer> watchers(SceneCamera camera, ServerLevel level, Vec3 center, @Nullable ServerPlayer starter) {
        double near = camera.getRadius() * (double) camera.getRadius();
        List<ServerPlayer> here = level.getPlayers(player -> !player.isSpectator() && player.distanceToSqr(center) <= near);
        if (camera.getWatchers() == SceneCamera.Watchers.NEAR) return here;
        ServerPlayer first = starter != null && starter.serverLevel() == level ? starter
                : level.getNearestPlayer(center.x, center.y, center.z, STARTER_NEAR, player -> !player.isSpectator())
                        instanceof ServerPlayer nearest ? nearest : null;
        if (first == null) return List.of();
        if (camera.getWatchers() == SceneCamera.Watchers.STARTER) return List.of(first);
        var party = parties.of(first);
        return party.isEmpty() ? List.of(first) : level.getPlayers(player -> player == first
                || here.contains(player) && parties.of(player).filter(party.get()::equals).isPresent());
    }

    /** Shows only the camera of a scene to its author. */
    public void test(SceneDefinition scene, ServerPlayer player, BiFunction<ServerPlayer, String, Integer> find) {
        begin(scene, player.serverLevel(), player.blockPosition(), player, List.of(player), 0, null, find);
    }

    /** What an NPC says is read below the picture too: the camera can be far away from it. */
    void say(NamespacedId scene, ServerLevel level, String name, String text) {
        for (ServerPlayer player : level.players()) {
            Watching one = watching.get(player.getUUID());
            if (one != null && one.own() == null && one.scene().equals(scene)) send(player, new ClientboundCutsceneLinePayload(name, text));
        }
    }

    /** The scene was stopped. */
    void stop(NamespacedId scene, MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Watching one = watching.get(player.getUUID());
            if (one != null && one.scene().equals(scene)) release(player);
        }
    }

    /** Gives a player their own eyes back. */
    public void release(ServerPlayer player) {
        if (watching.remove(player.getUUID()) != null) send(player, ClientboundCutscenePayload.stop());
    }

    /**
     * A player has seen enough. The scene itself goes on.
     *
     * @param showsNone the player's own settings leave out every cutscene, which nobody can forbid
     */
    public void skip(ServerPlayer player, boolean showsNone) {
        Watching one = watching.get(player.getUUID());
        if (one != null && (showsNone || one.skippable())) release(player);
    }

    void tick(ServerLevel level) {
        if (watching.isEmpty()) return;
        watching.values().removeIf(one -> one.level() == level && level.getGameTime() >= one.until());
        watching.forEach((player, one) -> {
            if (one.own() == null || one.level() != level) return;
            while (!one.own().isEmpty() && level.getGameTime() - one.since() >= one.own().peek().tick()) {
                Line line = one.own().poll();
                if (level.getPlayerByUUID(player) instanceof ServerPlayer there) send(there, new ClientboundCutsceneLinePayload(line.name(), line.text()));
            }
        });
    }

    public void clear() { watching.clear(); }
}

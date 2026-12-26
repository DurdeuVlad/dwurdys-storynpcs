package com.storynpcs.runtime.block;

import com.storynpcs.block.BorderBlockEntity;
import com.storynpcs.block.StoryBlockEntity;
import com.storynpcs.domain.block.BorderWall.Spot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Holds players back at borders whose conditions they do not meet. Compares
 * where a player is with where they were a tick ago, so that nobody gets
 * through by being fast. Whoever builds in creative mode or only watches passes.
 */
final class BorderGuard {

    /** Whoever moved farther than this in one tick was brought there, and may be there. */
    private static final double TELEPORT = 16;
    private static final int MESSAGE_PAUSE = 40;
    /** Against two walls that meet in a corner. */
    private static final int ROUNDS = 2;

    private record Last(Level level, Spot spot, long toldAt) {}

    private final StoryBlockRuntime blocks;
    private final Map<UUID, Last> last = new HashMap<>();

    BorderGuard(StoryBlockRuntime blocks) { this.blocks = blocks; }

    void register(IEventBus events) {
        events.addListener(this::onServerTick);
        events.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> last.remove(event.getEntity().getUUID()));
        events.addListener((PlayerEvent.PlayerRespawnEvent event) -> last.remove(event.getEntity().getUUID()));
        events.addListener((EntityTeleportEvent.EnderPearl event) -> stopTeleport(event.getPlayer(), event));
        events.addListener((EntityTeleportEvent.ChorusFruit event) -> {
            if (event.getEntityLiving() instanceof ServerPlayer player) stopTeleport(player, event);
        });
        events.addListener(EventPriority.LOWEST, (EntityTeleportEvent.TeleportCommand event) ->
                last.remove(event.getEntity().getUUID()));
    }

    void clear() { last.clear(); }

    private void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) guard(player);
    }

    private static boolean isFree(ServerPlayer player) {
        return player.isCreative() || player.isSpectator() || !player.isAlive();
    }

    private void guard(ServerPlayer player) {
        Last before = last.get(player.getUUID());
        Spot now = new Spot(player.getX(), player.getY(), player.getZ());
        boolean moved = before != null && before.level == player.level() && distance(before.spot, now) <= TELEPORT;
        Spot from = moved ? before.spot : now;
        long toldAt = before == null ? Long.MIN_VALUE / 2 : before.toldAt;
        BorderBlockEntity stoppedBy = null;
        Spot held = now;
        if (!isFree(player)) {
            for (int round = 0; round < ROUNDS; round++) {
                for (StoryBlockEntity<?> block : blocks.in(player.level())) {
                    if (!(block instanceof BorderBlockEntity border)) continue;
                    Spot put = held(player, border, from, held);
                    if (put != null) {
                        held = put;
                        stoppedBy = border;
                    }
                }
            }
        }
        if (stoppedBy != null) {
            if (!fits(player, held)) held = from;
            putTo(player, held);
            long time = player.level().getGameTime();
            if (time - toldAt >= MESSAGE_PAUSE) {
                toldAt = time;
                String message = stoppedBy.settings().getMessage();
                player.displayClientMessage(message.isEmpty()
                        ? Component.translatable("message.storynpcs.border_closed") : Component.literal(message), true);
            }
        }
        last.put(player.getUUID(), new Last(player.level(), held, toldAt));
    }

    /** Conditions are only looked at for somebody who touches the wall. */
    @Nullable
    private static Spot held(ServerPlayer player, BorderBlockEntity border, Spot from, Spot to) {
        Spot put = border.wall().hold(from, to, player.getBbWidth() / 2, player.getBbHeight());
        return put == null || mayPass(player, border) ? null : put;
    }

    private static boolean mayPass(ServerPlayer player, BorderBlockEntity border) {
        var conditions = border.settings().getConditions();
        return border.isUnread() || !conditions.isEmpty() && StoryBlockEntity.meets(player, conditions);
    }

    private static boolean fits(ServerPlayer player, Spot spot) {
        return player.level().noCollision(player, player.getBoundingBox().move(
                spot.x() - player.getX(), spot.y() - player.getY(), spot.z() - player.getZ()));
    }

    /** Only the direction into the wall is taken from the player: they keep looking, sliding and falling. */
    private static void putTo(ServerPlayer player, Spot spot) {
        if (player.isPassenger()) player.stopRiding();
        Set<RelativeMovement> kept = EnumSet.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT);
        if (spot.x() == player.getX()) kept.add(RelativeMovement.X);
        if (spot.y() == player.getY()) kept.add(RelativeMovement.Y);
        if (spot.z() == player.getZ()) kept.add(RelativeMovement.Z);
        player.connection.teleport(spot.x(), spot.y(), spot.z(), player.getYRot(), player.getXRot(), kept);
    }

    private static double distance(Spot a, Spot b) {
        return new Vec3(a.x(), a.y(), a.z()).distanceTo(new Vec3(b.x(), b.y(), b.z()));
    }

    private void stopTeleport(ServerPlayer player, EntityTeleportEvent event) {
        if (isFree(player)) return;
        Spot from = new Spot(player.getX(), player.getY(), player.getZ());
        Spot to = new Spot(event.getTargetX(), event.getTargetY(), event.getTargetZ());
        for (StoryBlockEntity<?> block : blocks.in(player.level())) {
            if (block instanceof BorderBlockEntity border && held(player, border, from, to) != null) {
                event.setCanceled(true);
                return;
            }
        }
    }
}

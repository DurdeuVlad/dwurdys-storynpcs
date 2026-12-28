package com.storynpcs.lite.site;

import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import com.storynpcs.runtime.site.Walls;
import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import io.papermc.paper.event.player.PlayerFailMoveEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityCombustByBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.function.Predicate;

/**
 * The server knows only the world, but a player walks on what they see: the game of a player asks the blocks it was
 * sent. Here Paper is told to believe that where a place looks otherwise, and nowhere else, and everything that the
 * blocks of the world would do to somebody who does not see them is left out. The mod changes the game itself for
 * this, which a plugin cannot.
 */
public final class Ground implements Listener {

    /** Only this part of a body is stopped by a wall: whoever has just ducked is still as tall as before for the server. */
    private static final double PART_THAT_COUNTS = 0.5;

    private static ServerPlayer handle(Player player) { return ((CraftPlayer) player).getHandle(); }

    // ---- what players see ----

    @EventHandler public void on(PlayerChunkLoadEvent event) {
        NeoForge.EVENT_BUS.post(new ChunkWatchEvent.Sent(handle(event.getPlayer()),
                new ChunkPos(event.getChunk().getX(), event.getChunk().getZ())));
    }

    @EventHandler(priority = EventPriority.MONITOR) public void on(PlayerQuitEvent event) { SiteSight.forget(event.getPlayer().getUniqueId()); }

    // ---- walking ----

    private static AABB body(ServerPlayer player, double x, double y, double z) {
        double half = player.getBbWidth() / 2;
        return new AABB(x - half, y, z - half, x + half, y + player.getBbHeight() * PART_THAT_COUNTS, z + half);
    }

    /** Paper found a block of the world in the way. */
    @EventHandler(priority = EventPriority.LOW) public void on(PlayerFailMoveEvent event) {
        if (event.getFailReason() != PlayerFailMoveEvent.FailReason.MOVED_WRONGLY
                && event.getFailReason() != PlayerFailMoveEvent.FailReason.CLIPPED_INTO_BLOCK) return;
        ServerPlayer player = handle(event.getPlayer());
        if (!runsInto(player, event.getFrom(), event.getTo(), false)) event.setAllowed(true);
    }

    /** A wall of a look, of which Paper knows nothing. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true) public void on(PlayerMoveEvent event) {
        ServerPlayer player = handle(event.getPlayer());
        if (event.hasChangedPosition() && !player.isSpectator() && runsInto(player, event.getFrom(), event.getTo(), true)) {
            event.setCancelled(true);
        }
    }

    /** @param isFree what is said about somebody who sees no place around in another way than the world */
    private static boolean runsInto(ServerPlayer player, Location from, Location to, boolean isFree) {
        AABB before = body(player, from.getX(), from.getY(), from.getZ()), now = body(player, to.getX(), to.getY(), to.getZ());
        SiteView view = SiteSight.near(player, before.minmax(now));
        return view == null ? !isFree : Walls.getsInto(player, view.over(player.level()), before, now);
    }

    // ---- what blocks do to those who touch them ----

    private static boolean touches(Entity entity, SiteView view, Predicate<BlockState> what) {
        BlockGetter seen = view.over(entity.level());
        return BlockPos.betweenClosedStream(entity.getBoundingBox().inflate(0.01)).anyMatch(pos -> what.test(seen.getBlockState(pos)));
    }

    /** Nobody burns, drowns or suffocates in a block that they do not see. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true) public void on(EntityDamageEvent event) {
        Entity entity = ((CraftEntity) event.getEntity()).getHandle();
        SiteView view = SiteSight.near(entity, entity.getBoundingBox());
        if (view == null) return;
        boolean isReal = switch (event.getCause()) {
            case SUFFOCATION -> SiteSight.isInWall(entity, view);
            case DROWNING -> view.over(entity.level()).getFluidState(BlockPos.containing(entity.getEyePosition())).is(FluidTags.WATER);
            case LAVA -> touches(entity, view, state -> state.getFluidState().is(FluidTags.LAVA));
            case FIRE, CAMPFIRE -> touches(entity, view, state -> state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES));
            case CONTACT -> touches(entity, view, SiteSight::hurts);
            case HOT_FLOOR -> view.at(entity.getOnPos()) == null;
            default -> true;
        };
        if (!isReal) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true) public void on(EntityCombustByBlockEvent event) {
        Entity entity = ((CraftEntity) event.getEntity()).getHandle();
        SiteView view = SiteSight.near(entity, entity.getBoundingBox());
        if (view != null && !touches(entity, view, state -> state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA))) {
            event.setCancelled(true);
        }
    }

    /** Such as a pressure plate under a floor of the look. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true) public void on(EntityInteractEvent event) {
        if (isHidden(((CraftEntity) event.getEntity()).getHandle(), event.getBlock())) event.setCancelled(true);
    }

    private static boolean isHidden(Entity entity, Block block) {
        SiteView view = SiteSight.of(entity);
        return view != null && view.at(((CraftBlock) block).getPosition()) != null;
    }

    /** What burns or stings in a look does so, its water puts out a fire, and nobody is hurt who falls into it. */
    @EventHandler public void on(ServerTickEndEvent event) {
        for (ServerPlayer player : MinecraftServer.getServer().getPlayerList().getPlayers()) {
            SiteView view = player.isSpectator() || !player.isAlive() ? null : SiteSight.near(player, player.getBoundingBox());
            if (view == null) continue;
            feel(player, view);
            // Nobody is thrown out for flying who stands on a floor that others do not see.
            if (standsOn(player, view)) player.connection.resetFlyingTicks();
        }
        SiteLights.tick();
    }

    private static boolean standsOn(ServerPlayer player, SiteView view) {
        return BlockPos.betweenClosedStream(player.getBoundingBox().inflate(0.0625).expandTowards(0, -0.55, 0)).anyMatch(pos -> {
            BlockState seen = view.at(pos);
            return seen != null && !seen.isAir();
        });
    }

    private static void feel(ServerPlayer player, SiteView view) {
        ServerLevel level = player.level();
        InsideBlockEffectApplier.StepBasedCollector effects = new InsideBlockEffectApplier.StepBasedCollector();
        int touched = 0;
        for (BlockPos pos : BlockPos.betweenClosed(player.getBoundingBox().deflate(1.0E-5))) {
            BlockState seen = view.at(pos);
            if (seen == null) continue;
            if (!seen.getFluidState().isEmpty() || seen.is(BlockTags.CLIMBABLE)) player.resetFallDistance();
            BlockState felt = SiteSight.hurts(seen) ? seen : seen.getFluidState().createLegacyBlock();
            if (!(felt.getBlock() instanceof LiquidBlock) && !SiteSight.hurts(felt)) continue;
            // Paper asks where it was, and fails without an answer.
            effects.advanceStep(touched++, pos.immutable());
            felt.entityInside(level, pos.immutable(), player, effects, true);
            felt.getFluidState().entityInside(level, pos.immutable(), player, effects);
        }
        if (touched > 0) effects.applyAndClear(player);
    }

    // ---- clicks ----

    @EventHandler(priority = EventPriority.LOWEST) public void on(PlayerInteractEvent event) {
        ServerPlayer player = handle(event.getPlayer());
        if (event.getAction() == Action.PHYSICAL) {
            if (event.getClickedBlock() != null && isHidden(player, event.getClickedBlock())) event.setCancelled(true);
        } else if (event.getAction() == Action.LEFT_CLICK_BLOCK && event.getClickedBlock() != null) {
            var hit = NeoForge.EVENT_BUS.post(new LeftClickBlock(player, ((CraftBlock) event.getClickedBlock()).getPosition()));
            if (hit.isCanceled()) event.setCancelled(true);
        } else if (event.getAction().isRightClick() && event.getHand() != null) {
            var hand = org.bukkit.craftbukkit.CraftEquipmentSlot.getHand(event.getHand());
            if (player.getItemInHand(hand).getItem() instanceof BucketItem
                    && NeoForge.EVENT_BUS.post(new RightClickItem(player, hand)).isCanceled()) event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true) public void on(BlockBreakEvent event) {
        change(event.getPlayer(), event.getBlock(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true) public void on(PlayerBucketEmptyEvent event) { bucket(event); }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true) public void on(PlayerBucketFillEvent event) { bucket(event); }

    private static void bucket(PlayerBucketEvent event) { change(event.getPlayer(), event.getBlock(), event); }

    private static void change(Player player, Block block, Cancellable event) {
        if (NeoForge.EVENT_BUS.post(new BreakBlockEvent(handle(player), ((CraftBlock) block).getPosition())).isCanceled()) event.setCancelled(true);
    }
}

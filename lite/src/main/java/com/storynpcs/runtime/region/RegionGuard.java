package com.storynpcs.runtime.region;

import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.lite.Tool;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.party.KillCredit;
import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.craftbukkit.damage.CraftDamageSource;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event.Result;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Replaces the mod's class of this name: keeps to the rules of regions with the events of Paper. What
 * nobody forbids stays exactly as the game and other plugins have it.
 */
public final class RegionGuard implements Listener {
    private final Regions regions;

    public RegionGuard(Regions regions) { this.regions = regions; }

    public void register(IEventBus bus) {
        var plugin = JavaPlugin.getProvidingPlugin(RegionGuard.class);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private static Entity entity(org.bukkit.entity.Entity bukkit) { return ((CraftEntity) bukkit).getHandle(); }

    private static ServerPlayer player(org.bukkit.entity.Player bukkit) { return (ServerPlayer) entity(bukkit); }

    private static BlockPos place(Block block) { return ((CraftBlock) block).getPosition(); }

    private static Level level(Block block) { return ((CraftWorld) block.getWorld()).getHandle(); }

    private boolean isForbidden(ServerPlayer player, BlockPos place, RegionRule rule) {
        return regions.forbidding(player.level(), place, rule).isPresent() && !regions.isFree(player);
    }

    /** Like {@link #isForbidden}, and says so. */
    private boolean refuses(ServerPlayer player, BlockPos place, RegionRule rule) {
        if (!isForbidden(player, place, rule)) return false;
        player.displayClientMessage(PlayerText.of("message.storynpcs.region.no." + rule.key())
                .withStyle(ChatFormatting.RED), true);
        return true;
    }

    private void refuse(Cancellable event, org.bukkit.entity.Player bukkit, BlockPos place, RegionRule rule) {
        if (refuses(player(bukkit), place, rule)) event.setCancelled(true);
    }

    // ---- players and blocks ----

    @EventHandler(ignoreCancelled = true) public void on(BlockBreakEvent event) {
        refuse(event, event.getPlayer(), place(event.getBlock()), RegionRule.BUILD);
    }

    @EventHandler(ignoreCancelled = true) public void on(BlockPlaceEvent event) {
        refuse(event, event.getPlayer(), place(event.getBlock()), RegionRule.BUILD);
    }

    @EventHandler(ignoreCancelled = true) public void on(PlayerBucketEmptyEvent event) {
        refuse(event, event.getPlayer(), place(event.getBlock()), RegionRule.BUILD);
    }

    @EventHandler(ignoreCancelled = true) public void on(PlayerBucketFillEvent event) {
        refuse(event, event.getPlayer(), place(event.getBlock()), RegionRule.BUILD);
    }

    @EventHandler public void on(PlayerInteractEvent event) {
        Block clicked = event.getClickedBlock();
        if (clicked == null || !regions.inUse() || event.useInteractedBlock() == Result.DENY && event.useItemInHand() == Result.DENY) return;
        ServerPlayer player = player(event.getPlayer());
        BlockPos place = place(clicked);
        BlockState block = player.level().getBlockState(place);
        if (event.getAction() == Action.PHYSICAL) {
            // Trampling is quiet, as in the mod. Plates may be stepped on.
            if (block.getBlock() instanceof FarmBlock && isForbidden(player, place, RegionRule.BUILD)) event.setCancelled(true);
        } else if (event.getAction() == Action.LEFT_CLICK_BLOCK) {
            if (block.getBlock() instanceof DragonEggBlock) refuse(event, event.getPlayer(), place, RegionRule.BUILD);
        } else {
            RegionRule rule = ruleFor(player.level(), place, block);
            boolean isKnown = rule != RegionRule.USE || answersToClicks(player.level(), place, block);
            if (isKnown ? refuses(player, place, rule) : isForbidden(player, place, rule)) {
                event.setUseInteractedBlock(Result.DENY);
            }
            // Blocks have an event of their own, which knows where they end up.
            var held = event.getHand() == org.bukkit.inventory.EquipmentSlot.OFF_HAND ? player.getOffhandItem() : player.getMainHandItem();
            if (!held.isEmpty() && !(held.getItem() instanceof BlockItem) && !Tool.isTool(held)
                    && (isForbidden(player, place, RegionRule.BUILD) || isForbidden(player,
                    place.relative(CraftBlock.blockFaceToNotch(event.getBlockFace())), RegionRule.BUILD))) {
                event.setUseItemInHand(Result.DENY);
            }
        }
    }

    private static RegionRule ruleFor(Level level, BlockPos place, BlockState block) {
        if (block.getBlock() instanceof SignBlock || block.getBlock() instanceof FlowerPotBlock
                || block.getBlock() instanceof AbstractCandleBlock || block.getBlock() instanceof DragonEggBlock) {
            return RegionRule.BUILD;
        }
        return level.getBlockEntity(place) instanceof Container ? RegionRule.CONTAINERS : RegionRule.USE;
    }

    /** Whether a player expects something to happen, so that nobody reads a refusal for clicking on dirt. */
    private static boolean answersToClicks(Level level, BlockPos place, BlockState block) {
        return block.is(BlockTags.DOORS) || block.is(BlockTags.TRAPDOORS) || block.is(BlockTags.FENCE_GATES)
                || block.is(BlockTags.BUTTONS) || block.is(BlockTags.BEDS) || block.is(BlockTags.ANVIL)
                || block.getBlock() instanceof LeverBlock || block.getMenuProvider(level, place) != null;
    }

    // ---- players and what stands or hangs there ----

    private static boolean isDecoration(Entity entity) {
        return entity instanceof HangingEntity || entity instanceof ArmorStand;
    }

    @EventHandler(ignoreCancelled = true) public void on(PlayerInteractEntityEvent event) {
        Entity target = entity(event.getRightClicked());
        if (isDecoration(target)) refuse(event, event.getPlayer(), target.blockPosition(), RegionRule.BUILD);
        else if (target instanceof ContainerEntity) refuse(event, event.getPlayer(), target.blockPosition(), RegionRule.CONTAINERS);
    }

    @EventHandler(ignoreCancelled = true) public void on(PlayerArmorStandManipulateEvent event) {
        refuse(event, event.getPlayer(), entity(event.getRightClicked()).blockPosition(), RegionRule.BUILD);
    }

    @EventHandler(ignoreCancelled = true) public void on(PlayerItemFrameChangeEvent event) {
        refuse(event, event.getPlayer(), entity(event.getItemFrame()).blockPosition(), RegionRule.BUILD);
    }

    @EventHandler(ignoreCancelled = true) public void on(HangingPlaceEvent event) {
        if (event.getPlayer() != null) refuse(event, event.getPlayer(), entity(event.getEntity()).blockPosition(), RegionRule.BUILD);
    }

    @EventHandler(ignoreCancelled = true) public void on(HangingBreakEvent event) {
        Entity hanging = entity(event.getEntity());
        if (event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION) {
            if (regions.forbidding(hanging.level(), hanging.blockPosition(), RegionRule.EXPLOSIONS).isPresent()) event.setCancelled(true);
        } else if (event instanceof HangingBreakByEntityEvent by && by.getRemover() != null) {
            refuseBehind(event, entity(by.getRemover()), hanging);
        }
    }

    private void refuseBehind(Cancellable event, Entity attacker, Entity target) {
        ServerPlayer player = KillCredit.playerBehind(attacker);
        if (player != null && refuses(player, target.blockPosition(), RegionRule.BUILD)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true) public void on(VehicleDamageEvent event) {
        Entity vehicle = entity(event.getVehicle());
        if (vehicle instanceof ContainerEntity && event.getAttacker() != null) {
            refuseBehind(event, entity(event.getAttacker()), vehicle);
        }
    }

    @EventHandler(ignoreCancelled = true) public void on(EntityDamageEvent event) {
        if (!regions.inUse()) return;
        Entity victim = entity(event.getEntity());
        Entity behind = ((CraftDamageSource) event.getDamageSource()).getHandle().getEntity();
        if (isDecoration(victim)) {
            boolean blast = event.getCause() == DamageCause.ENTITY_EXPLOSION || event.getCause() == DamageCause.BLOCK_EXPLOSION;
            if (blast && regions.forbidding(victim.level(), victim.blockPosition(), RegionRule.EXPLOSIONS).isPresent()) {
                event.setCancelled(true);
            } else if (behind != null) {
                refuseBehind(event, behind, victim);
            }
            return;
        }
        if (!(victim instanceof ServerPlayer)) return;
        ServerPlayer attacker = KillCredit.playerBehind(behind);
        if (attacker == null || attacker == victim) return;
        if (refuses(attacker, victim.blockPosition(), RegionRule.PVP)
                || attacker.level() == victim.level() && refuses(attacker, attacker.blockPosition(), RegionRule.PVP)) {
            event.setCancelled(true);
        }
    }

    // ---- the world ----

    @EventHandler(ignoreCancelled = true) public void on(EntityExplodeEvent event) { spare(event.blockList()); }

    @EventHandler(ignoreCancelled = true) public void on(BlockExplodeEvent event) { spare(event.blockList()); }

    private void spare(List<Block> blocks) {
        if (!regions.inUse()) return;
        blocks.removeIf(block -> regions.forbidding(level(block), place(block), RegionRule.EXPLOSIONS).isPresent());
    }

    /** NPCs work as their job says; their owner put them there. Sand that falls is no mob. */
    @EventHandler(ignoreCancelled = true) public void on(EntityChangeBlockEvent event) {
        Entity mob = entity(event.getEntity());
        if (!(mob instanceof net.minecraft.world.entity.Mob) || mob instanceof StoryNpcEntity) return;
        if (regions.forbidding(mob.level(), place(event.getBlock()), RegionRule.MOB_GRIEFING).isPresent()) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true) public void on(EntityInteractEvent event) {
        BlockPos place = place(event.getBlock());
        Level level = level(event.getBlock());
        if (level.getBlockState(place).getBlock() instanceof FarmBlock
                && regions.forbidding(level, place, RegionRule.MOB_GRIEFING).isPresent()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void on(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != SpawnReason.NATURAL && event.getSpawnReason() != SpawnReason.PATROL) return;
        Entity mob = entity(event.getEntity());
        if (mob.getType().getCategory() != MobCategory.MONSTER || mob instanceof StoryNpcEntity) return;
        var where = event.getLocation();
        if (regions.forbidding(((CraftWorld) where.getWorld()).getHandle(),
                BlockPos.containing(where.getX(), where.getY(), where.getZ()), RegionRule.MONSTERS).isPresent()) {
            event.setCancelled(true);
        }
    }
}

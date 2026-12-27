package com.storynpcs.runtime.region;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.CreatorToolItem;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.party.KillCredit;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PlaceOnWaterBlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.minecraft.util.TriState;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/** Keeps to the rules of regions. What nobody forbids stays exactly as the game and other mods have it. */
public final class RegionGuard {

    private final Regions regions;

    public RegionGuard(Regions regions) {
        this.regions = regions;
    }

    public void register(IEventBus bus) {
        bus.addListener(EventPriority.HIGH, this::onBreak);
        bus.addListener(EventPriority.HIGH, this::onPlace);
        bus.addListener(EventPriority.HIGH, this::onTrample);
        bus.addListener(EventPriority.HIGH, this::onHitBlock);
        bus.addListener(EventPriority.HIGH, this::onUseBlock);
        bus.addListener(EventPriority.HIGH, this::onUseItem);
        bus.addListener(EventPriority.HIGH, this::onUseEntity);
        bus.addListener(EventPriority.HIGH, this::onUseEntityPart);
        bus.addListener(EventPriority.HIGH, this::onAttack);
        bus.addListener(EventPriority.HIGH, this::onShot);
        bus.addListener(EventPriority.HIGH, this::onDamage);
        bus.addListener(EventPriority.HIGH, this::onExplosion);
        bus.addListener(EventPriority.HIGH, this::onGriefing);
        bus.addListener(EventPriority.HIGH, this::onSpawn);
    }

    // ---- players ----

    private boolean isForbidden(ServerPlayer player, BlockPos place, RegionRule rule) {
        return regions.forbidding(player.level(), place, rule).isPresent() && !regions.isFree(player);
    }

    /** Like {@link #isForbidden}, and says so. */
    private boolean refuses(ServerPlayer player, BlockPos place, RegionRule rule) {
        if (!isForbidden(player, place, rule)) return false;
        say(player, rule);
        return true;
    }

    private static void say(ServerPlayer player, RegionRule rule) {
        player.sendSystemMessage(PlayerText.of("message.storynpcs.region.no." + rule.key())
                .withStyle(ChatFormatting.RED), true);
    }

    /** The game on the player's side already did it, so it needs to hear how things really are. */
    private static void correct(ServerPlayer player) { player.inventoryMenu.sendAllDataToRemote(); }

    private void onBreak(BreakBlockEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && refuses(player, event.getPos(), RegionRule.BUILD)) {
            event.setCanceled(true);
        }
    }

    private void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && refuses(player, event.getPos(), RegionRule.BUILD)) {
            event.setCanceled(true);
            correct(player);
        }
    }

    private void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (!(event.getLevel() instanceof Level level) || level.isClientSide()) return;
        boolean forbidden = event.getEntity() instanceof ServerPlayer player
                ? isForbidden(player, event.getPos(), RegionRule.BUILD)
                : regions.forbidding(level, event.getPos(), RegionRule.MOB_GRIEFING).isPresent();
        if (forbidden) event.setCanceled(true);
    }

    /** A dragon egg jumps away when it is hit. */
    private void onHitBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof DragonEggBlock
                && refuses(player, event.getPos(), RegionRule.BUILD)) {
            event.setUseBlock(TriState.FALSE);
        }
    }

    private void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !regions.inUse()) return;
        BlockPos place = event.getPos();
        BlockState block = event.getLevel().getBlockState(place);
        ItemStack held = event.getItemStack();
        RegionRule rule = ruleFor(event.getLevel(), place, block);
        if (rule != null) {
            boolean isKnown = rule != RegionRule.USE || answersToClicks(event.getLevel(), place, block);
            if (isKnown ? refuses(player, place, rule) : isForbidden(player, place, rule)) {
                event.setUseBlock(TriState.FALSE);
            }
        }
        // Blocks have an event of their own, which knows where they end up.
        if (!held.isEmpty() && !(held.getItem() instanceof BlockItem) && !(held.getItem() instanceof CreatorToolItem)
                && (isForbidden(player, place, RegionRule.BUILD)
                || event.getFace() != null && isForbidden(player, place.relative(event.getFace()), RegionRule.BUILD))) {
            event.setUseItem(TriState.FALSE);
            correct(player);
        }
    }

    /** What clicking on a block is; null for the blocks of this mod, which are there for players. */
    private static RegionRule ruleFor(Level level, BlockPos place, BlockState block) {
        if (BuiltInRegistries.BLOCK.getKey(block.getBlock()).getNamespace().equals(StoryNpcs.MOD_ID)) return null;
        if (block.getBlock() instanceof SignBlock || block.getBlock() instanceof FlowerPotBlock
                || block.getBlock() instanceof AbstractCandleBlock || block.getBlock() instanceof DragonEggBlock) {
            return RegionRule.BUILD;
        }
        return level.getBlockEntity(place) instanceof Container
                || level.getCapability(Capabilities.Item.BLOCK, place, null) != null
                ? RegionRule.CONTAINERS : RegionRule.USE;
    }

    /** Whether a player expects something to happen, so that nobody reads a refusal for clicking on dirt. */
    private static boolean answersToClicks(Level level, BlockPos place, BlockState block) {
        return block.is(BlockTags.DOORS) || block.is(BlockTags.TRAPDOORS) || block.is(BlockTags.FENCE_GATES)
                || block.is(BlockTags.BUTTONS) || block.is(BlockTags.BEDS) || block.is(BlockTags.ANVIL)
                || block.getBlock() instanceof LeverBlock || block.getMenuProvider(level, place) != null;
    }

    /** Water, lava and lily pads go where the player looks, without a click on a block. */
    private void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !regions.inUse()) return;
        var item = event.getItemStack().getItem();
        if (!(item instanceof BucketItem) && !(item instanceof PlaceOnWaterBlockItem)) return;
        if (player.pick(player.blockInteractionRange(), 1.0F, true) instanceof BlockHitResult hit
                && (refuses(player, hit.getBlockPos(), RegionRule.BUILD)
                || refuses(player, hit.getBlockPos().relative(hit.getDirection()), RegionRule.BUILD))) {
            refuse(event, player);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    private void onUseEntity(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity() instanceof ServerPlayer player && refusesTouch(player, event.getTarget())) {
            refuse(event, player);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    private void onUseEntityPart(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getEntity() instanceof ServerPlayer player && refusesTouch(player, event.getTarget())) {
            refuse(event, player);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    private static void refuse(ICancellableEvent event, ServerPlayer player) {
        event.setCanceled(true);
        correct(player);
    }

    private boolean refusesTouch(ServerPlayer player, Entity target) {
        return isDecoration(target) && refuses(player, target.blockPosition(), RegionRule.BUILD)
                || target instanceof ContainerEntity && refuses(player, target.blockPosition(), RegionRule.CONTAINERS);
    }

    private static boolean isDecoration(Entity entity) {
        return entity instanceof HangingEntity || entity instanceof ArmorStand;
    }

    private void onAttack(AttackEntityEvent event) {
        Entity target = event.getTarget();
        if (event.getEntity() instanceof ServerPlayer player
                && (isDecoration(target) || target instanceof ContainerEntity)
                && refuses(player, target.blockPosition(), RegionRule.BUILD)) {
            event.setCanceled(true);
        }
    }

    private void onShot(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit && isDecoration(hit.getEntity())
                && KillCredit.playerBehind(event.getProjectile()) instanceof ServerPlayer shooter
                && refuses(shooter, hit.getEntity().blockPosition(), RegionRule.BUILD)) {
            event.setCanceled(true);
        }
    }

    /** For operators too: this rule protects the others, who could not even strike back. */
    private boolean forbidsFight(ServerPlayer player) {
        return regions.forbidding(player.level(), player.blockPosition(), RegionRule.PVP).isPresent();
    }

    private void onDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer victim) || !regions.inUse()) return;
        ServerPlayer attacker = KillCredit.playerBehind(event.getSource().getEntity());
        if (attacker == null || attacker == victim) return;
        if (forbidsFight(victim) || attacker.level() == victim.level() && forbidsFight(attacker)) {
            say(attacker, RegionRule.PVP);
            event.setCanceled(true);
        }
    }

    // ---- the world ----

    private void onExplosion(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (level.isClientSide() || !regions.inUse()) return;
        event.getAffectedBlocks().removeIf(place ->
                regions.forbidding(level, place, RegionRule.EXPLOSIONS).isPresent());
        event.getAffectedEntities().removeIf(entity -> isDecoration(entity)
                && regions.forbidding(level, entity.blockPosition(), RegionRule.EXPLOSIONS).isPresent());
    }

    /** NPCs of this mod work as their job says; their owner put them there. */
    private void onGriefing(EntityMobGriefingEvent event) {
        Entity mob = event.getEntity();
        if (mob == null || mob.level().isClientSide() || mob instanceof StoryNpcEntity) return;
        if (regions.forbidding(mob.level(), mob.blockPosition(), RegionRule.MOB_GRIEFING).isPresent()) {
            event.setCanGrief(false);
        }
    }

    private void onSpawn(FinalizeSpawnEvent event) {
        var mob = event.getEntity();
        if (event.getSpawnType() != EntitySpawnReason.NATURAL && event.getSpawnType() != EntitySpawnReason.PATROL) return;
        if (mob.getType().getCategory() != MobCategory.MONSTER || mob instanceof StoryNpcEntity) return;
        BlockPos place = BlockPos.containing(event.getX(), event.getY(), event.getZ());
        if (regions.forbidding(event.getLevel().getLevel(), place, RegionRule.MONSTERS).isPresent()) {
            event.setSpawnCancelled(true);
        }
    }
}

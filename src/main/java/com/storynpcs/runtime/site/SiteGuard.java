package com.storynpcs.runtime.site;

import com.storynpcs.item.CreatorToolItem;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.minecraft.util.TriState;
import net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/** What players do to the blocks of a look: they open its doors and use its work tables, and cannot take it apart. */
public final class SiteGuard {

    private final Sites sites;

    public SiteGuard(Sites sites) {
        this.sites = sites;
    }

    public void register(IEventBus bus) {
        bus.addListener(this::onChunk);
        bus.addListener(this::onLogin);
        bus.addListener(this::onChangedDimension);
        bus.addListener(this::onRespawn);
        bus.addListener(this::onLogout);
        bus.addListener(SiteGuard::onSleep);
        bus.addListener(EventPriority.HIGHEST, this::onUse);
        bus.addListener(EventPriority.HIGHEST, this::onHit);
        bus.addListener(EventPriority.HIGHEST, this::onBreak);
        bus.addListener(EventPriority.HIGHEST, this::onPlace);
        bus.addListener(EventPriority.HIGHEST, this::onUseItem);
    }

    private void onChunk(ChunkWatchEvent.Sent event) {
        SiteView view = SiteSight.of(event.getPlayer());
        if (view != null) SitePackets.chunk(event.getPlayer(), view, event.getPos());
    }

    private void onLogin(PlayerEvent.PlayerLoggedInEvent event) { arrived(event); }

    private void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) { arrived(event); }

    private void onRespawn(PlayerEvent.PlayerRespawnEvent event) { arrived(event); }

    private void arrived(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sites.onArrival(player);
    }

    private void onLogout(PlayerEvent.PlayerLoggedOutEvent event) { sites.forget(event.getEntity().getUUID()); }

    /** An NPC sleeps on in a bed that is only in its look. */
    private static void onSleep(CanContinueSleepingEvent event) {
        SiteView view = SiteSight.of(event.getEntity());
        BlockPos bed = view == null ? null : event.getEntity().getSleepingPos().orElse(null);
        if (bed != null && view.at(bed) != null) event.setContinueSleeping(view.at(bed).is(BlockTags.BEDS));
    }

    // ---- clicks ----

    private void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        SiteView view = SiteSight.of(player);
        BlockPos pos = event.getPos();
        BlockState seen = view == null ? null : view.at(pos);
        if (seen == null) return;
        if (event.getItemStack().getItem() instanceof CreatorToolItem) {
            event.setUseBlock(TriState.FALSE);
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.PASS);
        // The game of the player has already taken the block out of the hand.
        if (!event.getItemStack().isEmpty()) player.inventoryMenu.sendAllDataToRemote();
        boolean isBuilding = player.isSecondaryUseActive() && !event.getItemStack().isEmpty();
        if (!isBuilding && opensByHand(seen)) {
            open(sites, player, view.around(pos), pos, seen, !seen.getValue(BlockStateProperties.OPEN));
            event.setCancellationResult(InteractionResult.SUCCESS);
        } else if (!isBuilding && !seen.hasBlockEntity() && seen.getMenuProvider(player.level(), pos) != null) {
            player.openMenu(seen.getMenuProvider(player.level(), pos));
            event.setCancellationResult(InteractionResult.SUCCESS);
        } else if (event.getItemStack().getItem() instanceof BlockItem) {
            explain(player);
        }
    }

    private static boolean opensByHand(BlockState state) {
        return state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WOODEN_TRAPDOORS) || DoorBlock.isWoodenDoor(state);
    }

    /** Opens or closes a door, trapdoor or gate of a look for everybody who sees it. */
    public static void open(Sites sites, LivingEntity who, LookBlocks look, BlockPos pos, BlockState state, boolean open) {
        if (!(who.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        BlockState changed = state.setValue(BlockStateProperties.OPEN, open);
        sites.set(level, look, pos, changed);
        if (state.getBlock() instanceof DoorBlock) {
            BlockPos other = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            BlockState half = look.at(other.getX(), other.getY(), other.getZ());
            if (half != null && half.is(state.getBlock())) sites.set(level, look, other, half.setValue(DoorBlock.OPEN, open));
        }
        // The game of a player who clicked plays the sound by itself.
        sites.play(level, look, pos, sound(state, open), who instanceof ServerPlayer player ? player : null);
    }

    private static SoundEvent sound(BlockState state, boolean open) {
        if (state.getBlock() instanceof DoorBlock door) return open ? door.type().doorOpen() : door.type().doorClose();
        if (state.is(BlockTags.TRAPDOORS)) return open ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE;
        return open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE;
    }

    // ---- nobody changes the world where they do not see it ----

    private void onHit(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        SiteView view = SiteSight.of(player);
        if (view == null || view.at(event.getPos()) == null) return;
        event.setCanceled(true);
        if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START && player.mayBuild()) explain(player);
    }

    private void onBreak(BreakBlockEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && (isOtherwise(player, event.getPos()) || isScenery(player, event.getPos()))) {
            event.setCanceled(true);
        }
    }

    private void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !isOtherwise(player, event.getPos()) && !isScenery(player, event.getPos())) return;
        event.setCanceled(true);
        player.inventoryMenu.sendAllDataToRemote();
    }

    /** Buckets go where the player looks. */
    private void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || SiteSight.of(player) == null
                || !(event.getItemStack().getItem() instanceof net.minecraft.world.item.BucketItem)) return;
        if (player.pick(player.blockInteractionRange(), 1.0F, true) instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                && (isOtherwise(player, hit.getBlockPos()) || isOtherwise(player, hit.getBlockPos().relative(hit.getDirection())))) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            player.inventoryMenu.sendAllDataToRemote();
        }
    }

    /** Whether a player sees a look at this place, and says why nothing can be built there. */
    private static boolean isOtherwise(ServerPlayer player, BlockPos pos) {
        SiteView view = SiteSight.of(player);
        if (view == null || view.around(pos) == null) return false;
        explain(player);
        return true;
    }

    /** Whether a player builds a look and has left the box that is saved. */
    private boolean isScenery(ServerPlayer player, BlockPos pos) {
        if (!sites.workshop().isScenery(player.level(), pos)) return false;
        player.sendOverlayMessage(PlayerText.of("message.storynpcs.site.scenery").withStyle(ChatFormatting.RED));
        return true;
    }

    private static void explain(ServerPlayer player) {
        player.sendOverlayMessage(PlayerText.of("message.storynpcs.site." + (Right.SITES.has(player) ? "no_building_staff" : "no_building"))
                .withStyle(ChatFormatting.RED));
    }
}

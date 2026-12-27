package com.storynpcs.lite;

import com.storynpcs.item.RegionWandItem;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Lets the mod's tools do their work when somebody clicks with one. */
final class Tools implements Listener {
    /** When somebody last clicked something: a client says after such a click that it uses the item, too. */
    private final Map<UUID, Integer> clicked = new HashMap<>();
    /** The two messages of one click can arrive in different ticks. Who holds the button clicks every 4 ticks. */
    private static final int SAME_CLICK_TICKS = 3;

    private static InteractionHand hand(EquipmentSlot slot) {
        return slot == EquipmentSlot.OFF_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    @EventHandler(priority = EventPriority.HIGH) public void on(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (event.getHand() == null || action == Action.PHYSICAL) return;
        var player = ((CraftPlayer) event.getPlayer()).getHandle();
        InteractionHand hand = hand(event.getHand());
        Tool tool = Tool.of(player.getItemInHand(hand));
        if (tool == null) return;
        // Nobody wants to break the block. For marking corners, either button is right.
        event.setCancelled(true);
        if (action.isLeftClick() && (action != Action.LEFT_CLICK_BLOCK || !(tool.behavior() instanceof RegionWandItem))) return;
        int now = Bukkit.getCurrentTick();
        if (now - clicked.getOrDefault(player.getUUID(), -SAME_CLICK_TICKS) < SAME_CLICK_TICKS) return;
        clicked.put(player.getUUID(), now);
        InteractionResult result = InteractionResult.PASS;
        if (event.getClickedBlock() != null) {
            BlockPos pos = ((CraftBlock) event.getClickedBlock()).getPosition();
            var at = event.getInteractionPoint();
            Vec3 point = at == null ? Vec3.atCenterOf(pos) : new Vec3(at.getX(), at.getY(), at.getZ());
            result = tool.behavior().useOn(new UseOnContext(player, hand,
                    new BlockHitResult(point, CraftBlock.blockFaceToNotch(event.getBlockFace()), pos, false)));
        }
        if (result == InteractionResult.PASS) tool.behavior().use(player.level(), player, hand);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void on(PlayerInteractEntityEvent event) {
        var player = ((CraftPlayer) event.getPlayer()).getHandle();
        InteractionHand hand = hand(event.getHand());
        Tool tool = Tool.of(player.getItemInHand(hand));
        if (tool == null || !(((CraftEntity) event.getRightClicked()).getHandle() instanceof LivingEntity target)) return;
        event.setCancelled(true);
        clicked.put(player.getUUID(), Bukkit.getCurrentTick());
        tool.behavior().interactLivingEntity(player.getItemInHand(hand), player, target, hand);
    }

    @EventHandler(ignoreCancelled = true) public void on(PrePlayerAttackEntityEvent event) {
        var player = ((CraftPlayer) event.getPlayer()).getHandle();
        Tool tool = Tool.of(player.getMainHandItem());
        if (tool == null) return;
        event.setCancelled(tool.behavior().onLeftClickEntity(player.getMainHandItem(), player,
                ((CraftEntity) event.getAttacked()).getHandle()));
    }

    @EventHandler public void on(PlayerQuitEvent event) { clicked.remove(event.getPlayer().getUniqueId()); }
}

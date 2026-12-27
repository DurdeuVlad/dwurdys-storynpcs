package com.storynpcs.item;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * Wages and fees, paid from a player's inventory in whatever item their NPC asks for. Coins come
 * from and go to the wallet, see {@link Coins}.
 */
public final class Payment {

    private Payment() {}

    private static Optional<Item> item(ItemKind kind) {
        return SavedItemData.item(new ResourceLocation(
                kind.itemId().getNamespace(), kind.itemId().getPath()));
    }

    /** {@code count} of the item; empty when no installed mod has it or its data is unreadable. */
    public static Optional<ItemStack> stack(HolderLookup.Provider registries, ItemKind kind, int count) {
        try {
            return item(kind).map(item -> SavedItemData.stack(registries, item, count, kind.data()));
        } catch (RuntimeException unreadableData) {
            return Optional.empty();
        }
    }

    /** What to call the item; its id when it does not exist here. */
    public static Component name(HolderLookup.Provider registries, ItemKind kind) {
        return stack(registries, kind, 1).map(ItemStack::getHoverName)
                .orElseGet(() -> Component.literal(kind.itemId().toString()));
    }

    /** "3 x Gold Ingot", or "3 Coins". */
    public static Component amount(HolderLookup.Provider registries, ItemKind kind, int count) {
        if (kind.isCoins()) return Coins.amount(count);
        return Component.translatable("gui.storynpcs.price", count, name(registries, kind));
    }

    /** How many of the item the player carries; none when it does not exist here. */
    public static int held(Player player, ItemKind kind) {
        if (kind.isCoins()) return Coins.held(player);
        if (stack(player.level().registryAccess(), kind, 1).isEmpty()) return 0;
        Item item = item(kind).orElseThrow();
        return player.getInventory().items.stream()
                .filter(slot -> SavedItemData.matches(player.level().registryAccess(), slot, item, kind.data()))
                .mapToInt(ItemStack::getCount).sum();
    }

    /** "You need 5 x Gold Ingot. You have 2."; empty when the player has enough or no such item exists here. */
    public static Optional<MutableComponent> missing(Player player, ItemKind kind, int needed) {
        int held = held(player, kind);
        if (held < needed && kind.isCoins()) {
            return Optional.of(PlayerText.of("message.storynpcs.coins.needs", Coins.amount(needed), Coins.amount(held)));
        }
        if (held >= needed || stack(player.level().registryAccess(), kind, 1).isEmpty()) return Optional.empty();
        return Optional.of(PlayerText.of("message.storynpcs.trade.needs", needed,
                name(player.level().registryAccess(), kind), held));
    }

    /** Takes the items. The caller has checked {@link #held}. */
    public static void take(ServerPlayer player, ItemKind kind, int count) {
        if (kind.isCoins()) {
            Coins.take(player, count);
            return;
        }
        Item item = item(kind).orElseThrow(() -> new IllegalStateException("no such item: " + kind.itemId()));
        int left = count;
        for (ItemStack slot : player.getInventory().items) {
            if (left > 0 && SavedItemData.matches(player.level().registryAccess(), slot, item, kind.data())) {
                int taken = Math.min(slot.getCount(), left);
                slot.shrink(taken);
                left -= taken;
            }
        }
        if (left > 0) throw new IllegalStateException("the player had less than the price");
    }

    /** Hands items over, or back after a payment; what does not fit is dropped. */
    public static void give(ServerPlayer player, ItemKind kind, int count) {
        if (kind.isCoins()) {
            Coins.give(player, count);
            return;
        }
        ItemStack one = stack(player.level().registryAccess(), kind, 1)
                .orElseThrow(() -> new IllegalStateException("no such item: " + kind.itemId()));
        for (int left = count; left > 0; left -= one.getMaxStackSize()) {
            ItemStack part = one.copyWithCount(Math.min(left, one.getMaxStackSize()));
            if (!player.getInventory().add(part)) player.drop(part, false);
        }
    }
}

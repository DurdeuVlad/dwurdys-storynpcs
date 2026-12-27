package com.storynpcs.item;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/** Replaces the mod's class of this name: Lite has no coins yet, so nobody has any and nobody gets any. */
public final class Coins {
    private Coins() {}

    public static int inWallet(Player player) { return 0; }

    public static int held(Player player) { return 0; }

    public static int in(ItemStack stack) { return 0; }

    public static void take(ServerPlayer player, int amount) {
        if (amount > 0) throw new IllegalStateException("the player had less than the price");
    }

    public static void give(ServerPlayer player, int amount) {}

    public static int absorb(ServerPlayer player, ItemStack stack) { return 0; }

    public static void setWallet(ServerPlayer player, int amount) {}

    public static void tell(ServerPlayer player) {}

    public static ItemStack stack(int amount) { return ItemStack.EMPTY; }

    /** "1 Coin" or "2,500 Coins". */
    public static MutableComponent amount(long amount) {
        return Component.translatable(amount == 1 ? "gui.storynpcs.coin" : "gui.storynpcs.coins",
                String.format(Locale.ROOT, "%,d", amount));
    }
}

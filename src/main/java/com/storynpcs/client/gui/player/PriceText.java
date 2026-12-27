package com.storynpcs.client.gui.player;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.item.Coins;
import com.storynpcs.item.Payment;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Readable prices: "3 x Gold Ingot". */
public final class PriceText {

    private PriceText() {}

    public static Component of(ItemKind item, int count) {
        var level = Minecraft.getInstance().level;
        return level == null ? Component.literal(count + " x " + ItemKind.orEmerald(item).itemId())
                : Payment.amount(level.registryAccess(), ItemKind.orEmerald(item), count);
    }

    /** What the player has to pay with, for the header of a window. */
    public static Component coins() {
        return Component.translatable("gui.storynpcs.coins.you_have", Coins.amount(Coins.held(Minecraft.getInstance().player)));
    }

    /** The same, or null for a player without coins, such as everybody on a server that does not use them. */
    public static Component coinsIfAny() {
        return Coins.held(Minecraft.getInstance().player) > 0 ? coins() : null;
    }
}

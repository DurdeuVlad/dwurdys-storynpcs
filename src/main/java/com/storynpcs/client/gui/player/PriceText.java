package com.storynpcs.client.gui.player;

import com.storynpcs.domain.common.ItemKind;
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
}

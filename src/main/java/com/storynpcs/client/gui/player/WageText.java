package com.storynpcs.client.gui.player;

import com.storynpcs.domain.common.ItemKind;
import net.minecraft.network.chat.Component;

/** Readable wage captions: "3 x Emerald a day" instead of raw ticks. */
final class WageText {

    private static final int TICKS_PER_DAY = 24_000;
    private static final int TICKS_PER_MINUTE = 1_200;

    private WageText() {}

    static Component of(ItemKind item, int amount, int intervalTicks) {
        if (amount <= 0 || intervalTicks <= 0) {
            return Component.translatable("gui.storynpcs.wage.free");
        }
        Component price = PriceText.of(item, amount);
        if (intervalTicks == TICKS_PER_DAY) {
            return Component.translatable("gui.storynpcs.wage.daily", price);
        }
        if (intervalTicks % TICKS_PER_DAY == 0) {
            return Component.translatable("gui.storynpcs.wage.per_day",
                    price, intervalTicks / TICKS_PER_DAY);
        }
        return Component.translatable("gui.storynpcs.wage.per_minutes",
                price, String.format(java.util.Locale.ROOT, "%.1f", intervalTicks / (double) TICKS_PER_MINUTE));
    }
}

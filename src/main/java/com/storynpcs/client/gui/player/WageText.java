package com.storynpcs.client.gui.player;

import net.minecraft.network.chat.Component;

/** Readable wage captions: "3 emerald(s) per 1 day(s)" instead of raw ticks. */
final class WageText {

    private static final int TICKS_PER_DAY = 24_000;
    private static final int TICKS_PER_MINUTE = 1_200;

    private WageText() {}

    static Component of(int amount, int intervalTicks) {
        if (amount <= 0 || intervalTicks <= 0) {
            return Component.translatable("gui.storynpcs.wage.free");
        }
        if (intervalTicks % TICKS_PER_DAY == 0) {
            return Component.translatable("gui.storynpcs.wage.per_day",
                    amount, intervalTicks / TICKS_PER_DAY);
        }
        return Component.translatable("gui.storynpcs.wage.per_minutes",
                amount, String.format(java.util.Locale.ROOT, "%.1f", intervalTicks / (double) TICKS_PER_MINUTE));
    }
}

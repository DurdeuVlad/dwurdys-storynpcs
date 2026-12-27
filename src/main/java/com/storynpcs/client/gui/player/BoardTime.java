package com.storynpcs.client.gui.player;

import net.minecraft.network.chat.Component;

/** "2 h 5 min", "45 s": the two largest parts of the time until something is new again. */
final class BoardTime {

    private static final String KEY = "gui.storynpcs.board.time.";

    private BoardTime() {}

    static Component of(int seconds) {
        int days = seconds / 86_400, hours = seconds / 3600 % 24, minutes = seconds / 60 % 60;
        if (days > 0) return Component.translatable(KEY + "days", days, hours);
        if (hours > 0) return Component.translatable(KEY + "hours", hours, minutes);
        return minutes > 0 ? Component.translatable(KEY + "minutes", minutes) : Component.translatable(KEY + "seconds", seconds);
    }
}

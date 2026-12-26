package com.storynpcs.lite.window;

import com.storynpcs.domain.quest.GuideSpot;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** How far away and in which direction something is, in words that the mod draws an arrow for. */
final class Way {
    private static final String GUIDE = "quest.storynpcs.guide.";
    /** Up is where the player looks, then clockwise. */
    private static final String ARROWS = "\u2191\u2197\u2192\u2198\u2193\u2199\u2190\u2196";

    private Way() {}

    private static String dimension(ServerPlayer player) { return player.level().dimension().identifier().toString(); }

    /** "34 m", "12 m, below you", "Right here" or "In the Nether". */
    static Component text(ServerPlayer player, GuideSpot spot) {
        if (!spot.isIn(dimension(player))) {
            return Component.translatable(GUIDE + "other_dimension", dimensionName(spot.dimension()));
        }
        double x = player.getX(), y = player.getY(), z = player.getZ();
        if (spot.isReached(x, y, z)) return Component.translatable(GUIDE + "here");
        return Component.translatable(GUIDE + switch (spot.overhead(x, y, z)) {
            case 1 -> "above";
            case -1 -> "below";
            default -> "distance";
        }, String.valueOf(Math.round(spot.distanceTo(x, y, z))));
    }

    /** The text with an arrow before it, unless the player is there or in another dimension. */
    static Component withArrow(ServerPlayer player, GuideSpot spot) {
        Component text = text(player, spot);
        if (!spot.isIn(dimension(player)) || spot.isReached(player.getX(), player.getY(), player.getZ())) return text;
        int eighth = Math.floorMod(Math.round(spot.turnFrom(player.getX(), player.getZ(), player.getYRot()) / 45), 8);
        return Component.literal(ARROWS.charAt(eighth) + " ").append(text);
    }

    private static Component dimensionName(String id) {
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        String plain = path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1);
        return Component.translatableWithFallback("quest.storynpcs.dimension." + id.replace(':', '.'), plain);
    }
}

package com.storynpcs.runtime.ranking;

import com.storynpcs.domain.ranking.RankingBy;
import com.storynpcs.domain.ranking.RankingPeriod;
import com.storynpcs.domain.ranking.RankingSheet;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Locale;

/** The words of a ranking, the same on the board, in the list and in the chat. */
public final class RankingText {

    private static final String KEY = "ranking.storynpcs.";

    private RankingText() {}

    /** @param custom the title that the author wrote; blank for one that fits */
    public static MutableComponent title(String custom, RankingBy by, String target) {
        if (!custom.isBlank()) return Component.literal(custom);
        String key = KEY + "by." + by.name().toLowerCase(Locale.ROOT);
        return target.isBlank() ? PlayerText.of(key) : PlayerText.of(key + ".of", target);
    }

    /** Null for all time, which needs no word. */
    public static MutableComponent period(RankingPeriod period) {
        return period == RankingPeriod.ALL_TIME ? null
                : PlayerText.of(KEY + "period." + period.name().toLowerCase(Locale.ROOT));
    }

    /** What stands there instead of players. */
    public static MutableComponent instead(RankingSheet.State state) {
        return PlayerText.of(KEY + switch (state) {
            case READY -> "nobody";
            case NOT_SET_UP -> "not_set_up";
            case TURNED_OFF -> "turned_off";
        });
    }

    /** Gold, silver and bronze for the first three. */
    public static int color(int place) {
        return switch (place) {
            case 1 -> 0xFFD75E;
            case 2 -> 0xD8DEE6;
            case 3 -> 0xE0995A;
            default -> 0xC9BFAE;
        };
    }
}

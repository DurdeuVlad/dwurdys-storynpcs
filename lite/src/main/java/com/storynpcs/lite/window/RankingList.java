package com.storynpcs.lite.window;

import com.storynpcs.domain.ranking.RankingSheet;
import com.storynpcs.network.ClientboundRankingPayload;
import com.storynpcs.runtime.ranking.RankingText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/** Everybody with a place in a ranking, and what the reader is behind the next one. */
final class RankingList {
    private static final String KEY = "gui.storynpcs.ranking.";

    private RankingList() {}

    static void show(ServerPlayer player, ClientboundRankingPayload ranking) {
        RankingSheet sheet = ranking.sheet();
        MutableComponent title = RankingText.title(ranking.title(), sheet.by(), sheet.target()).withColor(ranking.titleColor());
        MutableComponent period = RankingText.period(sheet.period());
        if (period != null) title.append(" \u00b7 ").append(period);
        Window window = new Window(player, title).say(own(ranking));
        if (sheet.lines().isEmpty()) {
            window.say(RankingText.instead(sheet.state()).withStyle(ChatFormatting.GRAY)).open();
            return;
        }
        MutableComponent places = Component.empty();
        String reader = player.getScoreboardName();
        for (RankingSheet.Line line : sheet.lines()) {
            if (!places.getSiblings().isEmpty()) places.append("\n");
            boolean isReader = line.name().equals(reader);
            places.append(Component.literal(line.place() + ". " + line.name()).withStyle(style ->
                            style.withColor(RankingText.color(line.place())).withBold(isReader)))
                    .append(Component.literal("   " + line.value()));
        }
        window.say(places);
        if (ranking.all() > sheet.lines().size()) {
            window.say(Component.translatable(KEY + "more", sheet.lines().size(), ranking.all()).withStyle(ChatFormatting.GRAY));
        }
        window.open();
    }

    private static Component own(ClientboundRankingPayload ranking) {
        MutableComponent own = ranking.ownPlace() == 0 ? Component.translatable(KEY + "no_place")
                : ranking.ahead().isBlank() ? Component.translatable(KEY + "first", ranking.ownValue())
                : Component.translatable(KEY + "own", ranking.ownPlace(), ranking.ownValue(), ranking.missing(), ranking.ahead());
        return own.withStyle(ChatFormatting.AQUA);
    }
}

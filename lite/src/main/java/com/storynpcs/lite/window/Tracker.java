package com.storynpcs.lite.window;

import com.storynpcs.lite.Paper;
import com.storynpcs.lite.Texts;
import com.storynpcs.runtime.party.PartyHudState.Member;
import com.storynpcs.runtime.party.PartyHudState.Reach;
import com.storynpcs.runtime.quest.QuestHudState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * The active quests with the way to their next step, and the party, at the side of the screen.
 * Only the client is told, so the scoreboards of the server and of other plugins stay as they are.
 */
final class Tracker {
    private static final String NAME = "storynpcs_quests";
    private static final String HIDDEN = "tracker_hidden";
    private static final int MOST_LINES = 15; // more than that Minecraft does not draw
    private static final int MOST_MEMBERS = 5;
    /** How often the arrows turn with the player. */
    private static final int LOOK_TICKS = 5;

    private static final class Side {
        private List<QuestHudState.Entry> quests = List.of();
        private QuestHudState.Guide guide = QuestHudState.Guide.NONE;
        private List<Member> party = List.of();
        /** What the client shows now. */
        private List<Component> shown = List.of();
        /** While a scene plays, only its picture is there. */
        private boolean isAway;
    }

    private final Map<ServerPlayer, Side> sides = new WeakHashMap<>();

    private Side of(ServerPlayer player) { return sides.computeIfAbsent(player, one -> new Side()); }

    void quests(ServerPlayer player, List<QuestHudState.Entry> quests) {
        of(player).quests = quests;
        draw(player);
    }

    void guide(ServerPlayer player, QuestHudState.Guide guide) {
        of(player).guide = guide;
        draw(player);
    }

    void party(ServerPlayer player, List<Member> others) {
        of(player).party = others;
        draw(player);
    }

    void tick(ServerPlayer player, int tick) {
        Side side = sides.get(player);
        if (side != null && tick % LOOK_TICKS == 0 && !side.guide.arrows().isEmpty()) draw(player);
    }

    void setAway(ServerPlayer player, boolean isAway) {
        of(player).isAway = isAway;
        draw(player);
    }

    /** @return whether the player sees it from now on */
    boolean toggle(ServerPlayer player) {
        boolean hide = !isHidden(player);
        Paper.data(player).putBoolean(HIDDEN, hide);
        draw(player);
        return !hide;
    }

    private static boolean isHidden(ServerPlayer player) { return Paper.data(player).getBooleanOr(HIDDEN, false); }

    private void draw(ServerPlayer player) {
        Side side = of(player);
        List<Component> next = new ArrayList<>();
        if (!isHidden(player) && !side.isAway) {
            for (Component line : text(player, side)) next.add(Texts.vanilla(player, line));
        }
        List<Component> before = side.shown;
        if (next.equals(before)) return;
        side.shown = next;
        if (before.isEmpty() || next.isEmpty()) {
            Objective objective = new Objective(new Scoreboard(), NAME, ObjectiveCriteria.DUMMY,
                    Texts.vanilla(player, Component.translatable("gui.storynpcs." + (side.quests.isEmpty() ? "party" : "quest_log")
                            + ".title").withStyle(ChatFormatting.GOLD)),
                    ObjectiveCriteria.RenderType.INTEGER, false, BlankFormat.INSTANCE);
            player.connection.send(new ClientboundSetObjectivePacket(objective, next.isEmpty()
                    ? ClientboundSetObjectivePacket.METHOD_REMOVE : ClientboundSetObjectivePacket.METHOD_ADD));
            if (next.isEmpty()) return;
            player.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective));
        }
        for (int i = 0; i < next.size(); i++) {
            if (i < before.size() && next.get(i).equals(before.get(i))) continue;
            player.connection.send(new ClientboundSetScorePacket("line" + i, NAME, MOST_LINES - i,
                    Optional.of(next.get(i)), Optional.empty()));
        }
        for (int i = next.size(); i < before.size(); i++) {
            player.connection.send(new ClientboundResetScorePacket("line" + i, NAME));
        }
    }

    private static List<Component> text(ServerPlayer player, Side side) {
        List<Component> party = side.party.stream().limit(MOST_MEMBERS).map(Tracker::member).toList();
        List<Component> text = new ArrayList<>();
        for (int q = 0; q < side.quests.size(); q++) {
            QuestHudState.Entry quest = side.quests.get(q);
            text.add(quest.title().copy().withStyle(ChatFormatting.YELLOW));
            for (int l = 0; l < quest.lines().size(); l++) {
                QuestHudState.Line line = quest.lines().get(l);
                text.add(Component.literal(line.done() ? " \u2714 " : " \u2022 ").append(step(line))
                        .withStyle(line.done() ? ChatFormatting.GREEN : ChatFormatting.WHITE));
                side.guide.at(q, l).ifPresent(spot -> text.add(Component.literal("   ").append(Way.withArrow(player, spot))
                        .withStyle(ChatFormatting.AQUA)));
            }
        }
        if (side.guide.suggestion() && !side.quests.isEmpty()) {
            text.add(Component.translatable("quest.storynpcs.guide.journal_key", "/journal").withStyle(ChatFormatting.GRAY));
        }
        List<Component> all = new ArrayList<>(text.subList(0, Math.min(text.size(), MOST_LINES - party.size())));
        all.addAll(party);
        return all;
    }

    private static Component step(QuestHudState.Line line) {
        return line.required() <= 1 ? line.text()
                : Component.translatable("quest.storynpcs.line", line.text(), line.current(), line.required());
    }

    /** Heart and health, name, and how far they are with the quest that both have. */
    private static Component member(Member member) {
        MutableComponent state = switch (member.reach()) {
            case NEAR -> Component.literal("\u2764 " + member.health()).withStyle(ChatFormatting.RED);
            case FAR -> Component.translatable("hud.storynpcs.party.far").withStyle(ChatFormatting.DARK_GRAY);
            case DEAD -> Component.translatable("hud.storynpcs.party.dead").withStyle(ChatFormatting.DARK_GRAY);
        };
        state.append(" ").append(Component.literal(member.name()).withStyle(member.reach() != Reach.NEAR ? ChatFormatting.GRAY
                : member.leader() ? ChatFormatting.GOLD : ChatFormatting.WHITE));
        member.step().filter(step -> step.required() > 1).ifPresent(step -> state.append(
                Component.literal(" " + step.current() + "/" + step.required()).withStyle(ChatFormatting.GRAY)));
        return state;
    }
}

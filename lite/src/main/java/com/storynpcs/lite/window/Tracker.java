package com.storynpcs.lite.window;

import com.storynpcs.lite.Texts;
import com.storynpcs.runtime.quest.QuestHudState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The active quests at the side of the screen. Only the client is told, so the scoreboards of the
 * server and of other plugins stay as they are.
 */
final class Tracker {
    private static final String NAME = "storynpcs_quests";
    private static final int MOST_LINES = 15; // more than that Minecraft does not draw

    /** How many lines each player has now. */
    private final Map<ServerPlayer, Integer> lines = new WeakHashMap<>();
    private final Map<UUID, Boolean> hidden = new java.util.HashMap<>();
    private final Map<ServerPlayer, List<QuestHudState.Entry>> known = new WeakHashMap<>();

    void show(ServerPlayer player, List<QuestHudState.Entry> quests) {
        known.put(player, quests);
        draw(player);
    }

    /** @return whether the player sees it from now on */
    boolean toggle(ServerPlayer player) {
        boolean hide = !hidden.getOrDefault(player.getUUID(), false);
        hidden.put(player.getUUID(), hide);
        draw(player);
        return !hide;
    }

    private void draw(ServerPlayer player) {
        List<Component> text = hidden.getOrDefault(player.getUUID(), false) ? List.of() : text(known.getOrDefault(player, List.of()));
        int before = lines.getOrDefault(player, 0);
        Objective objective = new Objective(new Scoreboard(), NAME, ObjectiveCriteria.DUMMY,
                Texts.vanilla(player, Component.translatable("gui.storynpcs.quest_log.title").withStyle(ChatFormatting.GOLD)),
                ObjectiveCriteria.RenderType.INTEGER, false, BlankFormat.INSTANCE);
        if (text.isEmpty()) {
            if (before > 0) player.connection.send(new ClientboundSetObjectivePacket(objective,
                    ClientboundSetObjectivePacket.METHOD_REMOVE));
            lines.remove(player);
            return;
        }
        if (before == 0) {
            player.connection.send(new ClientboundSetObjectivePacket(objective, ClientboundSetObjectivePacket.METHOD_ADD));
            player.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective));
        }
        for (int i = 0; i < text.size(); i++) {
            player.connection.send(new ClientboundSetScorePacket("line" + i, NAME, MOST_LINES - i,
                    Optional.of(Texts.vanilla(player, text.get(i))), Optional.empty()));
        }
        for (int i = text.size(); i < before; i++) {
            player.connection.send(new ClientboundResetScorePacket("line" + i, NAME));
        }
        lines.put(player, text.size());
    }

    private static List<Component> text(List<QuestHudState.Entry> quests) {
        List<Component> text = new ArrayList<>();
        for (QuestHudState.Entry quest : quests) {
            text.add(quest.title().copy().withStyle(ChatFormatting.YELLOW));
            for (QuestHudState.Line line : quest.lines()) {
                Component step = line.required() <= 1 ? line.text()
                        : Component.translatable("quest.storynpcs.line", line.text(), line.current(), line.required());
                text.add(Component.literal(line.done() ? " \u2714 " : " \u2022 ").append(step)
                        .withStyle(line.done() ? ChatFormatting.GREEN : ChatFormatting.WHITE));
            }
        }
        return text.size() > MOST_LINES ? text.subList(0, MOST_LINES) : text;
    }
}

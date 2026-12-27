package com.storynpcs.runtime.worldevent;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.runtime.quest.QuestText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** Hands out what somebody earned in an event. */
final class EventRewards {

    private EventRewards() {}

    static void give(StoryNpcs mod, ServerPlayer player, List<QuestReward> rewards, NamespacedId event, Component why) {
        if (rewards.isEmpty()) return;
        List<Component> names = QuestText.received(rewards, mod.getRegistry(), mod.getIntegrations());
        if (!names.isEmpty()) {
            MutableComponent line = Component.empty().append(why).append(": ");
            for (int i = 0; i < names.size(); i++) line.append(i == 0 ? "" : ", ").append(names.get(i));
            player.sendSystemMessage(line.withStyle(ChatFormatting.YELLOW));
        }
        mod.getApplicationService().giveRewards(player.getUUID(), event, rewards);
    }
}

package com.storynpcs.runtime.quest;

import com.storynpcs.domain.role.social.PostmanRole;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.service.StoryNpcsApplicationService.MailDeliverySummary;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/**
 * What a player reads about rewards and purchases that did not fit into the inventory. They wait
 * as mail: a postman and a mailbox hand them over, and so does {@code /storynpcs mail collect}.
 */
public final class KeptItems {

    private static final String COLLECT = "/storynpcs mail collect";

    private KeptItems() {}

    /** Told the moment the inventory was full. */
    public static Component kept(String itemId, int count) {
        return PlayerText.of("message.storynpcs.kept", count, QuestText.item(itemId))
                .withStyle(ChatFormatting.YELLOW).append(" ").append(collectButton());
    }

    /** Told at login and in {@code /storynpcs mail}. */
    public static Component waiting(int parcels) {
        return PlayerText.of("message.storynpcs.kept.waiting", parcels)
                .withStyle(ChatFormatting.YELLOW).append(" ").append(collectButton());
    }

    public static Component handedOver(String itemId, int count) {
        return PlayerText.of("quest.storynpcs.reward.item", count, QuestText.item(itemId))
                .withStyle(ChatFormatting.GREEN);
    }

    public static Component stillKept(String itemId, int count) {
        return PlayerText.of("message.storynpcs.kept.no_room", count, QuestText.item(itemId))
                .withStyle(ChatFormatting.YELLOW);
    }

    public static Component unknown(String itemId) {
        return PlayerText.of("message.storynpcs.kept.unknown", itemId).withStyle(ChatFormatting.GRAY);
    }

    public static Component interrupted() {
        return PlayerText.of("message.storynpcs.kept.interrupted").withStyle(ChatFormatting.YELLOW);
    }

    public static Component dropped() {
        return PlayerText.of("message.storynpcs.kept.dropped").withStyle(ChatFormatting.YELLOW);
    }

    /** Hands over what fits by now. @return whether anything was waiting */
    public static boolean handOver(ServerPlayer player, StoryNpcsApplicationService service) {
        var summary = service.deliverQuestMail(player.getUUID(), PostmanRole.MAX_MAILBOX_CAPACITY);
        summary.ifPresent(delivery -> show(player, delivery));
        return summary.isPresent();
    }

    /** The lines of one delivery, by a postman or by the command. */
    public static void show(ServerPlayer player, MailDeliverySummary summary) {
        for (Component line : summary.itemLines()) {
            player.sendSystemMessage(Component.literal("  ").append(line));
        }
        if (summary.experienceGranted() > 0) {
            player.sendSystemMessage(Component.translatable(
                    "message.storynpcs.reward.experience", summary.experienceGranted()));
        }
    }

    private static MutableComponent collectButton() {
        return PlayerText.of("message.storynpcs.kept.collect").withStyle(style -> style
                .withColor(ChatFormatting.GREEN)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, COLLECT))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(COLLECT))));
    }
}

package com.storynpcs.lite.window;

import com.storynpcs.client.check.CheckText;
import com.storynpcs.network.ClientboundDialogueOpenPayload;
import com.storynpcs.network.ServerboundDialogueChoosePayload;
import com.storynpcs.network.ServerboundToolSessionClosePayload;
import com.storynpcs.service.CheckRoll;
import com.storynpcs.service.CheckTag;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** One step of a conversation: what the NPC says and what the player can answer. */
final class Talk {
    private Talk() {}

    /** @param roll the dice that led to this line, or null */
    static void show(ServerPlayer player, Answers answers, ClientboundDialogueOpenPayload talk, CheckRoll roll) {
        if (!talk.sound().isBlank()) {
            player.getBukkitEntity().playSound(player.getBukkitEntity(), talk.sound(), org.bukkit.SoundCategory.VOICE, 1, 1);
        }
        open(player, answers, talk, roll, System.currentTimeMillis());
    }

    private static void open(ServerPlayer player, Answers answers, ClientboundDialogueOpenPayload talk, CheckRoll roll, long since) {
        Window window = new Window(player, talk.npcName().isBlank()
                ? Component.translatable("gui.storynpcs.dialogue.dialogue") : Component.literal(talk.npcName()));
        if (roll != null) window.say(CheckText.result(roll));
        window.say(Component.literal(talk.text()));
        for (int i = 0; i < talk.options().size() && i < talk.optionTokens().size(); i++) {
            CheckTag check = i < talk.optionChecks().size() ? talk.optionChecks().get(i).orElse(null) : null;
            int wait = check == null ? 0 : left(check, since);
            boolean isLocked = check != null && CheckText.isLocked(check, wait);
            MutableComponent label = Component.literal(talk.options().get(i));
            if (check != null) label = Component.empty().append(CheckText.tag(check, wait)).append(" ").append(label);
            if (isLocked) label.withStyle(ChatFormatting.DARK_GRAY);
            String hint = i < talk.optionHints().size() ? talk.optionHints().get(i) : "";
            Component details = check == null ? null : CheckText.details(check, wait);
            if (!hint.isBlank()) {
                Component does = Component.literal("[" + hint + "]").withStyle(ChatFormatting.YELLOW);
                Component both = Component.empty().append(label).append(" ").append(does);
                if (window.hasRoomFor(both)) label = Component.empty().append(both);
                else details = details == null ? does : Component.empty().append(details).append("\n").append(does);
            }
            String token = talk.optionTokens().get(i);
            window.button(label, details, answer -> {
                // Minecraft has no button that cannot be pressed. The window comes again, with the time that is left.
                if (isLocked && CheckText.isLocked(check, left(check, since))) open(player, answers, talk, roll, since);
                else answers.send(player, new ServerboundDialogueChoosePayload(talk.sessionId(), UUID.randomUUID(), token));
            });
        }
        window.exit(Component.translatable("gui.storynpcs.dialogue.close"), () -> {
            answers.send(player, new ServerboundToolSessionClosePayload(
                    ServerboundToolSessionClosePayload.DIALOGUE, talk.sessionId()));
            Window.close(player);
        }).open();
    }

    /** For how many seconds the player still has to wait before the next try. */
    private static int left(CheckTag check, long since) {
        return (int) Math.max(0, check.waitSeconds() - (System.currentTimeMillis() - since) / 1000);
    }
}

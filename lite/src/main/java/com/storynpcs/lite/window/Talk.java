package com.storynpcs.lite.window;

import com.storynpcs.network.ClientboundDialogueOpenPayload;
import com.storynpcs.network.ServerboundDialogueChoosePayload;
import com.storynpcs.network.ServerboundToolSessionClosePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** One step of a conversation: what the NPC says and what the player can answer. */
final class Talk {
    private Talk() {}

    static void show(ServerPlayer player, Answers answers, ClientboundDialogueOpenPayload talk) {
        if (!talk.sound().isBlank()) {
            player.getBukkitEntity().playSound(player.getBukkitEntity(), talk.sound(), org.bukkit.SoundCategory.VOICE, 1, 1);
        }
        Window window = new Window(player, talk.npcName().isBlank()
                ? Component.translatable("gui.storynpcs.dialogue.dialogue") : Component.literal(talk.npcName()));
        window.say(Component.literal(talk.text()));
        for (int i = 0; i < talk.options().size() && i < talk.optionTokens().size(); i++) {
            MutableComponent label = Component.literal(talk.options().get(i));
            String hint = i < talk.optionHints().size() ? talk.optionHints().get(i) : "";
            if (!hint.isBlank()) label.append(Component.literal(" [" + hint + "]").withStyle(ChatFormatting.YELLOW));
            String token = talk.optionTokens().get(i);
            window.button(label, () -> answers.send(player,
                    new ServerboundDialogueChoosePayload(talk.sessionId(), UUID.randomUUID(), token)));
        }
        window.exit(Component.translatable("gui.storynpcs.dialogue.close"), () -> {
            answers.send(player, new ServerboundToolSessionClosePayload(
                    ServerboundToolSessionClosePayload.DIALOGUE, talk.sessionId()));
            Window.close(player);
        }).open();
    }
}

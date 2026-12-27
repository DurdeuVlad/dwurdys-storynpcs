package com.storynpcs.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.storynpcs.StoryNpcs;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/** Player keys: quest log (K), party (I), companions and tracker toggle (unbound). */
public final class StoryNpcsKeys {

    private static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "keys"));

    private static final KeyMapping QUEST_LOG = key("quest_log", GLFW.GLFW_KEY_K);
    private static final KeyMapping PARTY = key("party", GLFW.GLFW_KEY_I); // O opens the character screen of Lifepath
    private static final KeyMapping COMPANIONS = key("companions", GLFW.GLFW_KEY_UNKNOWN);
    private static final KeyMapping TOGGLE_TRACKER = key("toggle_tracker", GLFW.GLFW_KEY_UNKNOWN);

    private StoryNpcsKeys() {}

    /** The key that opens the journal, or null when the player gave it none. */
    public static net.minecraft.network.chat.Component journalKey() {
        return QUEST_LOG.isUnbound() ? null : QUEST_LOG.getTranslatedKeyMessage();
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.storynpcs." + name, KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM, code, CATEGORY);
    }

    public static void register(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(QUEST_LOG);
        event.register(PARTY);
        event.register(COMPANIONS);
        event.register(TOGGLE_TRACKER);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        while (QUEST_LOG.consumeClick()) {
            mc.player.connection.sendCommand("storynpcs panel quests");
        }
        while (PARTY.consumeClick()) {
            mc.player.connection.sendCommand("storynpcs panel party");
        }
        while (COMPANIONS.consumeClick()) {
            mc.player.connection.sendCommand("storynpcs panel companions");
        }
        while (TOGGLE_TRACKER.consumeClick()) {
            StoryNpcsClientConfig.SHOW_TRACKER.set(!StoryNpcsClientConfig.SHOW_TRACKER.get());
            StoryNpcsClientConfig.SPEC.save();
        }
    }
}

package com.storynpcs.runtime.interaction;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.config.Setting;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

/** What NPCs offer to players and a server can turn off as a whole. */
public enum PlayerService {
    SHOPS("shops", ServerSettings.SHOPS_ENABLED),
    BANKS("banks", ServerSettings.BANKS_ENABLED),
    TRAVEL("travel", ServerSettings.TRAVEL_ENABLED),
    TRAVEL_WITHOUT_NPC("travel_without_npc", ServerSettings.TRAVEL_WITHOUT_NPC),
    /** Only hiring; those who serve somebody already stay with them. */
    HIRING("hiring", ServerSettings.COMPANIONS_HIRING),
    TRAINERS("trainers", ServerSettings.TRAINERS_ENABLED),
    BLACKSMITHS("blacksmiths", ServerSettings.BLACKSMITHS_ENABLED),
    AUCTIONS("auctions", ServerSettings.AUCTIONS_ENABLED);

    private final String messageKey;
    private final Setting<Boolean> setting;

    PlayerService(String name, Setting<Boolean> setting) {
        this.messageKey = "message.storynpcs.service_off." + name;
        this.setting = setting;
    }

    /** Tells the player so when the server has turned this off. */
    public boolean refused(ServerPlayer player) {
        if (setting.get()) return false;
        player.sendSystemMessage(PlayerText.of(messageKey).withStyle(ChatFormatting.RED), true);
        return true;
    }

    public boolean enabled() { return setting.get(); }
}

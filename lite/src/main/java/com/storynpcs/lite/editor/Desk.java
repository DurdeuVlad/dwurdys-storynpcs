package com.storynpcs.lite.editor;

import com.storynpcs.lite.Texts;
import com.storynpcs.lite.window.Answers;
import com.storynpcs.lite.window.Window;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** The editors that one author has open, and the way back from each to the one it was opened from. */
final class Desk {
    final ServerPlayer player;
    private final Answers answers;

    NpcEditor npc;
    DialogueEditor dialogue;
    QuestEditor quests;
    FactionEditor factions;
    WorldEntryEditor entry;
    WorldHub hub;
    NbtBook book;
    HistoryWindow history;
    /** Whether forms show every setting or only the usual ones. */
    boolean showsAll;
    private Runnable back;

    Desk(ServerPlayer player, Answers answers) {
        this.player = player;
        this.answers = answers;
    }

    /** The mod answers at once, so its answer has reached its editor when this returns. */
    void send(CustomPacketPayload payload) { answers.send(player, payload); }

    void command(String command) { player.getBukkitEntity().performCommand(command); }

    /** Does something that may open another editor, which then comes back here when it closes. */
    void from(Runnable here, Runnable request) {
        Runnable before = back;
        back = here;
        try {
            request.run();
        } finally {
            back = before;
        }
    }

    /** Where an editor that opens now goes when it closes. */
    Runnable wayBack() {
        return back != null ? back : () -> Window.close(player);
    }

    /** A text as this author reads it, for the places that need plain words. */
    String words(Component text) { return Texts.vanilla(player, text).getString().strip(); }
}

package com.storynpcs.lite.editor;

import com.storynpcs.lite.window.Answers;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.network.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The in-game editors of the mod, in Minecraft's own dialogs and chests. */
public final class Editors {
    private final Answers answers;
    private final Map<UUID, Desk> desks = new HashMap<>();

    public Editors(Answers answers) { this.answers = answers; }

    public void forget(UUID player) { desks.remove(player); }

    /** @return whether that was for an editor */
    public boolean show(ServerPlayer player, CustomPacketPayload payload) {
        Desk desk = desks.get(player.getUUID());
        if (desk == null || desk.player != player) desks.put(player.getUUID(), desk = new Desk(player, answers));
        switch (payload) {
            case ClientboundNpcEditorOpenPayload npc -> NpcEditor.open(desk, npc);
            case ClientboundNpcSaveResultPayload result -> {
                if (desk.npc != null) desk.npc.onResult(result);
            }
            case ClientboundDialogueEditorOpenPayload dialogue -> DialogueEditor.open(desk, dialogue);
            case ClientboundDialogueSaveResultPayload result -> {
                if (desk.dialogue != null) desk.dialogue.onResult(result);
            }
            case ClientboundQuestEditorOpenPayload quests -> QuestEditor.open(desk, quests);
            case ClientboundQuestSaveResultPayload result -> {
                if (desk.quests != null) desk.quests.onResult(result);
            }
            case ClientboundFactionEditorOpenPayload factions -> FactionEditor.open(desk, factions);
            case ClientboundFactionSaveResultPayload result -> {
                if (desk.factions != null) desk.factions.onResult(result);
            }
            case ClientboundBlockEditorOpenPayload board -> BoardEditor.open(desk, board);
            case ClientboundHubOpenPayload hub -> {
                desk.entry = null;
                desk.history = null;
                desk.hub = new WorldHub(desk, hub.sections().stream()
                        // Places that look different for each player need the mod.
                        .filter(section -> section != WorldSection.SITES).toList());
                desk.hub.sections();
            }
            case ClientboundWorldListPayload list -> {
                if (desk.hub != null) desk.hub.showList(list);
            }
            case ClientboundWorldEntryPayload entry -> WorldEntryEditor.open(desk, entry);
            case ClientboundWorldResultPayload result -> {
                if (desk.history != null) desk.history.onResult(result);
                else if (desk.entry != null) desk.entry.onResult(result);
                else if (desk.hub != null) desk.hub.onResult(result);
            }
            case ClientboundHistoryPayload history -> HistoryWindow.open(desk, history);
            case ClientboundComparisonPayload comparison -> {
                if (desk.history != null) desk.history.show(comparison);
            }
            case ClientboundNbtBookOpenPayload book -> {
                if (desk.book == null) desk.book = new NbtBook(desk);
                desk.book.show(book);
            }
            default -> { return false; }
        }
        return true;
    }
}

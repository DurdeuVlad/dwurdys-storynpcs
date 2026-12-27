package com.storynpcs.runtime.quest;

import com.storynpcs.domain.common.NamespacedId;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Set;

/**
 * What a running quest has to remember beside its counts: how much time is left, and which blocks
 * were used. It changes every second, so it is kept with the player and not in the quest progress,
 * which is written to the disk with each change.
 */
final class QuestNotes {

    private static final String NOTES = "StoryNpcsQuestNotes";
    private static final String TIME_LEFT = "timeLeft";
    private static final String USED = "used";

    private QuestNotes() {}

    private static CompoundTag all(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) {
            data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        }
        CompoundTag kept = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (!kept.contains(NOTES, Tag.TAG_COMPOUND)) kept.put(NOTES, new CompoundTag());
        return kept.getCompound(NOTES);
    }

    private static CompoundTag of(ServerPlayer player, NamespacedId quest) {
        CompoundTag all = all(player);
        if (!all.contains(quest.toString(), Tag.TAG_COMPOUND)) all.put(quest.toString(), new CompoundTag());
        return all.getCompound(quest.toString());
    }

    static void forget(ServerPlayer player, NamespacedId quest) { all(player).remove(quest.toString()); }

    /** Forgets every quest that is not running any more. */
    static void keepOnly(ServerPlayer player, Set<String> running) {
        CompoundTag all = all(player);
        if (!all.isEmpty()) Set.copyOf(all.getAllKeys()).stream().filter(id -> !running.contains(id)).forEach(all::remove);
    }

    /** Ticks until the quest fails; the full time when the player has just started it. */
    static int timeLeft(ServerPlayer player, NamespacedId quest, int fullTicks) {
        CompoundTag note = of(player, quest);
        return note.contains(TIME_LEFT, Tag.TAG_INT) ? Math.min(note.getInt(TIME_LEFT), fullTicks) : fullTicks;
    }

    static void setTimeLeft(ServerPlayer player, NamespacedId quest, int ticks) {
        of(player, quest).putInt(TIME_LEFT, ticks);
    }

    /** @return false when the player has used this block for the same step before */
    static boolean use(ServerPlayer player, NamespacedId quest, String objectiveId, Level level, BlockPos block) {
        CompoundTag note = of(player, quest);
        StringTag key = StringTag.valueOf(objectiveId + " " + level.dimension().location() + " " + block.toShortString());
        ListTag used = note.getList(USED, Tag.TAG_STRING);
        if (used.contains(key)) return false;
        used.add(key);
        note.put(USED, used);
        return true;
    }
}

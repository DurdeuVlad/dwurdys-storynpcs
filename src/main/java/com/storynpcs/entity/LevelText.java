package com.storynpcs.entity;

import com.storynpcs.domain.level.NpcRank;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Locale;

/** A level as players read it, such as "Lv. 12 Elite". Resource packs can change the words. */
public final class LevelText {

    private LevelText() {}

    public static MutableComponent of(int level, NpcRank rank) {
        return Component.translatable("npc.storynpcs.level." + rank.name().toLowerCase(Locale.ROOT), level);
    }
}

package com.storynpcs.entity;

import net.minecraft.world.level.storage.ValueOutput;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.ValueInput;

import java.util.Optional;
import java.util.UUID;

/** Reads what entities save as plain NBT, in the same layout as on Minecraft 1.21.1. */
public final class SavedTags {

    private static final MapCodec<CompoundTag> WHOLE = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    private SavedTags() {}

    public static CompoundTag read(ValueInput input) {
        return input.read(WHOLE).orElseGet(CompoundTag::new);
    }

    /** Adds everything in {@code tag} to what is being saved. */
    public static void write(ValueOutput output, CompoundTag tag) {
        output.store(WHOLE, tag);
    }

    public static void putUuid(CompoundTag tag, String key, UUID value) {
        tag.store(key, UUIDUtil.CODEC, value);
    }

    public static Optional<UUID> uuid(CompoundTag tag, String key) {
        return tag.read(key, UUIDUtil.CODEC);
    }
}

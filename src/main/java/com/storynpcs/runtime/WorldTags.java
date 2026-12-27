package com.storynpcs.runtime;

import com.storynpcs.StoryNpcs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

/** Data that is saved with the world as plain NBT, in the same layout as on Minecraft 1.21.1. */
public final class WorldTags {

    private WorldTags() {}

    /** @param name of the file; Minecraft 1.21.1 kept it as {@code data/storynpcs_<name>.dat} in the folder of the dimension */
    public static <T extends SavedData> SavedDataType<T> type(String name, Function<CompoundTag, T> load,
                                                       Function<T, CompoundTag> save) {
        return new SavedDataType<>(Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, name),
                level -> load.apply(fromOlderVersion(level, name)),
                // The file is written on another thread, while the game goes on changing the data.
                level -> CompoundTag.CODEC.xmap(load, data -> save.apply(data).copy()));
    }

    /**
     * What this world saved before it was moved to this Minecraft version, or nothing.
     * Minecraft only moves its own files to their new places. The old file stays as it is.
     */
    private static CompoundTag fromOlderVersion(@Nullable ServerLevel level, String name) {
        if (level == null) return new CompoundTag();
        Identifier dimension = level.dimension().identifier();
        Path world = level.getServer().getWorldPath(LevelResource.ROOT);
        Path file = (level.dimension() == Level.OVERWORLD ? world
                : world.resolve("dimensions").resolve(dimension.getNamespace()).resolve(dimension.getPath())).resolve("data")
                .resolve(StoryNpcs.MOD_ID + "_" + name + ".dat");
        if (!Files.isRegularFile(file)) return new CompoundTag();
        try {
            return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data");
        } catch (IOException | RuntimeException unreadable) {
            StoryNpcs.LOGGER.error("{} cannot be read, what it holds is missing in this world: {}", file,
                    unreadable.toString());
            return new CompoundTag();
        }
    }
}

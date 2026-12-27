package com.storynpcs.dungeon;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.dungeon.Dungeon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The two empty dimensions of the dungeons, one always at night and one always by day. The copies stand
 * in a grid, so far apart that nobody sees another one. Each has land of its own, and the places in a
 * dungeon count from its corner.
 */
public final class DungeonLand {

    /** Apart from the rest, because the registries of this version only load inside the game; forms are used without it. */
    public static final class Keys {
        public static final ResourceKey<Level> NIGHT = key("dungeons");
        public static final ResourceKey<Level> DAY = key("dungeons_day");

        private Keys() {}

        private static ResourceKey<Level> key(String name) {
            return ResourceKey.create(Registries.DIMENSION, new ResourceLocation(StoryNpcs.MOD_ID, name));
        }
    }

    /** From one corner to the next. */
    public static final int SPACING = 1024;
    /** What can be built on: beyond it the land is left empty. */
    public static final int SIZE = 512;
    /** A new building begins here. Lower down the game draws darkness around everything. */
    public static final int FLOOR = 64;
    private static final int IN_A_ROW = 64;
    /** Somebody a few steps off the land still belongs to it. */
    private static final int BORDER = (SPACING - SIZE) / 2;

    private DungeonLand() {}

    public static boolean isDungeon(String dimension) {
        return dimension.equals(StoryNpcs.MOD_ID + ":dungeons") || dimension.equals(StoryNpcs.MOD_ID + ":dungeons_day");
    }

    public static boolean isDungeon(Level level) {
        return level.dimension().equals(Keys.NIGHT) || level.dimension().equals(Keys.DAY);
    }

    /**
     * Takes our dimensions, also the building place of the sites, out of the data for level.dat. The game adds them from the data of the mod whenever a world
     * is opened. But a world whose file names them can't be opened any more without the mod, or with an older one.
     */
    public static void leaveOutOf(CompoundTag levelData) {
        CompoundTag dimensions = levelData.getCompound("WorldGenSettings").getCompound("dimensions");
        for (String dimension : List.copyOf(dimensions.getAllKeys())) {
            if (dimension.startsWith(StoryNpcs.MOD_ID + ":")) dimensions.remove(dimension);
        }
    }

    /** Null when somebody took the dimension away with a data pack. */
    static @Nullable ServerLevel level(MinecraftServer server, Dungeon.Sky sky) {
        return server.getLevel(sky == Dungeon.Sky.DAY ? Keys.DAY : Keys.NIGHT);
    }

    static BlockPos corner(int number) {
        return new BlockPos(number % IN_A_ROW * SPACING, 0, number / IN_A_ROW * SPACING);
    }

    /** The corner of the land that a place in a dungeon dimension belongs to. */
    public static BlockPos cornerNear(double x, double z) {
        return new BlockPos((int) Math.floor((x + BORDER) / SPACING) * SPACING, 0,
                (int) Math.floor((z + BORDER) / SPACING) * SPACING);
    }
}

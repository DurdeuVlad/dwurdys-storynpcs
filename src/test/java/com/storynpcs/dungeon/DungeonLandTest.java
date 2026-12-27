package com.storynpcs.dungeon;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DungeonLandTest {

    @Test
    void theWorldCanBeOpenedWithoutTheMod() {
        CompoundTag dimensions = new CompoundTag();
        for (String name : Set.of("minecraft:overworld", "storynpcs:dungeons", "storynpcs:dungeons_day", "storynpcs:sites", "other:dungeons")) {
            dimensions.put(name, new CompoundTag());
        }
        CompoundTag settings = new CompoundTag();
        settings.put("dimensions", dimensions);
        CompoundTag levelData = new CompoundTag();
        levelData.put("WorldGenSettings", settings);

        DungeonLand.leaveOutOf(levelData);

        assertEquals(Set.of("minecraft:overworld", "other:dungeons"), dimensions.getAllKeys());
    }

    @Test
    void aFileWithoutDimensionsStaysAsItIs() {
        CompoundTag levelData = new CompoundTag();
        DungeonLand.leaveOutOf(levelData);
        assertTrue(levelData.isEmpty());
    }
}

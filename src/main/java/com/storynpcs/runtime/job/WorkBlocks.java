package com.storynpcs.runtime.job;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.integration.OutsideMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Blocks of other mods that farmers and cooks work with, besides those they know anyway. Data packs can add more. */
final class WorkBlocks {

    /** Plants that are no crops for the game but grow with bone meal, such as young tomatoes and rice. */
    static final TagKey<Block> FARMER_GROWS = tag("farmer_grows");
    /** Crops of which only the top is cut, while the plant stays. Nothing of the harvest is sown again. */
    static final TagKey<Block> FARMER_PICKS = tag("farmer_picks");
    /** Where workers put things and take things from, besides chests and barrels. */
    static final TagKey<Block> STORAGE = tag("worker_storage");

    private WorkBlocks() {}

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, name));
    }

    /** Whether the tag has the block, and the server has not switched the mod of that block off. */
    static boolean is(ServerLevel level, BlockState state, TagKey<Block> tag) {
        if (!state.is(tag)) return false;
        String owner = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace();
        if (!owner.equals(OutsideMod.FARMERS_DELIGHT.modId())) return true;
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        return mod != null && mod.getIntegrations().works(OutsideMod.FARMERS_DELIGHT);
    }
}

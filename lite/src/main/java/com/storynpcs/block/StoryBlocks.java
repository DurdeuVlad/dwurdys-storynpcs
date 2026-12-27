package com.storynpcs.block;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;

import java.util.List;
import java.util.function.Supplier;

/**
 * Replaces the mod's class of this name. A client without the mod cannot show a block it has never
 * heard of, so there are none; the code that looks for them finds nothing.
 */
public final class StoryBlocks {
    private StoryBlocks() {}

    /** No block in a world is ever this one. */
    public static final Supplier<Block> BUILDER_BLOCK = () -> Blocks.STRUCTURE_VOID;
    static final Supplier<Block> RANKING_BOARD = BUILDER_BLOCK;
    static final Supplier<Block> BOARD_PART = BUILDER_BLOCK;

    static final Supplier<BlockEntityType<?>> REDSTONE_ENTITY = StoryBlocks::none;
    static final Supplier<BlockEntityType<?>> COPY_ENTITY = StoryBlocks::none;
    static final Supplier<BlockEntityType<?>> BORDER_ENTITY = StoryBlocks::none;
    static final Supplier<BlockEntityType<?>> LOCATION_ENTITY = StoryBlocks::none;
    static final Supplier<BlockEntityType<?>> BENCH_ENTITY = StoryBlocks::none;
    static final Supplier<BlockEntityType<?>> DOOR_ENTITY = StoryBlocks::none;
    static final Supplier<BlockEntityType<?>> BUILDER_ENTITY = StoryBlocks::none;
    static final Supplier<BlockEntityType<?>> SCRIPTED_ENTITY = StoryBlocks::none;
    static final Supplier<BlockEntityType<?>> RANKING_ENTITY = StoryBlocks::none;
    static final Supplier<BlockEntityType<?>> QUEST_BOARD_ENTITY = StoryBlocks::none;

    private static BlockEntityType<?> none() { throw new IllegalStateException("StoryNPCs Lite has no blocks"); }

    public static List<Item> items() { return List.of(); }

    public static void register(IEventBus modEventBus) {}
}

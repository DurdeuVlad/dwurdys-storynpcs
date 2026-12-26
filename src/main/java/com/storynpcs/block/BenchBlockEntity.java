package com.storynpcs.block;

import com.storynpcs.domain.block.BenchSettings;
import com.storynpcs.domain.block.BlockKind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

/** A carpentry bench: which recipes it offers. What lies on it belongs to the player who uses it. */
public class BenchBlockEntity extends StoryBlockEntity<BenchSettings> {

    public BenchBlockEntity(BlockPos pos, BlockState state) {
        super(BlockKind.CARPENTRY_BENCH, StoryBlocks.BENCH_ENTITY.get(), pos, state);
    }

    public Component title() {
        return settings().getTitle().isEmpty() ? getBlockState().getBlock().getName()
                : Component.literal(settings().getTitle());
    }
}

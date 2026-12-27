package com.storynpcs.runtime.site;

import com.storynpcs.domain.common.NamespacedId;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** How one player or NPC sees the places around: the looks that are not simply the world. There is always at least one. */
public record SiteView(List<LookBlocks> looks) {

    public SiteView {
        looks = List.copyOf(looks);
    }

    /** What is seen at a place instead of the block of the world; null for that. */
    public @Nullable BlockState at(int x, int y, int z) {
        for (LookBlocks look : looks) {
            BlockState state = look.at(x, y, z);
            if (state != null) return state;
        }
        return null;
    }

    public @Nullable BlockState at(BlockPos pos) { return at(pos.getX(), pos.getY(), pos.getZ()); }

    /** The look around a place, also where it shows a block of the world. */
    public @Nullable LookBlocks around(BlockPos pos) {
        for (LookBlocks look : looks) {
            if (look.area().contains(pos.getX(), pos.getY(), pos.getZ())) return look;
        }
        return null;
    }

    public boolean shows(NamespacedId site, String key) {
        return looks.stream().anyMatch(look -> look.site().equals(site) && look.key().equals(key));
    }

    /** The world as it is seen. */
    public BlockGetter over(BlockGetter world) { return new Seen(this, world); }

    private record Seen(SiteView view, BlockGetter world) implements BlockGetter {
        @Override
        public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
            return view.at(pos) == null ? world.getBlockEntity(pos) : null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            BlockState seen = view.at(pos);
            return seen == null ? world.getBlockState(pos) : seen;
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            BlockState seen = view.at(pos);
            return seen == null ? world.getFluidState(pos) : seen.getFluidState();
        }

        @Override
        public int getHeight() { return world.getHeight(); }

        @Override
        public int getMinBuildHeight() { return world.getMinBuildHeight(); }
    }
}

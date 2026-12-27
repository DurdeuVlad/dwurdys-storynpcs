package com.storynpcs.item;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** What all creator tools have in common. */
public abstract class CreatorTool extends Item implements CreatorToolItem {

    protected CreatorTool(Properties properties) {
        super(properties);
    }

    /** A missed click must not cost a block of the village, which one left click does in creative mode. */
    @Override
    public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                   LivingEntity user) { return false; }
}

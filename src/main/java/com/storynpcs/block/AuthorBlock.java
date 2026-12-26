package com.storynpcs.block;

import com.mojang.serialization.MapCodec;
import com.storynpcs.service.BlockEditService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * A block for the people who build the world. As with a command block, only
 * operators in creative mode place, open or break it; the NPC wand opens it too.
 */
public class AuthorBlock extends BaseEntityBlock implements GameMasterBlock {

    private final BlockEntityType.BlockEntitySupplier<?> entity;
    private final MapCodec<AuthorBlock> codec;

    public AuthorBlock(Properties properties, BlockEntityType.BlockEntitySupplier<?> entity) {
        super(properties);
        this.entity = entity;
        this.codec = simpleCodec(same -> new AuthorBlock(same, entity));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return codec; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return entity.create(pos, state); }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        return level.isClientSide ? null : StoryBlockEntity::tick;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return BlockEditService.useWand(stack, level, pos, player)
                ? ItemInteractionResult.sidedSuccess(level.isClientSide)
                : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!player.canUseGameMasterBlocks()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer author) BlockEditService.open(author, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

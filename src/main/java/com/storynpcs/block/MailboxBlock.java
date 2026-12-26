package com.storynpcs.block;

import com.mojang.serialization.MapCodec;
import com.storynpcs.network.StoryNpcsNetwork;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Every player finds their own mail in every mailbox. */
public class MailboxBlock extends HorizontalDirectionalBlock {

    private static final MapCodec<MailboxBlock> CODEC = simpleCodec(MailboxBlock::new);
    private static final VoxelShape POST = Block.box(6, 0, 6, 10, 8, 10);
    private static final VoxelShape NORTH_SOUTH = Shapes.or(POST, Block.box(4, 8, 2, 12, 16, 14));
    private static final VoxelShape EAST_WEST = Shapes.or(POST, Block.box(2, 8, 4, 14, 16, 12));

    public MailboxBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<MailboxBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? NORTH_SOUTH : EAST_WEST;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) { return false; }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (player instanceof ServerPlayer reader) {
            StoryNpcsNetwork.sendPlayerPanel(reader, PlayerPanelViews.PANEL_MAIL);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

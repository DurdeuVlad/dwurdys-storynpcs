package com.storynpcs.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * A board to read from. Placed against a wall it hangs there, otherwise it stands on two legs. The front is 16
 * pixels wide and 14 high; see the models {@code board_wall} and {@code board_standing}.
 */
public abstract class BoardBlock extends BaseEntityBlock {

    /** Where the front looks. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty STANDING = BooleanProperty.create("standing");

    private static final Map<Direction, VoxelShape> HANGING_SHAPES = new EnumMap<>(Map.of(
            Direction.NORTH, box(0, 1, 14, 16, 15, 16), Direction.SOUTH, box(0, 1, 0, 16, 15, 2),
            Direction.WEST, box(14, 1, 0, 16, 15, 16), Direction.EAST, box(0, 1, 0, 2, 15, 16)));
    private static final VoxelShape STANDS_NORTH_SOUTH = Shapes.or(box(0, 2, 7, 16, 16, 9),
            box(1, 0, 7, 3, 2, 9), box(13, 0, 7, 15, 2, 9));
    private static final VoxelShape STANDS_EAST_WEST = Shapes.or(box(7, 2, 0, 9, 16, 16),
            box(7, 0, 1, 9, 2, 3), box(7, 0, 13, 9, 2, 15));

    protected BoardBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(STANDING, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STANDING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction side = context.getClickedFace();
        return side.getAxis().isHorizontal()
                ? defaultBlockState().setValue(FACING, side).setValue(STANDING, false)
                : defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        if (!state.getValue(STANDING)) return HANGING_SHAPES.get(facing);
        return facing.getAxis() == Direction.Axis.Z ? STANDS_NORTH_SOUTH : STANDS_EAST_WEST;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) { return false; }
}

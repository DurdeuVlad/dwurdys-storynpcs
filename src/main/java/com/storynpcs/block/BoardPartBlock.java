package com.storynpcs.block;

import com.mojang.serialization.MapCodec;
import com.storynpcs.service.BlockEditService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What a ranking board of several blocks covers besides its own block. The board draws itself; this block makes
 * all of it solid, so that a click anywhere on it means the board. The board places and removes its parts.
 */
public class BoardPartBlock extends Block implements GameMasterBlock {

    private static final MapCodec<BoardPartBlock> CODEC = simpleCodec(BoardPartBlock::new);
    /** How far a part of the largest board can be from its block. */
    private static final int REACH = RankingBoardEntity.LARGEST - 1;

    public BoardPartBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BoardBlock.FACING, Direction.NORTH)
                .setValue(BoardBlock.STANDING, false));
    }

    @Override
    protected MapCodec<BoardPartBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BoardBlock.FACING, BoardBlock.STANDING);
    }

    // ---- where the parts of a board are ----

    static BlockState partOf(BlockState board) {
        return StoryBlocks.BOARD_PART.get().defaultBlockState()
                .setValue(BoardBlock.FACING, board.getValue(BoardBlock.FACING))
                .setValue(BoardBlock.STANDING, board.getValue(BoardBlock.STANDING));
    }

    /** Every place besides the board itself: a standing board grows up from its block, a hanging one to all sides. */
    static List<BlockPos> places(BlockPos pos, BlockState board, int size) {
        Direction side = board.getValue(BoardBlock.FACING).getClockWise();
        int down = board.getValue(BoardBlock.STANDING) ? 0 : size / 2;
        List<BlockPos> places = new ArrayList<>();
        for (int column = -(size / 2); column <= size / 2; column++) {
            for (int row = -down; row < size - down; row++) {
                if (column != 0 || row != 0) places.add(pos.relative(side, column).above(row));
            }
        }
        return places;
    }

    /** The board that covers this place, or null for a part that was left behind. */
    @Nullable
    private static BlockPos boardOf(Level level, BlockPos pos, BlockState part) {
        Direction side = part.getValue(BoardBlock.FACING).getClockWise();
        for (int column = -REACH; column <= REACH; column++) {
            for (int row = -REACH; row <= REACH; row++) {
                BlockPos at = pos.relative(side, column).above(row);
                if (level.isLoaded(at) && level.getBlockEntity(at) instanceof RankingBoardEntity board
                        && partOf(board.getBlockState()) == part
                        && places(at, board.getBlockState(), board.size()).contains(pos)) {
                    return at;
                }
            }
        }
        return null;
    }

    /** The block that a player means by clicking here: for a part of a board the board itself. */
    public static BlockPos meant(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockPos board = state.getBlock() instanceof BoardPartBlock ? boardOf(level, pos, state) : null;
        return board == null ? pos : board;
    }

    static void remove(ServerLevel level, BlockPos pos, BlockState board, List<BlockPos> except) {
        BlockState part = partOf(board);
        for (BlockPos at : places(pos, board, RankingBoardEntity.LARGEST)) {
            if (except.contains(at) || !level.isLoaded(at) || level.getBlockState(at) != part) continue;
            BlockPos owner = boardOf(level, at, part);
            if (owner == null || owner.equals(pos)) level.removeBlock(at, false);
        }
    }

    // ---- everything a player does to it, they do to the board ----

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos board = boardOf(level, pos, state);
        return board != null && BlockEditService.useWand(stack, level, board, player)
                ? ItemInteractionResult.sidedSuccess(level.isClientSide)
                : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        BlockPos board = boardOf(level, pos, state);
        return board == null ? InteractionResult.PASS
                : level.getBlockState(board).useWithoutItem(level, player, hit.withPosition(board));
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        BlockPos board = boardOf(level, pos, state);
        if (board != null && !level.isClientSide) level.destroyBlock(board, false, player);
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(StoryBlocks.RANKING_BOARD.get());
    }

    // ---- body ----

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(BoardBlock.FACING);
        if (!state.getValue(BoardBlock.STANDING)) {
            return switch (facing) {
                case SOUTH -> box(0, 0, 0, 16, 16, 2);
                case WEST -> box(14, 0, 0, 16, 16, 16);
                case EAST -> box(0, 0, 0, 2, 16, 16);
                default -> box(0, 0, 14, 16, 16, 16);
            };
        }
        return facing.getAxis() == Direction.Axis.Z ? box(0, 0, 7, 16, 16, 9) : box(7, 0, 0, 9, 16, 16);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) { return 1.0F; }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) { return false; }
}

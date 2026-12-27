package com.storynpcs.block;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.service.BlockEditService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Shows the best players of something. A click opens the whole list, the NPC wand the settings. */
public class RankingBoardBlock extends BoardBlock implements GameMasterBlock {

    public RankingBoardBlock(Properties properties) { super(properties); }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new RankingBoardEntity(pos, state); }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                 BlockEntityType<T> type) {
        return level.isClientSide ? null : StoryBlockEntity::tick;
    }

    /** Also when a command turns the board around: its parts are made anew then. */
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (state != newState && level instanceof ServerLevel server) BoardPartBlock.remove(server, pos, state, List.of());
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (BlockEditService.useWand(player.getItemInHand(hand), level, pos, player)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        if (mod != null && player instanceof ServerPlayer reader
                && level.getBlockEntity(pos) instanceof RankingBoardEntity board) {
            mod.getRankings().open(reader, board.settings());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

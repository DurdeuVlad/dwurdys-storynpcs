package com.storynpcs.block;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.service.BlockEditService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Where players pick up tasks. A click opens the quest board, the NPC wand the settings. */
public class QuestBoardBlock extends BoardBlock implements GameMasterBlock {

    public QuestBoardBlock(Properties properties) { super(properties); }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new QuestBoardEntity(pos, state); }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (BlockEditService.useWand(player.getItemInHand(hand), level, pos, player)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        if (mod != null && player instanceof ServerPlayer reader
                && level.getBlockEntity(pos) instanceof QuestBoardEntity block) {
            String id = block.settings().getBoard();
            if (id.isEmpty()) reader.sendSystemMessage(PlayerText.of("message.storynpcs.board.empty_block"), true);
            else mod.getQuestBoards().open(reader, NamespacedId.parse(id).orElse(null));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

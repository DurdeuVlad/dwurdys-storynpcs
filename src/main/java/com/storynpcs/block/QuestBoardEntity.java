package com.storynpcs.block;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.NamespacedId;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Shows one quest board. */
public class QuestBoardEntity extends StoryBlockEntity<BoardSettings> {

    public QuestBoardEntity(BlockPos pos, BlockState state) {
        super(BlockKind.QUEST_BOARD, StoryBlocks.QUEST_BOARD_ENTITY.get(), pos, state);
    }

    @Override
    public String status() {
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        if (isUnread() || mod == null) return super.status();
        if (!ServerSettings.BOARDS_ENABLED.get()) return "quest_board.turned_off";
        if (settings().getBoard().isEmpty()) return "quest_board.none";
        QuestBoard board = NamespacedId.parse(settings().getBoard()).flatMap(mod.getRegistry()::getBoard).orElse(null);
        return board == null ? "quest_board.gone" : board.isEnabled() ? "" : "quest_board.closed";
    }
}

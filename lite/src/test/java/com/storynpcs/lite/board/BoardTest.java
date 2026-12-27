package com.storynpcs.lite.board;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.block.RankingSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoardTest {
    private static final BlockPos POS = new BlockPos(-977, 70, 1103);

    private static Board ranking(boolean standing) {
        RankingSettings settings = new RankingSettings();
        settings.setTitle("Most titles");
        settings.setSize(RankingSettings.Size.LARGE);
        return new Board("minecraft:overworld", POS, Direction.WEST, standing, BlockKind.RANKING_BOARD, settings);
    }

    @Test void comesBackFromTheWorldAsItWas() {
        Board board = ranking(false);
        Board back = Board.load(board.save());
        assertEquals(board.save(), back.save());
        assertEquals("Most titles", ((RankingSettings) back.settings()).getTitle());
        assertEquals(Direction.WEST, back.facing());
        assertFalse(back.standing());
    }

    @Test void isWrittenIntoATownAsTheBlockOfTheMod() {
        BoardSettings settings = new BoardSettings();
        Board board = new Board("minecraft:overworld", POS, Direction.SOUTH, true, BlockKind.QUEST_BOARD, settings);
        assertEquals("storynpcs:quest_board[facing=south,standing=true]", board.state());
        assertTrue(Boards.isBoard(board.state()) && Boards.isBoard("storynpcs:ranking_board"));
        assertFalse(Boards.isBoard("storynpcs:border[facing=south,standing=true]") || Boards.isBoard("minecraft:oak_sign"));
    }

    @Test void aHangingBoardIsAroundItsBlockAndAStandingOneAboveIt() {
        assertEquals(POS.getY(), ranking(true).floor());
        assertEquals(POS.getY() - 1, ranking(false).floor());
    }

    @Test void whatCannotBeReadIsRefused() {
        CompoundTag tag = ranking(true).save();
        tag.putString("Kind", "border");
        assertThrows(IllegalArgumentException.class, () -> Board.load(tag));
        CompoundTag up = ranking(true).save();
        up.putString("Facing", "up");
        assertThrows(IllegalArgumentException.class, () -> Board.load(up));
    }
}

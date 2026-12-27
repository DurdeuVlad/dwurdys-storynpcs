package com.storynpcs.lite.board;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.runtime.quest.Whereabouts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/**
 * A quest board or a ranking board in the world.
 *
 * @param pos      where the block of the mod would be: the foot of a standing board, the middle of a hanging one
 * @param facing   where its front looks
 * @param standing on legs, instead of at a wall
 * @param settings what it shows; a changed board is another one
 */
public record Board(String dimension, BlockPos pos, Direction facing, boolean standing, BlockKind kind, BlockSettings settings) {

    public Board with(BlockSettings changed) { return new Board(dimension, pos, facing, standing, kind, changed); }

    boolean isIn(ServerLevel level) { return dimension.equals(Whereabouts.dimension(level)); }

    /** Width and height in blocks. */
    int size() { return settings instanceof RankingSettings ranking ? ranking.getSize().blocks() : 1; }

    /** The lowest block that it covers. */
    int floor() { return standing ? pos.getY() : pos.getY() - size() / 2; }

    /** The block of the mod, as a file with buildings writes it. */
    public String state() { return StoryNpcs.MOD_ID + ":" + kind.path() + "[facing=" + facing.getName() + ",standing=" + standing + "]"; }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Dimension", dimension);
        tag.putLong("Pos", pos.asLong());
        tag.putString("Facing", facing.getName());
        tag.putBoolean("Standing", standing);
        tag.putString("Kind", kind.path());
        tag.putString("Settings", BlockKind.write(settings));
        return tag;
    }

    /** @throws IllegalArgumentException when it cannot be read */
    static Board load(CompoundTag tag) {
        BlockKind kind = Boards.kind(tag.getStringOr("Kind", ""));
        Direction facing = Direction.byName(tag.getStringOr("Facing", ""));
        if (kind == null || facing == null || facing.getAxis().isVertical()) throw new IllegalArgumentException("no such board");
        return new Board(tag.getStringOr("Dimension", ""), BlockPos.of(tag.getLongOr("Pos", 0L)), facing,
                tag.getBooleanOr("Standing", true), kind, kind.read(tag.getStringOr("Settings", "{}")));
    }
}

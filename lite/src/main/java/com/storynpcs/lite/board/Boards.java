package com.storynpcs.lite.board;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.runtime.WorldTags;
import com.storynpcs.runtime.quest.Whereabouts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every board of this world, saved with it. In the mod they are blocks; a client without the mod
 * does not know those, so {@link BoardFigure} builds them from what Minecraft can show.
 */
public final class Boards extends SavedData {
    private static final Pattern BLOCK = Pattern.compile(StoryNpcs.MOD_ID + ":(\\w+)(?:\\[facing=(\\w+),standing=(true|false)])?");
    private static final SavedDataType<Boards> TYPE = WorldTags.type("boards", Boards::load, Boards::save);
    static final List<BlockKind> KINDS = List.of(BlockKind.QUEST_BOARD, BlockKind.RANKING_BOARD);

    private record Place(String dimension, BlockPos pos) {}

    private final Map<Place, Board> boards = new HashMap<>();
    /** What could not be read, kept for a version that can. */
    private final ListTag unread = new ListTag();

    private Boards() {}

    public static Boards of(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(TYPE); }

    /** @return null for a block that is no board */
    static BlockKind kind(String path) {
        return KINDS.stream().filter(kind -> kind.path().equals(path)).findFirst().orElse(null);
    }

    public Collection<Board> all() { return boards.values(); }

    public Board at(Level level, BlockPos pos) { return boards.get(new Place(Whereabouts.dimension(level), pos)); }

    /** Puts a board there, or changes the one that is there. */
    public void put(Board board) {
        boards.put(new Place(board.dimension(), board.pos()), board);
        setDirty();
    }

    /** @param block as a file with buildings writes it, see {@link Board#state} */
    public static boolean isBoard(String block) {
        Matcher parts = BLOCK.matcher(block);
        return parts.matches() && kind(parts.group(1)) != null;
    }

    /** Puts a board there that came in such a file. */
    public void put(Level level, BlockPos pos, String block, Rotation rotation, String settings) {
        Matcher parts = BLOCK.matcher(block);
        if (!parts.matches()) throw new IllegalArgumentException(block);
        BlockKind kind = kind(parts.group(1));
        Direction facing = parts.group(2) == null ? Direction.NORTH : Direction.byName(parts.group(2));
        try {
            put(new Board(Whereabouts.dimension(level), pos.immutable(), rotation.rotate(facing),
                    !"false".equals(parts.group(3)), kind, kind.read(settings)));
        } catch (IllegalArgumentException e) {
            StoryNpcs.LOGGER.warn("The board at {} cannot be read: {}", pos, e.getMessage());
        }
    }

    public void remove(Board board) {
        if (boards.remove(new Place(board.dimension(), board.pos())) != null) setDirty();
    }

    public List<Board> inside(ServerLevel level, BlockPos corner, BlockPos end) {
        BoundingBox box = BoundingBox.fromCorners(corner, end);
        return boards.values().stream().filter(board -> board.isIn(level) && box.isInside(board.pos())).toList();
    }

    /** Whether a quest means the board at this place when it names a block of the mod. */
    public static boolean isMeant(String target, Level level, BlockPos pos) {
        Board board = level.getServer() == null ? null : of(level.getServer()).at(level, pos);
        return board != null && target.trim().equals(StoryNpcs.MOD_ID + ":" + board.kind().path());
    }

    // ---- saving ----

    private CompoundTag save() {
        ListTag list = unread.copy();
        boards.values().forEach(board -> list.add(board.save()));
        CompoundTag tag = new CompoundTag();
        tag.put("Boards", list);
        return tag;
    }

    private static Boards load(CompoundTag tag) {
        Boards boards = new Boards();
        for (Tag one : tag.getListOrEmpty("Boards")) {
            try {
                Board board = Board.load((CompoundTag) one);
                boards.boards.put(new Place(board.dimension(), board.pos()), board);
            } catch (IllegalArgumentException e) {
                StoryNpcs.LOGGER.warn("A board of this world cannot be read and is not shown: {}", e.getMessage());
                boards.unread.add(one);
            }
        }
        return boards;
    }
}

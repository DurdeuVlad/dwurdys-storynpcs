package com.storynpcs.lite;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.domain.block.LocationSettings;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.lite.board.Board;
import com.storynpcs.lite.board.Boards;
import com.storynpcs.runtime.quest.RememberedPlaces;
import com.storynpcs.runtime.quest.Whereabouts;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.List;

/**
 * Places that quests know by a name. In the mod a Quest Location block stands there. Lite has no
 * such block, so it keeps only the list that the mod makes of them.
 */
public final class Places {
    private static final String BLOCK = StoryNpcs.MOD_ID + ":" + BlockKind.QUEST_LOCATION.path();
    private static final String SETTINGS = "Settings";

    private Places() {}

    private static boolean isPlace(String block) { return block.equals(BLOCK) || block.startsWith(BLOCK + "["); }

    /** Whether a block of the mod in a zone is something that Lite keeps in its own way. */
    public static boolean isKept(String block) { return isPlace(block) || Boards.isBoard(block); }

    /** Whether the player is at one of the places of this name. */
    public static boolean isAt(ServerPlayer player, String name) {
        String here = Whereabouts.dimension(player.level());
        return RememberedPlaces.of(player.level().getServer()).locations().entrySet().stream().anyMatch(one -> {
            double range = one.getValue().range() + 0.5;
            BlockPos pos = one.getKey().pos();
            return one.getValue().name().equalsIgnoreCase(name.trim()) && one.getKey().dimension().equals(here)
                    && player.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5) <= range * range;
        });
    }

    /**
     * What a zone brings along for this block, if it is a place or a board.
     *
     * @param state    the block as the file writes it, with its properties
     * @param rotation how the zone is turned
     */
    public static void remember(ServerLevel level, BlockPos pos, Schematic.BlockEntityRecord block, String state, Rotation rotation) {
        if (Boards.isBoard(state)) {
            Boards.of(level.getServer()).put(level, pos, state, rotation, block.data().getStringOr(SETTINGS, "{}"));
            return;
        }
        if (!isPlace(block.id())) return;
        try {
            var place = (LocationSettings) BlockKind.QUEST_LOCATION.read(block.data().getStringOr(SETTINGS, ""));
            RememberedPlaces.of(level.getServer()).remember(at(level, pos),
                    new RememberedPlaces.Location(place.getName(), place.getRange()));
        } catch (IllegalArgumentException e) {
            StoryNpcs.LOGGER.warn("The place at {} cannot be read: {}", pos, e.getMessage());
        }
    }

    public static void forget(ServerLevel level, BlockPos corner, BlockPos end) {
        RememberedPlaces places = RememberedPlaces.of(level.getServer());
        inside(level, corner, end).forEach(places::forget);
        Boards boards = Boards.of(level.getServer());
        boards.inside(level, corner, end).forEach(boards::remove);
    }

    /** Puts the places and boards into a zone that is being saved, as the blocks that the mod would find there. */
    public static void addTo(ServerLevel level, BlockPos corner, int width, int height, int length,
                             List<String> palette, int[] blocks, List<Schematic.BlockEntityRecord> contents) {
        RememberedPlaces places = RememberedPlaces.of(level.getServer());
        for (var place : inside(level, corner, corner.offset(width - 1, height - 1, length - 1))) {
            if (!level.getBlockState(place.pos()).isAir()) continue; // something was built there
            RememberedPlaces.Location location = places.locations().get(place);
            LocationSettings settings = new LocationSettings();
            settings.setName(location.name());
            settings.setRange(location.range());
            add(place.pos().subtract(corner), BLOCK, BLOCK, settings, width, length, palette, blocks, contents);
        }
        for (Board board : Boards.of(level.getServer()).inside(level, corner, corner.offset(width - 1, height - 1, length - 1))) {
            if (!level.getBlockState(board.pos()).isAir()) continue;
            add(board.pos().subtract(corner), StoryNpcs.MOD_ID + ":" + board.kind().path(), board.state(), board.settings(),
                    width, length, palette, blocks, contents);
        }
    }

    private static void add(BlockPos in, String id, String state, BlockSettings settings, int width, int length,
                            List<String> palette, int[] blocks, List<Schematic.BlockEntityRecord> contents) {
        if (!palette.contains(state)) palette.add(state);
        blocks[(in.getY() * length + in.getZ()) * width + in.getX()] = palette.indexOf(state);
        CompoundTag data = new CompoundTag();
        data.putString(SETTINGS, BlockKind.write(settings));
        contents.add(new Schematic.BlockEntityRecord(in.getX(), in.getY(), in.getZ(), id, data));
    }

    private static List<RememberedPlaces.BlockPlace> inside(ServerLevel level, BlockPos corner, BlockPos end) {
        String here = Whereabouts.dimension(level);
        BoundingBox box = BoundingBox.fromCorners(corner, end);
        return RememberedPlaces.of(level.getServer()).locations().keySet().stream()
                .filter(place -> place.dimension().equals(here) && box.isInside(place.pos())).toList();
    }

    private static RememberedPlaces.BlockPlace at(ServerLevel level, BlockPos pos) {
        return new RememberedPlaces.BlockPlace(Whereabouts.dimension(level), pos.immutable());
    }
}

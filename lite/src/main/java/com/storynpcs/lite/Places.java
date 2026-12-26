package com.storynpcs.lite;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.LocationSettings;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.runtime.quest.RememberedPlaces;
import com.storynpcs.runtime.quest.Whereabouts;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

    public static boolean isPlace(String block) { return block.equals(BLOCK) || block.startsWith(BLOCK + "["); }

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

    /** What a zone brings along for this block, if it is a place. */
    public static void remember(ServerLevel level, BlockPos pos, Schematic.BlockEntityRecord block) {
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
    }

    /** Puts the places into a zone that is being saved, as the blocks that the mod would find there. */
    public static void addTo(ServerLevel level, BlockPos corner, int width, int height, int length,
                             List<String> palette, int[] blocks, List<Schematic.BlockEntityRecord> contents) {
        RememberedPlaces places = RememberedPlaces.of(level.getServer());
        for (var place : inside(level, corner, corner.offset(width - 1, height - 1, length - 1))) {
            if (!level.getBlockState(place.pos()).isAir()) continue; // something was built there
            if (!palette.contains(BLOCK)) palette.add(BLOCK);
            BlockPos in = place.pos().subtract(corner);
            blocks[(in.getY() * length + in.getZ()) * width + in.getX()] = palette.indexOf(BLOCK);
            RememberedPlaces.Location location = places.locations().get(place);
            LocationSettings settings = new LocationSettings();
            settings.setName(location.name());
            settings.setRange(location.range());
            CompoundTag data = new CompoundTag();
            data.putString(SETTINGS, BlockKind.write(settings));
            contents.add(new Schematic.BlockEntityRecord(in.getX(), in.getY(), in.getZ(), BLOCK, data));
        }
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

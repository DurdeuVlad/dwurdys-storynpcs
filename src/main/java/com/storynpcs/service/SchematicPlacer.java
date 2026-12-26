package com.storynpcs.service;

import com.storynpcs.block.StoryBlocks;
import com.storynpcs.domain.schematic.BuildPlan;
import com.storynpcs.domain.schematic.Schematic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Turns the entries of a {@link BuildPlan} into blocks at one place in the world. */
public final class SchematicPlacer {

    /** Legacy MCEdit TileEntities id → modern block-entity registry key. */
    private static final Map<String, String> LEGACY_BE_IDS = Map.ofEntries(
            Map.entry("Chest", "minecraft:chest"),
            Map.entry("TrappedChest", "minecraft:trapped_chest"),
            Map.entry("EnderChest", "minecraft:ender_chest"),
            Map.entry("Furnace", "minecraft:furnace"),
            Map.entry("Sign", "minecraft:sign"),
            Map.entry("Banner", "minecraft:banner"),
            Map.entry("Skull", "minecraft:skull"),
            Map.entry("Beacon", "minecraft:beacon"),
            Map.entry("Dispenser", "minecraft:dispenser"),
            Map.entry("Dropper", "minecraft:dropper"),
            Map.entry("Hopper", "minecraft:hopper"),
            Map.entry("Jukebox", "minecraft:jukebox"),
            Map.entry("NoteBlock", "minecraft:note_block"),
            Map.entry("EnchantTable", "minecraft:enchanting_table"),
            Map.entry("BrewingStand", "minecraft:brewing_stand"),
            Map.entry("Comparator", "minecraft:comparator"),
            Map.entry("DaylightDetector", "minecraft:daylight_detector"),
            Map.entry("CommandBlock", "minecraft:command_block"),
            Map.entry("MobSpawner", "minecraft:spawner"),
            Map.entry("FlowerPot", "minecraft:flower_pot"),
            Map.entry("Bed", "minecraft:bed"),
            Map.entry("Structure", "minecraft:structure_block"));

    private final ServerLevel level;
    private final BlockPos origin;
    private final Rotation rotation;
    /** Palette name → resolved state; Optional.empty marks unresolvable. */
    private final Map<String, Optional<BlockState>> stateCache = new HashMap<>();

    public SchematicPlacer(ServerLevel level, BlockPos origin, int quarterTurns) {
        this.level = level;
        this.origin = origin;
        this.rotation = switch (Math.floorMod(quarterTurns, 4)) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    public BlockPos at(BuildPlan.Placement cell) {
        return origin.offset(cell.dx(), cell.dy(), cell.dz());
    }

    /** Whether a building site stands there. It has to see the building through, so nothing replaces it. */
    public boolean isTaken(BlockPos pos) { return level.getBlockState(pos).is(StoryBlocks.BUILDER_BLOCK.get()); }

    /** The block that belongs there, or empty if this game does not know it. */
    public Optional<BlockState> state(BuildPlan.Placement cell) {
        return stateCache.computeIfAbsent(cell.palette(),
                name -> block(level, name).map(found -> found.rotate(rotation)));
    }

    /** The block of this name with its properties, or empty if this game does not know it. */
    public static Optional<BlockState> block(ServerLevel level, String name) {
        BlockState state = parseOrNull(level, name);
        if (state == null) {
            // Files from an older Minecraft may use a name that changed since.
            int properties = name.indexOf('[');
            String block = properties < 0 ? name : name.substring(0, properties);
            String renamed = com.storynpcs.item.SavedItemData.blockName(block);
            if (!renamed.equals(block)) {
                state = parseOrNull(level, renamed + name.substring(block.length()));
            }
        }
        return Optional.ofNullable(state);
    }

    private static BlockState parseOrNull(ServerLevel level, String name) {
        try {
            return net.minecraft.commands.arguments.blocks.BlockStateParser
                    .parseForBlock(level.registryAccess().lookupOrThrow(Registries.BLOCK), name, false).blockState();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Applies one carried block-entity payload to the block that stands there.
     * The caller makes sure that this build placed that block: a payload must
     * never land on a block entity that was there before.
     */
    public boolean applyBlockEntity(Schematic.BlockEntityRecord record) {
        BlockPos pos = origin.offset(record.x(), record.y(), record.z());
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        var blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null || !typeMatches(record.id(), blockEntity)) {
            return false;
        }
        try {
            blockEntity.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(
                    net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), record.data()));
            blockEntity.setChanged();
            return true;
        } catch (Exception ignored) {
            // A payload that doesn't match the placed block is skipped —
            // the build result still stands.
            return false;
        }
    }

    /** Recorded BE id must match the placed block entity's registry type. */
    private static boolean typeMatches(String recordedId, net.minecraft.world.level.block.entity.BlockEntity be) {
        String expected = recordedId.indexOf(':') >= 0 ? recordedId
                : LEGACY_BE_IDS.getOrDefault(recordedId, "");
        if (expected.isEmpty()) {
            return false;
        }
        var actual = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
        return actual != null && expected.equals(actual.toString());
    }
}

package com.storynpcs.zone;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.migration.MinecraftUpgrade;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.zip.GZIPInputStream;

/** Reads a box of the world, and puts blocks and entities that were read back somewhere else. */
public final class WorldCopy {

    /** Neighbours are not told, so nothing falls, flows or pops off while only half of it is there. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final long MAX_ENTITY_BYTES = 64L * 1024 * 1024;

    private WorldCopy() {}

    // ---- reading ----

    /** All blocks from one corner to the other, with what they hold. */
    public static Schematic blocks(ServerLevel level, String name, BlockPos corner, BlockPos end) {
        int width = end.getX() - corner.getX() + 1, height = end.getY() - corner.getY() + 1,
                length = end.getZ() - corner.getZ() + 1;
        int[] blocks = new int[width * height * length];
        List<String> palette = new ArrayList<>();
        Map<BlockState, Integer> indexOf = new IdentityHashMap<>();
        List<Schematic.BlockEntityRecord> contents = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int at = 0;
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < length; z++) {
                for (int x = 0; x < width; x++) {
                    BlockState state = level.getBlockState(pos.setWithOffset(corner, x, y, z));
                    blocks[at++] = indexOf.computeIfAbsent(state, added -> {
                        palette.add(BlockStateParser.serialize(added));
                        return palette.size() - 1;
                    });
                    BlockEntity entity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
                    if (entity != null) {
                        contents.add(new Schematic.BlockEntityRecord(x, y, z,
                                String.valueOf(BlockEntityType.getKey(entity.getType())),
                                entity.saveWithoutMetadata()));
                    }
                }
            }
        }
        return new Schematic(name, width, height, length, palette, blocks, contents, List.of());
    }

    /**
     * Whoever and whatever stands in the box, as the game keeps it in its structures.
     *
     * @param change what is written instead of the data of an entity
     * @return a compressed file, or nothing at all when there is nobody
     */
    public static byte[] entities(ServerLevel level, BlockPos corner, BlockPos end, Predicate<Entity> wanted,
                                  UnaryOperator<CompoundTag> change) throws IOException {
        ListTag list = new ListTag();
        for (Entity entity : level.getEntities((Entity) null, new AABB(corner, end.offset(1, 1, 1)), wanted)) {
            CompoundTag data = new CompoundTag();
            if (!entity.save(data)) continue;
            BlockPos block = entity instanceof HangingEntity hanging ? hanging.getPos() : entity.blockPosition();
            if (!isInside(block, corner, end)) continue;
            data.remove("UUID");
            CompoundTag entry = new CompoundTag();
            entry.put("pos", numbers(entity.getX() - corner.getX(), entity.getY() - corner.getY(),
                    entity.getZ() - corner.getZ()));
            entry.put("blockPos", numbers(block.subtract(corner)));
            entry.put("nbt", change.apply(data));
            list.add(entry);
        }
        if (list.isEmpty()) return new byte[0];
        CompoundTag root = new CompoundTag();
        root.put("entities", list);
        return entityFile(root);
    }

    private static byte[] entityFile(CompoundTag root) throws IOException {
        root.putInt(MinecraftUpgrade.DATA_VERSION, MinecraftUpgrade.currentVersion());
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, out);
        return out.toByteArray();
    }

    /**
     * A file that {@link #entities} made, in the format of this Minecraft.
     *
     * @param dataVersion the Minecraft that wrote the blocks beside it; files before StoryNPCs 1.9.0 do not say it themselves
     * @return the same file if it is damaged, which {@link #readEntities} reports
     */
    public static byte[] currentEntities(byte[] file, int dataVersion) throws IOException {
        if (file.length == 0) return file;
        CompoundTag root;
        try {
            root = readEntityFile(file);
        } catch (IOException damaged) {
            return file;
        }
        ListTag entities = root.getList("entities", Tag.TAG_COMPOUND);
        int version = root.contains(MinecraftUpgrade.DATA_VERSION, Tag.TAG_ANY_NUMERIC) ? root.getInt(MinecraftUpgrade.DATA_VERSION)
                : MinecraftUpgrade.holdsOldItems(entities) ? MinecraftUpgrade.MINECRAFT_1_20_1 : dataVersion;
        if (!MinecraftUpgrade.isOld(version)) return file;
        for (Tag one : entities) {
            CompoundTag entry = (CompoundTag) one;
            entry.put("nbt", MinecraftUpgrade.entity(entry.getCompound("nbt"), version));
        }
        return entityFile(root);
    }

    private static CompoundTag readEntityFile(byte[] file) throws IOException {
        try (var in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(file)))) {
            return NbtIo.read(in, new NbtAccounter(MAX_ENTITY_BYTES));
        }
    }

    /** Not players, their pets, monsters of the night, dropped items or arrows. */
    public static boolean belongsToThePlace(Entity entity) {
        if (entity instanceof StoryNpcEntity || entity.isPassenger()
                || entity instanceof TamableAnimal pet && pet.isTame()) return false;
        return entity instanceof HangingEntity || entity instanceof ArmorStand || entity instanceof Display
                || entity instanceof Animal || entity instanceof AbstractMinecart || entity instanceof Boat
                || entity instanceof Mob mob && mob.isPersistenceRequired();
    }

    public static boolean isInside(BlockPos pos, BlockPos corner, BlockPos end) {
        return pos.getX() >= corner.getX() && pos.getY() >= corner.getY() && pos.getZ() >= corner.getZ()
                && pos.getX() <= end.getX() && pos.getY() <= end.getY() && pos.getZ() <= end.getZ();
    }

    private static ListTag numbers(double x, double y, double z) {
        ListTag list = new ListTag();
        list.add(DoubleTag.valueOf(x));
        list.add(DoubleTag.valueOf(y));
        list.add(DoubleTag.valueOf(z));
        return list;
    }

    private static ListTag numbers(Vec3i block) {
        ListTag list = new ListTag();
        list.add(IntTag.valueOf(block.getX()));
        list.add(IntTag.valueOf(block.getY()));
        list.add(IntTag.valueOf(block.getZ()));
        return list;
    }

    // ---- putting back ----

    /**
     * What the names of blocks mean here, turned; null for what stays as it is in the world.
     *
     * @param unknown gets the names of blocks that do not exist here, which become air
     */
    public static BlockState[] palette(ServerLevel level, List<String> names, Rotation rotation, Collection<String> unknown) {
        BlockState[] states = new BlockState[names.size()];
        for (int i = 0; i < states.length; i++) {
            if (names.get(i).startsWith("minecraft:structure_void")) continue;
            try {
                states[i] = BlockStateParser.parseForBlock(level.registryAccess().lookupOrThrow(Registries.BLOCK),
                        names.get(i), false).blockState().rotate(rotation);
            } catch (CommandSyntaxException e) {
                unknown.add(names.get(i).replaceFirst("\\[.*", ""));
                states[i] = Blocks.AIR.defaultBlockState();
            }
        }
        return states;
    }

    /** @param data what the block holds, such as the items in a chest; null for nothing */
    public static void put(ServerLevel level, BlockPos at, BlockState state, @Nullable CompoundTag data) {
        BlockState old = level.getBlockState(at);
        // Without its contents a chest that goes away has nothing to throw on the ground.
        if (old.hasBlockEntity()) level.removeBlockEntity(at);
        if (old != state || old.hasBlockEntity()) level.setBlock(at, state, FLAGS);
        BlockEntity entity = data != null && state.hasBlockEntity() ? level.getBlockEntity(at) : null;
        if (entity == null) return;
        try {
            entity.load(data);
            entity.setChanged();
            level.sendBlockUpdated(at, state, state, Block.UPDATE_CLIENTS);
        } catch (RuntimeException e) {
            StoryNpcs.LOGGER.warn("What was in the {} at {} could not be put back: {}",
                    state.getBlock(), at.toShortString(), e.toString());
        }
    }

    /** The entries of a file that {@link #entities} made; change them before they go to {@link #placeEntities}. */
    public static ListTag readEntities(byte[] file) throws IOException {
        if (file.length == 0) return new ListTag();
        return readEntityFile(file).getList("entities", Tag.TAG_COMPOUND);
    }

    /** The game knows best how to turn pictures and item frames, so it does it as for its own structures. */
    public static void placeEntities(ServerLevel level, BlockPos corner, Vec3i size, ListTag entities, Rotation rotation) {
        if (entities.isEmpty()) return;
        CompoundTag structure = new CompoundTag();
        structure.put("size", numbers(size));
        structure.put("palette", new ListTag());
        structure.put("blocks", new ListTag());
        structure.put("entities", entities);
        StructureTemplate template = new StructureTemplate();
        template.load(BuiltInRegistries.BLOCK.asLookup(), structure);
        template.placeInWorld(level, corner, corner, new StructurePlaceSettings().setRotation(rotation),
                level.getRandom(), Block.UPDATE_CLIENTS);
    }
}

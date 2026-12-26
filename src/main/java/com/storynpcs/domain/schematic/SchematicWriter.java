package com.storynpcs.domain.schematic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Writes a schematic as a Sponge {@code .schem} file, version 2, which other building tools read as well. */
public final class SchematicWriter {

    private static final int VERSION = 2;

    private SchematicWriter() {}

    /** @param dataVersion the {@code DataVersion} of the game that the block names belong to */
    public static byte[] toBytes(Schematic schematic, int dataVersion) {
        CompoundTag root = new CompoundTag();
        root.putInt("Version", VERSION);
        root.putInt("DataVersion", dataVersion);
        root.putShort("Width", (short) schematic.width());
        root.putShort("Height", (short) schematic.height());
        root.putShort("Length", (short) schematic.length());
        root.putIntArray("Offset", new int[]{0, 0, 0});
        CompoundTag palette = new CompoundTag();
        for (int i = 0; i < schematic.palette().size(); i++) palette.putInt(schematic.palette().get(i), i);
        root.put("Palette", palette);
        root.putInt("PaletteMax", schematic.palette().size());
        root.putByteArray("BlockData", varints(schematic.blocks()));
        ListTag blockEntities = new ListTag();
        for (Schematic.BlockEntityRecord record : schematic.blockEntities()) {
            CompoundTag tag = record.data().copy();
            tag.putString("Id", record.id());
            tag.put("Pos", new IntArrayTag(new int[]{record.x(), record.y(), record.z()}));
            blockEntities.add(tag);
        }
        root.put("BlockEntities", blockEntities);
        var out = new ByteArrayOutputStream();
        try {
            NbtIo.writeCompressed(root, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static byte[] varints(int[] values) {
        var out = new ByteArrayOutputStream(values.length);
        for (int value : values) {
            while ((value & ~0x7F) != 0) {
                out.write(value & 0x7F | 0x80);
                value >>>= 7;
            }
            out.write(value);
        }
        return out.toByteArray();
    }

    /** Puts the file in place in one step, so that nobody ever reads half a building. */
    public static void write(Path file, byte[] bytes) throws IOException {
        Files.createDirectories(file.getParent());
        Path unfinished = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
        try {
            Files.write(unfinished, bytes);
            try {
                Files.move(unfinished, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(unfinished);
        }
    }
}

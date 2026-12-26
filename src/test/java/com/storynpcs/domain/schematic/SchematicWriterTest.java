package com.storynpcs.domain.schematic;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class SchematicWriterTest {

    @Test
    void aWrittenBuildingReadsBackTheSame() throws Exception {
        CompoundTag sign = new CompoundTag();
        sign.putString("text", "Mill");
        // More than 127 kinds of blocks, so that some indices take two bytes.
        List<String> palette = IntStream.range(0, 300).mapToObj(i -> "minecraft:block_" + i).toList();
        int[] blocks = IntStream.range(0, 300).toArray();
        var written = new Schematic("mill", 10, 5, 6, palette, blocks,
                List.of(new Schematic.BlockEntityRecord(1, 2, 3, "minecraft:sign", sign)), List.of());

        Schematic read = SchematicReader.read("mill", SchematicWriter.toBytes(written, 3955));

        assertThat(read.width()).isEqualTo(10);
        assertThat(read.height()).isEqualTo(5);
        assertThat(read.length()).isEqualTo(6);
        assertThat(read.palette()).isEqualTo(palette);
        assertThat(read.blocks()).isEqualTo(blocks);
        assertThat(read.diagnostics()).isEmpty();
        assertThat(read.blockEntities()).singleElement().satisfies(record -> {
            assertThat(record.id()).isEqualTo("minecraft:sign");
            assertThat(record.x()).isEqualTo(1);
            assertThat(record.y()).isEqualTo(2);
            assertThat(record.z()).isEqualTo(3);
            assertThat(record.data().getStringOr("text", "")).isEqualTo("Mill");
        });
    }

    @Test
    void writingLeavesOnlyTheFinishedFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("schematics").resolve("mill.schem");
        SchematicWriter.write(file, new byte[]{1});
        SchematicWriter.write(file, new byte[]{2, 3});
        assertThat(Files.readAllBytes(file)).containsExactly(2, 3);
        try (var files = Files.list(file.getParent())) {
            assertThat(files).containsExactly(file);
        }
    }
}

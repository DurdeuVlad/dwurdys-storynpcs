package com.storynpcs.zone;

import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.schematic.SchematicWriter;
import java.io.IOException;
import java.util.List;

/** Small zones for tests. */
final class ZoneFixtures {

    private ZoneFixtures() {}

    static byte[] blocks(int width, int height, int length, List<Schematic.BlockEntityRecord> contents) throws IOException {
        return SchematicWriter.toBytes(new Schematic("blocks", width, height, length, List.of("minecraft:stone"),
                new int[width * height * length], contents, List.of()), 3955);
    }
}

package com.storynpcs.integration;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModsTomlTest {
    /** To Forge an empty range fits no version: the game would refuse to start beside the other mod. */
    @Test
    void theOtherModsMayHaveAnyVersion() throws Exception {
        String toml = Files.readString(Path.of("src/main/resources/META-INF/mods.toml"));
        assertFalse(toml.contains("versionRange=\"\""));
        for (OutsideMod mod : OutsideMod.values()) {
            if (mod == OutsideMod.STORYNPCS) continue;
            String entry = toml.substring(toml.indexOf("modId=\"" + mod.modId() + "\""));
            assertTrue(entry.contains("versionRange=\"[0,)\""), mod.modId());
            assertTrue(entry.substring(0, entry.indexOf("versionRange")).contains("mandatory=false"), mod.modId());
        }
    }
}

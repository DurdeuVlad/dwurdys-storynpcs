package com.storynpcs.network;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NetworkVersionTest {

    @Test
    @DisplayName("a new minor version of the mod does not connect to an older one")
    void followsTheMinorVersionOfTheMod() throws IOException {
        Properties gradle = new Properties();
        try (InputStream in = Files.newInputStream(Path.of("gradle.properties"))) {
            gradle.load(in);
        }
        assertEquals(minor(gradle.getProperty("mod_version")), minor(StoryNpcsNetwork.VERSION));
    }

    private static String minor(String version) {
        return version.substring(0, version.indexOf('.', version.indexOf('.') + 1));
    }
}

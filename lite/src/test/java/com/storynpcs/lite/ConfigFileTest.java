package com.storynpcs.lite;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigFileTest {
    @TempDir Path folder;
    private Path file;
    private ModConfigSpec config;
    private ModConfigSpec.ConfigValue<Boolean> on;
    private ModConfigSpec.ConfigValue<Long> range;
    private final List<String> problems = new ArrayList<>();

    @BeforeEach void setUp() {
        file = folder.resolve("config.yml");
        var builder = new ModConfigSpec.Builder().comment("About shops").push("shops");
        on = builder.comment("Whether there are shops").define("shops.enabled", true);
        range = builder.comment("How near").defineInRange("shops.rangeBlocks", 8, 1, 64);
        config = builder.build();
    }

    @Test void writesEverySettingWithWhatItDoes() throws Exception {
        config.open(file, problems::add);
        String text = Files.readString(file);
        assertTrue(text.contains("# Whether there are shops") && text.contains("rangeBlocks: 8"), text);
        assertEquals(List.of(), problems);
    }

    @Test void aWrongValueIsReportedAndLeavesTheOthersAlone() throws Exception {
        Files.writeString(file, "shops:\n  enabled: false\n  rangeBlocks: 900\n");
        config.open(file, problems::add);
        assertFalse(on.get());
        assertEquals(8L, range.get());
        assertEquals(1, problems.size());
    }

    @Test void noticesWhenSomebodyEditsTheFile() throws Exception {
        config.open(file, problems::add);
        assertFalse(config.readAgainIfChanged(problems::add));
        Files.writeString(file, Files.readString(file).replace("rangeBlocks: 8", "rangeBlocks: 20"));
        assertTrue(config.readAgainIfChanged(problems::add));
        assertEquals(20L, range.get());
    }

    @Test void leavesOutTheSettingsOfModsThatNoPaperServerHas() throws Exception {
        var builder = new ModConfigSpec.Builder();
        builder.define("levels.showInName", true);
        builder.define("levels.lifepathSkills", true);
        builder.define("irons_spellbooks.enabled", true);
        builder.build().open(file, problems::add);
        String text = Files.readString(file);
        assertTrue(text.contains("showInName"), text);
        assertFalse(text.contains("lifepath") || text.contains("irons_spellbooks"), text);
        assertEquals(List.of(), problems);
    }
}

package com.storynpcs.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.persistence.RuntimeTunablesStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/** storynpcs-server.toml, the numbers behind it and the guide that lists them. */
class ServerSettingsTest {

    private static final String BOSS_BAR = "sim.budget.nearby.animation";
    private static final String BLOCKS = RuntimeTunables.SCHEMATIC_BUILD_BLOCKS_PER_TICK;

    @TempDir Path world;
    @TempDir Path config;
    private SettingsFile file;

    @BeforeEach
    void openTheFile() { file = new SettingsFile(config); }

    @AfterEach
    void closeTheFile() { file.close(); }

    /** Everything that a restart does to the settings. */
    private RuntimeTunables restart() throws IOException {
        file.close();
        file = new SettingsFile(config);
        var live = new RuntimeTunables();
        new TunableSettings(live, store()).open();
        return live;
    }

    private RuntimeTunablesStore store() { return new RuntimeTunablesStore(world, new ObjectMapper()); }

    private static void change(RuntimeTunables live, TunableSettings settings, String name, String value)
            throws IOException {
        assertThat(live.applyChanges(Map.of(name, value), live.revision()).committed()).isTrue();
        settings.persist(live.revision(), live.snapshot());
    }

    @Test
    void aNewFileChangesNothing() throws IOException {
        var live = new RuntimeTunables();
        new TunableSettings(live, store()).open();

        assertThat(live.snapshot()).isEqualTo(new RuntimeTunables().snapshot());
        assertThat(ServerSettings.all()).allSatisfy(setting ->
                assertThat(setting.get()).as(setting.name()).isEqualTo(setting.defaultValue()));
    }

    @Test
    void aToggleIsSavedToo() throws IOException {
        ServerSettings.NATURAL_SPAWN_ENABLED.set(false);
        restart();
        assertThat(ServerSettings.NATURAL_SPAWN_ENABLED.get()).isFalse();
    }

    @Test
    void aChangeSurvivesThatTheGameReadsAnOlderFile() throws IOException {
        ServerSettings.NATURAL_SPAWN_ENABLED.set(false);
        file.edit(ServerSettings.NATURAL_SPAWN_ENABLED.name(), true);

        assertThat(ServerSettings.keepRecentChanges()).isTrue();
        assertThat(ServerSettings.NATURAL_SPAWN_ENABLED.get()).isFalse();
        ServerSettings.save();
        assertThat(file.read().<Boolean>get(ServerSettings.NATURAL_SPAWN_ENABLED.name())).isFalse();
        assertThat(ServerSettings.keepRecentChanges()).as("nothing is lost any more").isFalse();
    }

    @Test
    void whoEditsTheFileLaterWins() {
        ServerSettings.NATURAL_SPAWN_ENABLED.set(false);
        file.edit(ServerSettings.NATURAL_SPAWN_ENABLED.name(), true);

        assertThat(ServerSettings.keepRecentChanges(System.nanoTime() + 2 * ServerSettings.RECENT_NANOS)).isFalse();
        assertThat(ServerSettings.NATURAL_SPAWN_ENABLED.get()).isTrue();
    }

    @Test
    void settingsHaveTheirDefaultWhileNoWorldIsOpen() {
        ServerSettings.NATURAL_SPAWN_ENABLED.set(false);
        file.close();
        assertThat(ServerSettings.NATURAL_SPAWN_ENABLED.get()).isTrue();
    }

    @Test
    void numbersInTheFileCount() throws IOException {
        file.edit(BLOCKS, 64);
        var live = new RuntimeTunables();
        var settings = new TunableSettings(live, store());
        settings.open();
        assertThat(live.longValue(BLOCKS)).isEqualTo(64);

        // Somebody saves the file in an editor while the server runs.
        long before = live.revision();
        file.edit(BLOCKS, 128);
        settings.apply();
        assertThat(live.longValue(BLOCKS)).isEqualTo(128);
        assertThat(live.revision()).as("whoever keeps a copy looks again").isGreaterThan(before);
    }

    @Test
    void aChangeGoesIntoTheFileAndOutlivesARestart() throws IOException {
        var live = new RuntimeTunables();
        var settings = new TunableSettings(live, store());
        settings.open();
        change(live, settings, BLOCKS, "99");
        assertThat(file.read().getLong(BLOCKS)).isEqualTo(99);

        var restarted = restart();
        assertThat(restarted.longValue(BLOCKS)).isEqualTo(99);
    }

    @Test
    void whatAnOlderVersionSavedInTheWorldCountsUntilItIsChanged() throws IOException {
        var old = new RuntimeTunables();
        old.applyChanges(Map.of(BLOCKS, "1000", BOSS_BAR, "7"), 0);
        store().save(old.revision(), old.snapshot());
        file.edit(BLOCKS, 64);
        file.edit("dialogue.token.expiry.ticks", 900);

        var live = new RuntimeTunables();
        var settings = new TunableSettings(live, store());
        settings.open();
        assertThat(live.longValue(BLOCKS)).isEqualTo(1000);
        assertThat(live.longValue(BOSS_BAR)).isEqualTo(7);
        assertThat(live.longValue("dialogue.token.expiry.ticks")).as("the default in the old file is no choice")
                .isEqualTo(900);

        change(live, settings, BLOCKS, "512");
        assertThat(file.read().getLong(BLOCKS)).isEqualTo(512);
        assertThat(file.read().getLong(BOSS_BAR)).as("one world must not change the others").isEqualTo(2);

        var restarted = restart();
        assertThat(restarted.longValue(BLOCKS)).isEqualTo(512);
        assertThat(restarted.longValue(BOSS_BAR)).isEqualTo(7);
    }

    @Test
    void distancesInTheWrongOrderDoNotSpoilTheOtherNumbers() throws IOException {
        file.edit("sim.band.active", 300);
        file.edit(BLOCKS, 64);
        var live = new RuntimeTunables();
        new TunableSettings(live, store()).open();
        assertThat(live.longValue("sim.band.active")).isEqualTo(64);
        assertThat(live.longValue(BLOCKS)).isEqualTo(64);
    }

    @Test
    void onlyAllowedValuesAreTaken() {
        var blocks = ServerSettings.tunables().get(BLOCKS);
        assertThat(blocks.parse(" 16 ")).contains(16L);
        assertThat(blocks.parse("15")).isEmpty();
        assertThat(blocks.parse("many")).isEmpty();
        assertThat(ServerSettings.NATURAL_SPAWN_ENABLED.parse("false")).contains(false);
        assertThat(ServerSettings.NATURAL_SPAWN_ENABLED.parse("no")).isEmpty();
    }

    @Test
    void aListTakesIdsAndWholeMods() throws IOException {
        var blocked = ServerSettings.NATURAL_SPAWN_BLOCKED_DIMENSIONS;
        assertThat(blocked.covers("minecraft:the_nether")).isFalse();
        blocked.set(blocked.parse("[minecraft:the_nether, othermod:*]").orElseThrow());
        restart();
        assertThat(blocked.get()).containsExactly("minecraft:the_nether", "othermod:*");
        assertThat(blocked.covers("minecraft:the_nether")).isTrue();
        assertThat(blocked.covers("minecraft:overworld")).isFalse();
        assertThat(blocked.covers("othermod:moon")).isTrue();

        assertThat(blocked.parse(blocked.get().toString())).as("what the commands show can be typed").contains(blocked.get());
        assertThat(blocked.parse("[]")).contains(List.of());
        assertThat(blocked.parse("the nether")).isEmpty();
        assertThat(blocked.with("a:b")).endsWith("a:b").hasSize(3);
        assertThat(blocked.without("othermod:*")).containsExactly("minecraft:the_nether");
    }

    @Test
    void everySettingAndGroupHasAnEnglishName() throws IOException {
        var texts = new ObjectMapper().readTree(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile());
        var missing = new TreeSet<String>();
        for (var setting : ServerSettings.all()) {
            for (String name = setting.name(); ; name = name.substring(0, name.lastIndexOf('.'))) {
                if (!texts.has(ServerSettings.LANG + name)) missing.add(ServerSettings.LANG + name);
                if (!name.contains(".")) break;
            }
        }
        assertThat(missing).isEmpty();
    }

    /** If this fails, copy the rows it expects into the guide. */
    @Test
    void theGuideListsEverySetting() throws IOException {
        List<String> rows = ServerSettings.all().stream().map(setting -> "| `" + setting.name() + "` | "
                + (setting.defaultValue().equals("") ? "empty" : "`" + setting.defaultValue() + "`") + " | " + setting.allowed() + " | " + setting.about() + " |").toList();
        assertThat(Files.readAllLines(Path.of("docs/CONFIGURATION.md")).stream()
                .dropWhile(line -> !line.equals("## All settings")).filter(line -> line.startsWith("| `"))
                .toList()).containsExactlyElementsOf(rows);
    }
}

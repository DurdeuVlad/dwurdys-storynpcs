package com.storynpcs.config;

import com.electronwill.nightconfig.toml.TomlFormat;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.loading.FMLPaths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** No way that Forge 1.20.1 loses settings may work on a file of this mod. */
class SettingsTextTest {

    @TempDir Path folder;
    private Path path;
    private Path fromPack;
    private ForgeConfigSpec spec;
    private ForgeConfigSpec.IntValue blocks;
    private ForgeConfigSpec.BooleanValue enabled;
    private ForgeConfigSpec.ConfigValue<String> name;
    private SettingsText file;
    private long clock = System.currentTimeMillis() - 1_000_000;

    @BeforeEach
    void declare() {
        if (FMLPaths.GAMEDIR.get() == null) FMLPaths.loadAbsolutePaths(Path.of("build/test-game").toAbsolutePath());
        path = folder.resolve("world/serverconfig/test-server.toml");
        fromPack = folder.resolve("defaultconfigs/test-server.toml");
        var b = new ForgeConfigSpec.Builder();
        b.comment("Shops").push("shops");
        enabled = b.comment("On or off").define("enabled", true);
        name = b.define("name", "none");
        b.pop();
        blocks = b.comment("How many").defineInRange("blocks", 10, 1, 100);
        spec = b.build();
    }

    private void open() {
        file = SettingsText.open(path, fromPack, spec);
        spec.setConfig(file);
    }

    private void write(Path where, String text) throws IOException {
        Files.createDirectories(where.getParent());
        Files.writeString(where, text);
        Files.setLastModifiedTime(where, FileTime.fromMillis(clock += 5000));
    }

    private void lookTwice() {
        file.look();
        file.look();
    }

    private List<Path> backups() throws IOException {
        try (var files = Files.list(path.getParent())) {
            return files.filter(one -> one.toString().endsWith(".bak")).toList();
        }
    }

    private void assertSettings(int blocks, boolean enabled, String name) throws IOException {
        assertThat(this.blocks.get()).isEqualTo(blocks);
        assertThat(this.enabled.get()).isEqualTo(enabled);
        assertThat(this.name.get()).isEqualTo(name);
        var onDisk = TomlFormat.instance().createParser().parse(Files.readString(path));
        assertThat(onDisk.getInt("blocks")).isEqualTo(blocks);
        assertThat(onDisk.<Boolean>get("shops.enabled")).isEqualTo(enabled);
        assertThat(onDisk.<String>get("shops.name")).isEqualTo(name);
    }

    @Test
    void aNewWorldGetsTheFileOfTheModpack() throws IOException {
        write(fromPack, "blocks = 70\n[shops]\nenabled = false\n");
        open();
        assertSettings(70, false, "none");
        assertThat(Files.readString(path)).contains("#On or off").contains("#Shops");
    }

    @Test
    void anUpdateAddsSettingsAndKeepsTheOthers() throws IOException {
        write(path, "blocks = 70\ngone = 1\n[shops]\nname = \"Mira\"\n");
        open();
        assertSettings(70, true, "Mira");
        assertThat(Files.readString(path)).doesNotContain("gone");
        assertThat(Files.readString(path).lines().filter(line -> line.contains(" = ") || line.startsWith("["))
                .map(String::strip)).containsExactly("blocks = 70", "[shops]", "name = \"Mira\"", "enabled = true");
    }

    @Test
    void anEditCountsWhenItIsComplete() throws IOException {
        open();
        write(path, "");
        file.look();
        write(path, "blocks = 70\n[shops]\nenabled = false\n");
        file.look();
        assertThat(blocks.get()).as("whoever writes it may not be done").isEqualTo(10);
        assertThat(file.takeChanged()).isFalse();
        file.look();
        assertSettings(70, false, "none");
        assertThat(file.takeChanged()).isTrue();
        assertThat(file.takeChanged()).isFalse();
    }

    @Test
    void anImpossibleValueGoesBackToItsDefaultAndTheOthersStay() throws IOException {
        open();
        write(path, "blocks = 70\n[shops]\nenabled = \"maybe\"\nname = \"Mira\"\n");
        lookTwice();
        assertSettings(70, true, "Mira");
    }

    @Test
    void anEmptiedFileGetsTheSettingsInUseAgain() throws IOException {
        for (String nothing : List.of("", "# only this\n")) {
            open();
            blocks.set(70);
            enabled.set(false);
            file.save();
            write(path, nothing);
            for (int i = 0; i < 5; i++) file.look();
            assertSettings(70, false, "none");
        }
    }

    @Test
    @DisplayName("A typing mistake changes nothing, and the text of the owner is not lost")
    void anUnreadableFile() throws IOException {
        open();
        blocks.set(70);
        file.save();
        write(path, "blocks = 7 0 [[\n");
        lookTwice();
        assertThat(blocks.get()).isEqualTo(70);
        assertThat(Files.readString(path)).as("still there to be mended").contains("7 0 [[");

        file.save();
        assertSettings(70, true, "none");
        assertThat(backups()).hasSize(1);
        assertThat(Files.readString(backups().get(0))).contains("7 0 [[");
    }

    @Test
    void anUnreadableFileAtTheStartIsKeptAsACopy() throws IOException {
        write(fromPack, "blocks = 70\n");
        write(path, "blocks = = 5\n");
        open();
        assertSettings(70, true, "none");
        assertThat(backups()).hasSize(1);
    }

    @Test
    void aMarkOfWindowsEditorsIsNoMistake() throws IOException {
        write(path, "\uFEFFblocks = 70\r\n");
        open();
        assertSettings(70, true, "none");
    }

    @Test
    void aCommandDoesNotUndoAnEditFromTheSameSecond() throws IOException {
        open();
        write(path, "blocks = 70\n");
        file.refresh();
        enabled.set(false);
        file.save();
        assertSettings(70, false, "none");
    }

    @Test
    @DisplayName("Whoever reads the file or a setting while commands change it finds a complete one")
    void nothingIsEverHalfThere() throws Exception {
        write(path, "blocks = 70\n[shops]\nenabled = false\nname = \"Mira\"\n");
        open();
        var done = new AtomicBoolean();
        var wrong = new AtomicInteger();
        var reader = new Thread(() -> {
            while (!done.get()) {
                try {
                    var seen = TomlFormat.instance().createParser().parse(Files.readString(path));
                    if (!"Mira".equals(seen.get("shops.name")) || !"Mira".equals(file.get("shops.name"))) wrong.incrementAndGet();
                } catch (IOException | RuntimeException e) {
                    wrong.incrementAndGet();
                }
            }
        });
        reader.start();
        for (int i = 0; i < 400; i++) {
            blocks.set(1 + i % 100);
            file.save();
        }
        done.set(true);
        reader.join();
        assertThat(wrong).hasValue(0);
    }
}

package com.storynpcs.domain.skin;

import com.storynpcs.domain.common.NamespacedId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class SkinStoreTest {

    @TempDir
    Path definitions;

    private static byte[] skin(int color) {
        int[] pixels = new int[64 * 64];
        Arrays.fill(pixels, color);
        return SkinPng.encode(64, pixels);
    }

    private Path file(String name) throws IOException {
        Path file = definitions.resolve("skins").resolve(name);
        Files.createDirectories(file.getParent());
        return file;
    }

    @Test
    void savedSkinsAreThereAfterARestart() throws IOException {
        NamespacedId id = NamespacedId.of("town:guards/anna");
        new SkinStore(definitions).write(id, skin(0xFF112233));
        SkinStore reopened = new SkinStore(definitions);
        assertThat(reopened.ids()).containsExactly(id);
        assertThat(reopened.read(id)).hasValueSatisfying(file -> assertThat(file).isEqualTo(skin(0xFF112233)));
        assertThat(definitions.resolve("skins/town/guards")).isDirectoryContaining("glob:**anna.png")
                .isDirectoryNotContaining("glob:**.tmp");
    }

    @Test
    void filesPutThereByHandGetASimpleName() throws IOException {
        Files.write(file("Old Guard.png"), skin(1));
        Files.write(file("50% off.png"), skin(1));
        Files.writeString(file("notes.txt"), "not a skin");
        assertThat(new SkinStore(definitions).ids()).containsExactly(NamespacedId.of("storynpcs:old_guard"));
    }

    @Test
    void aPaintedSkinWinsOverALooseFileOfTheSameName() throws IOException {
        Files.write(file("guard.png"), skin(1));
        SkinStore store = new SkinStore(definitions);
        store.write(NamespacedId.of("storynpcs:guard"), skin(2));
        store.refresh();
        assertThat(store.read(NamespacedId.of("storynpcs:guard")).orElseThrow()).isEqualTo(skin(2));
    }

    @Test
    void lookingAgainNamesWhatChanged() throws IOException {
        Files.write(file("a.png"), skin(1));
        Files.write(file("b.png"), skin(1));
        SkinStore store = new SkinStore(definitions);
        assertThat(store.refresh()).isEmpty();
        Files.delete(file("a.png"));
        Files.write(file("c.png"), skin(1));
        assertThat(store.refresh()).containsExactlyInAnyOrder(
                NamespacedId.of("storynpcs:a"), NamespacedId.of("storynpcs:c"));
        assertThat(store.read(NamespacedId.of("storynpcs:a"))).isEmpty();
    }

    @Test
    void neverWritesOutsideItsFolder() {
        SkinStore store = new SkinStore(definitions);
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                store.write(NamespacedId.of("storynpcs", "../../../level"), skin(1))).isInstanceOf(IOException.class);
        assertThat(store.read(NamespacedId.of("storynpcs", "../npcs/guard"))).isEmpty();
    }

    @Test
    void doesNotSendAPictureThatIsNoSkin() throws IOException {
        Files.write(file("broken.png"), new byte[100]);
        assertThat(new SkinStore(definitions).read(NamespacedId.of("storynpcs:broken"))).isEmpty();
    }
}

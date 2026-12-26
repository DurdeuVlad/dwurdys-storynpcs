package com.storynpcs.history;

import com.storynpcs.history.FileHistory.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class FileHistoryTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-26T15:59:00.123Z"), ZoneOffset.UTC);

    @TempDir Path world;
    private Path definitions;
    private Path miller;
    private FileHistory history;

    @BeforeEach
    void setUp() throws IOException {
        definitions = world.resolve("definitions");
        miller = definitions.resolve("npcs/miller.yaml");
        Files.createDirectories(miller.getParent());
        history = open();
    }

    private FileHistory open() { return new FileHistory(world.resolve("history"), definitions, CLOCK); }

    private void save(String content, String who) throws IOException {
        try (var by = history.by(who)) {
            history.before(miller);
            Files.writeString(miller, content);
            history.after(miller, false);
        }
    }

    private List<Kind> kinds() {
        return history.entry("npcs/miller.yaml").orElseThrow().versions().stream().map(FileHistory.Version::kind).toList();
    }

    private String read(int number) throws IOException { return new String(history.read("npcs/miller.yaml", number)); }

    @Test
    @DisplayName("The first save also keeps what was there before it")
    void keepsWhatWasThere() throws IOException {
        Files.writeString(miller, "one");
        save("two", "Vlad");
        assertEquals(List.of(Kind.SAVED, Kind.FOUND), kinds());
        assertEquals("one", read(1));
        assertEquals("two", read(2));
        assertEquals("Vlad", history.entry("npcs/miller.yaml").orElseThrow().newest().author());
        assertTrue(Files.exists(world.resolve("history/npcs/miller.yaml/000002_2026-12-26T15-59-00.123Z_saved_Vlad.yaml")));
    }

    @Test
    @DisplayName("Saving without a change adds nothing")
    void sameContentIsOneVersion() throws IOException {
        save("one", "Vlad");
        save("one", "Vlad");
        assertEquals(List.of(Kind.SAVED), kinds());
    }

    @Test
    @DisplayName("20 versions to go back to stay beside the one in use")
    void keepsTheLastTwenty() throws IOException {
        for (int i = 1; i <= 50; i++) save("version " + i, "Vlad");
        var versions = history.entry("npcs/miller.yaml").orElseThrow().versions();
        assertEquals(21, versions.size());
        assertEquals("version 50", read(versions.get(0).number()));
        assertEquals("version 30", read(versions.get(20).number()));
        try (Stream<Path> files = Files.list(world.resolve("history/npcs/miller.yaml"))) {
            assertEquals(21, files.count());
        }
        history = open();
        assertEquals(versions, history.entry("npcs/miller.yaml").orElseThrow().versions(), "the same after a restart");
    }

    @Test
    @DisplayName("A change made by hand is seen at the next load, and before the next save")
    void seesChangesByHand() throws IOException {
        save("one", "Vlad");
        Files.writeString(miller, "by hand");
        history.found(List.of(miller));
        assertEquals(List.of(Kind.BY_HAND, Kind.SAVED), kinds());
        Files.writeString(miller, "by hand again");
        save("two", "Ana");
        assertEquals(List.of(Kind.SAVED, Kind.BY_HAND, Kind.BY_HAND, Kind.SAVED), kinds());
        assertEquals("by hand again", read(3));
    }

    @Test
    @DisplayName("A deleted file keeps its versions, also when it was deleted by hand or made again")
    void deletedFilesStay() throws IOException {
        save("one", "Vlad");
        Files.delete(miller);
        history.found(List.of());
        history.found(List.of());
        assertEquals(List.of(Kind.DELETED, Kind.SAVED), kinds());
        assertTrue(history.entry("npcs/miller.yaml").orElseThrow().isDeleted());
        assertThrows(IOException.class, () -> history.read("npcs/miller.yaml", 2), "a deletion is nothing to go back to");
        history = open();
        assertEquals("one", read(1));
        save("one", "Ana");
        assertEquals(List.of(Kind.SAVED, Kind.DELETED, Kind.SAVED), kinds());
    }

    @Test
    @DisplayName("Deletions neither push out versions nor stay behind them")
    void deletionsAreNotCounted() throws IOException {
        for (int i = 1; i <= 30; i++) {
            save("version " + i, "Vlad");
            history.before(miller);
            Files.delete(miller);
            history.deleted(miller);
        }
        assertEquals(21, kinds().stream().filter(kind -> kind == Kind.SAVED).count());
        assertEquals(21, kinds().stream().filter(kind -> kind == Kind.DELETED).count());
    }

    @Test
    @DisplayName("What the mod makes for itself leaves nothing behind")
    void ownFilesAreForgotten() throws IOException {
        save("copy of a template", FileHistory.THE_MOD);
        assertEquals("", history.entry("npcs/miller.yaml").orElseThrow().newest().author());
        try (var by = history.by(FileHistory.THE_MOD)) {
            Files.delete(miller);
            history.deleted(miller);
        }
        assertEquals(List.of(), history.entries());
        assertFalse(Files.exists(world.resolve("history/npcs/miller.yaml")));
    }

    @Test
    @DisplayName("The server decides how many versions are kept, also of files that nobody saves any more")
    void keepsAsManyAsTheServerWants() throws IOException {
        int[] wanted = {3};
        history.keeping(() -> wanted[0]);
        for (int i = 1; i <= 10; i++) save("text " + i, "Vlad");
        assertEquals(4, kinds().size(), "the one in use and three before it");
        wanted[0] = 30;
        for (int i = 11; i <= 40; i++) save("text " + i, "Vlad");
        assertEquals(31, kinds().size());
        wanted[0] = 0;
        history.found(List.of(miller));
        assertEquals(List.of(Kind.SAVED), kinds());
        assertEquals("text 40", read(40));
    }

    @Test
    @DisplayName("Of files deleted long ago the last 500 are kept, of the others all")
    void deletedFilesDoNotPileUp() throws IOException {
        for (int i = 0; i < FileHistory.KEEP_DELETED + 5; i++) {
            Path file = definitions.resolve("npcs/n" + i + ".yaml");
            Files.writeString(file, "x");
            history.before(file);
            Files.delete(file);
        }
        save("one", "Vlad");
        history.found(List.of(miller));
        assertEquals(FileHistory.KEEP_DELETED + 6, history.entries().size(), "a whole folder can be brought back");
        history = new FileHistory(world.resolve("history"), definitions,
                Clock.offset(CLOCK, FileHistory.KEEP_DELETED_FOR.plusDays(1)));
        history.found(List.of(miller));
        assertEquals(FileHistory.KEEP_DELETED + 1, history.entries().size());
        assertTrue(history.entry("npcs/miller.yaml").isPresent());
    }

    @Test
    @DisplayName("Names never lead out of the folders, and other folders have their own names")
    void namesAreSafe() throws IOException {
        for (String bad : List.of("../secret.yaml", "npcs/../../x.yaml", "", "buildings/../../x.schem")) {
            assertThrows(IllegalArgumentException.class, () -> open().with("buildings", world.resolve("plans")).pathOf(bad), bad);
        }
        Path plan = world.resolve("plans/mill.schem");
        Files.createDirectories(plan.getParent());
        Files.writeString(plan, "mill");
        history.with("buildings", world.resolve("plans")).before(plan);
        assertEquals("buildings/mill.schem", history.entries().get(0).file());
        assertEquals(plan.toAbsolutePath(), history.pathOf("buildings/mill.schem"));
        Files.delete(plan);
        history.found(List.of());
        assertFalse(history.entries().get(0).isDeleted(), "another world may have taken it away");
        assertTrue(history.nameOf(world.resolve("elsewhere.yaml")).isEmpty());
    }

    @Test
    @DisplayName("Odd player names and files of somebody else in the folder do no harm")
    void oddNames() throws IOException {
        save("one", ".Bedrock_Player x/..");
        assertEquals("-Bedrock_Player-x---", history.entry("npcs/miller.yaml").orElseThrow().newest().author());
        Files.writeString(world.resolve("history/npcs/miller.yaml/notes.txt"), "mine");
        history = open();
        assertEquals("-Bedrock_Player-x---", history.entry("npcs/miller.yaml").orElseThrow().newest().author());
        assertEquals(1, kinds().size());
    }

    @Test
    @DisplayName("A history that cannot be written does not stop a save")
    void unwritableHistory() throws IOException {
        Files.writeString(world.resolve("history"), "in the way");
        history = open();
        save("one", "Vlad");
        assertEquals("one", Files.readString(miller));
        assertEquals(List.of(), history.entries());
    }
}

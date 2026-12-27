package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.history.FileHistory;
import com.storynpcs.history.FileHistory.Kind;
import com.storynpcs.history.TextChanges;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.service.FileRestorer.Difference;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FileRestorerTest {

    private static final NamespacedId MILLER = NamespacedId.of("storynpcs:miller");
    private static final String FILE = "npcs/miller.yaml";
    private static final String BY_HAND = """
            # Written by hand, and proud of it.
            id: "storynpcs:miller"
            display:
              name: "Old Miller"   # do not rename
            """;

    /** One small file of each kind, and a word in it that is changed. */
    private static final Map<String, String> EVERY_KIND = new LinkedHashMap<>();
    static {
        EVERY_KIND.put("npcs", "display:\n  name: Before\n");
        EVERY_KIND.put("dialogues", "title: Before\nentryNodeId: start\nnodes:\n  start:\n    id: start\n    text: Hello\n");
        EVERY_KIND.put("factions", "name: Before\ndefaultPoints: 1000\nhostileThreshold: 500\nfriendlyThreshold: 1500\n");
        EVERY_KIND.put("quests", "title: Before\nobjectives:\n  - {id: wood, type: CUSTOM, target: wood, requiredCount: 1}\n");
        EVERY_KIND.put("transports", "name: Before\ndimensionId: minecraft:overworld\nx: 1\ny: 64\nz: 1\n");
        EVERY_KIND.put("templates", "definition:\n  id: storynpcs:made\n  display:\n    name: Before\n");
        EVERY_KIND.put("spawners", "templateId: storynpcs:before\n");
        EVERY_KIND.put("worldtools", "family: banner\nblockId: minecraft:white_banner\nmaxBlocksPerActivation: 1\n");
        EVERY_KIND.put("recipes", "groupId: storynpcs:carpentry\ngrid: [minecraft:stick, '', '', '', '', '', '', '', '']\noutputItemId: minecraft:torch\noutputCount: 1\nname: Before\n");
        EVERY_KIND.put("scripts", "source: |\n  // Before\n  function init(event) {}\n");
        EVERY_KIND.put("scenes", "name: Before\nparticipantTemplateIds: [storynpcs:before]\n");
        EVERY_KIND.put("transforms", "targetTemplateId: storynpcs:made\n");
        EVERY_KIND.put("regions", "name: Before\nwholeDimension: true\n");
        EVERY_KIND.put("titles", "name: Before\n");
        EVERY_KIND.put("boards", "name: Before\n");
        EVERY_KIND.put("events", "name: Before\nplace: {nearPlayer: true}\nstages:\n  - {enemies: [{id: minecraft:zombie}]}\n");
        EVERY_KIND.put("dungeons", "name: Before\ndifficulties:\n  - {key: normal}\n");
        EVERY_KIND.put("sites", "name: Before\narea: {x1: 0, y1: 0, z1: 0, x2: 3, y2: 3, z2: 3}\n");
        EVERY_KIND.put("naturalspawns", "templateId: storynpcs:before\ndimensionId: minecraft:overworld\n");
        EVERY_KIND.put("guilayouts", "root: {name: root, type: panel, width: 100, height: 50}\n");
        EVERY_KIND.put("presets", "modelRef: minecraft:zombie\ndisplayName: Before\n");
        EVERY_KIND.put("animations", "name: Before\nposes:\n  - {ticks: 10}\n");
    }

    @TempDir Path world;
    private Path definitions;
    private DefinitionRegistry registry;
    private YamlDefinitionLoader loader;
    private FileHistory history;
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp() throws IOException {
        definitions = world.resolve("definitions");
        write(FILE, BY_HAND);
        start();
    }

    /** As when a server starts. */
    private ValidationResult start() throws IOException {
        registry = new DefinitionRegistry();
        loader = new YamlDefinitionLoader(registry);
        history = new FileHistory(world.resolve("history"), definitions);
        loader.getDefinitionWriteCoordinator().setHistory(history);
        service = new StoryNpcsApplicationService(registry,
                new ProgressionRepository(world.resolve("progression")), new EventPublisher());
        service.setLoader(loader);
        ValidationResult result = loader.loadDirectory(definitions);
        history.found(loader.filesSeen());
        return result;
    }

    private Path write(String file, String text) throws IOException {
        Path path = definitions.resolve(file);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, text);
    }

    private void rename(String name) {
        assertFalse(service.mutateNpc(MILLER, npc -> npc.getDisplay().setName(name)).hasErrors());
    }

    private String name() { return registry.getNpc(MILLER).orElseThrow().getDisplay().getName(); }

    private ValidationResult restore(String file, int number) {
        return service.restoreFile(file, number, "console", 2).result();
    }

    private static MutationRequest delete(StoryNpcsApplicationService service, String kind, NamespacedId id, String actor) {
        return new MutationRequest(kind + ".delete", actor, kind + ".delete", id, service.currentRevision(kind, id),
                UUID.randomUUID(), 2);
    }

    @Test
    @DisplayName("A bad edit is undone to the letter, and the undoing can be undone")
    void undoesAnEdit() throws IOException {
        rename("Oops");
        assertFalse(Files.readString(definitions.resolve(FILE)).contains("proud"));
        long revision = service.currentRevision("npc", MILLER);

        assertFalse(restore(FILE, 1).hasErrors());
        assertEquals("Old Miller", name(), "the running world has it");
        assertEquals(BY_HAND, Files.readString(definitions.resolve(FILE)), "comments are back too");
        assertNotEquals(revision, service.currentRevision("npc", MILLER), "an open editor must not overwrite it");
        var versions = history.entry(FILE).orElseThrow().versions();
        assertEquals(List.of(Kind.RESTORED, Kind.SAVED, Kind.FOUND), versions.stream().map(FileHistory.Version::kind).toList());
        assertEquals("Server", versions.get(0).author());

        assertFalse(restore(FILE, 2).hasErrors());
        assertEquals("Oops", name());
        assertEquals("RESTORE_IN_USE", restore(FILE, 2).getErrors().get(0).code());
        assertTrue(start().isValid(), "and the next start reads it");
        assertEquals("Oops", name());
    }

    @Test
    @DisplayName("A deleted file comes back to the folder it was in")
    void bringsBackDeleted() throws IOException {
        Files.delete(definitions.resolve(FILE));
        write("npcs/village/mill/miller.yaml", BY_HAND);
        start();
        String file = "npcs/village/mill/miller.yaml";
        assertTrue(service.deleteNpc(delete(service, "npc", MILLER, "console")).applied());
        assertFalse(Files.exists(definitions.resolve(file)));
        assertTrue(history.entry(file).orElseThrow().isDeleted());
        start();
        assertTrue(registry.getNpc(MILLER).isEmpty());

        assertFalse(restore(file, 1).hasErrors());
        assertEquals("Old Miller", name());
        assertEquals(BY_HAND, Files.readString(definitions.resolve(file)));
        rename("Miller");
        assertFalse(Files.exists(definitions.resolve(FILE)), "the next edit goes to the same file");
    }

    @Test
    @DisplayName("A file that was broken by hand can be put right, also after a restart, and whatever else is broken")
    void repairsABrokenFile() throws IOException {
        write("npcs/other.yaml", "id: [");
        write(FILE, "id: \"storynpcs:miller\ndisplay: {");
        assertTrue(start().hasErrors());
        assertTrue(registry.getNpc(MILLER).isEmpty());
        var broken = service.compareFile(FILE, 2);
        assertNotNull(broken.problem(), "the broken one says why it cannot be used");
        assertFalse(broken.problem().contains("\n") || broken.problem().contains("^"), broken.problem());
        assertEquals("RESTORE_IN_USE", restore(FILE, 2).getErrors().get(0).code());

        assertFalse(restore(FILE, 1).hasErrors());
        assertEquals("Old Miller", name());
        assertEquals("RESTORE_UNREADABLE", restore(FILE, 2).getErrors().get(0).code());
        assertEquals("Old Miller", name());
    }

    @Test
    @DisplayName("A file that an old text editor saved with other letters can be put right")
    void repairsAnotherEncoding() throws IOException {
        Files.write(definitions.resolve(FILE), BY_HAND.replace("Old", "\u00c4lter")
                .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        assertTrue(start().hasErrors());
        assertDoesNotThrow(() -> service.compareFile(FILE, 1));
        ValidationResult result = restore(FILE, 1);
        assertFalse(result.hasErrors(), result.formatReport());
        assertEquals("Old Miller", name());
    }

    @Test
    @DisplayName("A definition that has moved to another file is changed there and not made twice")
    void followsAMovedDefinition() throws IOException {
        rename("Oops");
        Files.createDirectories(definitions.resolve("npcs/village"));
        Files.move(definitions.resolve(FILE), definitions.resolve("npcs/village/miller.yaml"));
        assertTrue(start().isValid());
        assertFalse(restore(FILE, 1).hasErrors());
        assertEquals("Old Miller", name());
        assertFalse(Files.exists(definitions.resolve(FILE)));
        assertEquals(BY_HAND, Files.readString(definitions.resolve("npcs/village/miller.yaml")));
    }

    @Test
    @DisplayName("What would break the world stays away")
    void refusesWhatNoLongerFits() throws IOException {
        write("factions/guild.yaml", "id: storynpcs:guild\nname: Guild\n");
        write(FILE, BY_HAND + "factionId: storynpcs:guild\n");
        assertTrue(start().isValid());
        assertFalse(service.mutateNpc(MILLER, npc -> npc.setFactionId(null)).hasErrors());
        assertTrue(service.deleteFaction(delete(service, "faction", NamespacedId.of("storynpcs:guild"), "console")).applied());
        int withFaction = history.entry(FILE).orElseThrow().versions().get(1).number();
        String before = Files.readString(definitions.resolve(FILE));
        ValidationResult refused = restore(FILE, withFaction);
        assertTrue(refused.hasErrors());
        assertTrue(refused.getErrors().get(0).message().contains("storynpcs:guild"), "it says what is missing: "
                + refused.formatReport());
        assertEquals(before, Files.readString(definitions.resolve(FILE)));
        assertFalse(restore("factions/guild.yaml", 1).hasErrors());
        assertFalse(restore(FILE, withFaction).hasErrors(), "it fits once the faction is back");
    }

    @Test
    @DisplayName("A file that has got another id by hand is not overwritten behind its back")
    void refusesAnotherId() throws IOException {
        write(FILE, BY_HAND.replace(":miller", ":milller"));
        assertTrue(start().isValid());
        var error = restore(FILE, 1).getErrors().get(0);
        assertEquals("RESTORE_OTHER_ID", error.code());
        assertTrue(error.message().contains("Delete storynpcs:milller first"), error.message());
        assertTrue(service.deleteNpc(delete(service, "npc", NamespacedId.of("storynpcs:milller"), "console")).applied());
        assertFalse(restore(FILE, 1).hasErrors());
        assertEquals("Old Miller", name());
    }

    @Test
    @DisplayName("A skin that was painted over comes back")
    void restoresASkin() throws IOException {
        var store = new com.storynpcs.domain.skin.SkinStore(definitions, history);
        store.refresh();
        var id = NamespacedId.of("storynpcs:textures/entity/mine.png");
        byte[] first = picture(1), second = picture(2);
        store.write(id, first);
        store.write(id, second);
        String file = history.entries().stream().map(FileHistory.Entry::file)
                .filter(name -> name.startsWith("skins/")).findFirst().orElseThrow();
        assertEquals(Difference.NOT_TEXT, service.compareFile(file, 1).difference());
        assertEquals("RESTORE_DENIED", service.restoreFile(file, 1, "player:" + UUID.randomUUID(), 0)
                .result().getErrors().get(0).code());
        assertFalse(restore(file, 1).hasErrors());
        store.refresh();
        assertArrayEquals(first, store.read(id).orElseThrow());
    }

    private static byte[] picture(int color) throws IOException {
        var image = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        image.setRGB(8, 8, 0xFF000000 | color);
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Test
    @DisplayName("The comparison shows only what means something")
    void compares() throws IOException {
        rename("Oops");
        var found = service.compareFile(FILE, 1);
        assertEquals(Difference.LINES, found.difference());
        assertNull(found.problem());
        var changes = found.lines().stream().filter(line -> line.kind() == TextChanges.Kind.COMES
                || line.kind() == TextChanges.Kind.GOES).map(line -> line.text().trim()).toList();
        assertEquals(List.of("name: \"Oops\"", "name: \"Old Miller\""), changes,
                "not the whole file, although the editor wrote it anew");
        assertEquals(Difference.NONE, service.compareFile(FILE, 2).difference());
        rename("Old Miller");
        assertEquals(Difference.ONLY_WRITTEN_DIFFERENTLY, service.compareFile(FILE, 1).difference());
        assertThrows(IOException.class, () -> service.compareFile(FILE, 99));
        assertTrue(restore(FILE, 99).hasErrors());
        assertTrue(restore("../../secret.yaml", 1).hasErrors());
    }

    @Test
    @DisplayName("Only operators may restore")
    void needsPermission() throws IOException {
        rename("Oops");
        assertTrue(service.restoreFile(FILE, 1, "player:" + UUID.randomUUID(), 0).result().hasErrors());
        assertEquals("Oops", name());
    }

    @Test
    @DisplayName("Copies that the mod makes from templates leave no deleted files behind")
    void ownCopiesAreForgotten() {
        assertTrue(service.deleteNpc(delete(service, "npc", MILLER, "system")).applied());
        assertEquals(List.of(), history.entries());
    }

    @Test
    @DisplayName("Every kind of definition comes back after it was deleted by hand")
    void everyKind() throws IOException {
        for (var kind : EVERY_KIND.entrySet()) {
            write(kind.getKey() + "/thing.yaml", "id: storynpcs:thing\n" + kind.getValue());
        }
        write("npcs/before.yaml", "id: storynpcs:before\n");
        ValidationResult loaded = start();
        assertTrue(loaded.isValid(), loaded.formatReport());
        for (String kind : EVERY_KIND.keySet()) Files.delete(definitions.resolve(kind + "/thing.yaml"));
        start();
        for (var kind : EVERY_KIND.entrySet()) {
            String file = kind.getKey() + "/thing.yaml";
            ValidationResult result = restore(file, 1);
            assertFalse(result.hasErrors(), () -> file + ": " + result.formatReport());
            assertEquals("id: storynpcs:thing\n" + kind.getValue(), Files.readString(definitions.resolve(file)));
            assertEquals(1, loader.getDefinitionFiles(kind.getKey(), NamespacedId.of("storynpcs:thing")).size(), file);
        }
        ValidationResult again = start();
        assertTrue(again.isValid(), again.formatReport());
    }
}

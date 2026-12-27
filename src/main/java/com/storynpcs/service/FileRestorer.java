package com.storynpcs.service;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.schematic.SchematicReader;
import com.storynpcs.domain.schematic.SchematicWriter;
import com.storynpcs.domain.skin.SkinPng;
import com.storynpcs.history.FileHistory;
import com.storynpcs.history.TextChanges;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.yaml.YamlDefinitionWriter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Brings back an earlier version of a file. A definition goes through the same checks as a save
 * from an editor, so nothing that would break the running world comes back.
 */
public final class FileRestorer {

    /** Where the buildings that were saved in the game are found in the history. */
    public static final String BUILDINGS = "buildings";
    private static final String SKINS = "skins/";

    /** What a version is compared with the file in use. */
    public enum Difference {
        /** The lines say what restoring does. */
        LINES,
        /** The two mean the same: comments or the order of the lines differ. */
        ONLY_WRITTEN_DIFFERENTLY,
        /** A picture or a building, which has no lines to show. */
        NOT_TEXT,
        /** This is what is in use. */
        NONE
    }

    /** @param problem why this version cannot be used, or null */
    public record Comparison(Difference difference, List<TextChanges.Line> lines, String problem) {}

    /** What was brought back. The type is a folder of the definitions; the id is null for a building or skin. */
    public record Restored(ValidationResult result, String type, NamespacedId id) {
        static Restored refused(String code, String why) {
            ValidationResult result = ValidationResult.valid();
            result.addError(code, why);
            return new Restored(result, "", null);
        }
    }

    private record Read(YamlDefinitionLoader.Single found, Object definition, String problem) {}

    private final StoryNpcsApplicationService service;
    private final YamlDefinitionLoader loader;
    private final FileHistory history;

    FileRestorer(StoryNpcsApplicationService service, YamlDefinitionLoader loader, FileHistory history) {
        this.service = service;
        this.loader = loader;
        this.history = history;
    }

    /** Compares the file in use with an earlier version. */
    public Comparison compare(String file, int number) throws IOException {
        Path path = history.pathOf(file);
        byte[] now = Files.isRegularFile(path) ? Files.readAllBytes(path) : null;
        byte[] earlier = history.read(file, number);
        boolean same = now != null && java.util.Arrays.equals(now, earlier);
        if (!isDefinition(file)) {
            return new Comparison(same ? Difference.NONE : Difference.NOT_TEXT, List.of(), problemOf(file, earlier));
        }
        String nowText = now == null ? "" : new String(now, StandardCharsets.UTF_8);
        String earlierText = new String(earlier, StandardCharsets.UTF_8);
        Read earlierRead = read(path, earlierText);
        if (same) return new Comparison(Difference.NONE, List.of(), earlierRead.problem());
        Read nowRead = now == null ? null : read(path, nowText);
        if (nowRead != null && nowRead.definition() != null && earlierRead.definition() != null) {
            // Written the same way, so that only what means something counts as different.
            var writer = new YamlDefinitionWriter();
            nowText = writer.asText(nowRead.found().type(), nowRead.definition());
            earlierText = writer.asText(earlierRead.found().type(), earlierRead.definition());
            if (nowText.equals(earlierText)) {
                return new Comparison(Difference.ONLY_WRITTEN_DIFFERENTLY, List.of(), null);
            }
        }
        return new Comparison(Difference.LINES, TextChanges.between(nowText, earlierText), earlierRead.problem());
    }

    /** Puts an earlier version back in use. The one it replaces stays in the history. */
    Restored restore(String file, int number, String actorType, int permissionLevel) {
        try {
            Path path = history.pathOf(file);
            byte[] content = history.read(file, number);
            if (Files.isRegularFile(path) && java.util.Arrays.equals(Files.readAllBytes(path), content)) {
                return Restored.refused("RESTORE_IN_USE", "This version is already in use.");
            }
            if (!isDefinition(file)) {
                return permissionLevel < 2 ? Restored.refused("RESTORE_DENIED", "Only operators may restore files.")
                        : restorePicture(file, path, content, actorType);
            }
            Read read = read(path, new String(content, StandardCharsets.UTF_8));
            if (read.problem() != null) return Restored.refused("RESTORE_UNREADABLE", read.problem());
            NamespacedId id = read.found().id();
            Read now = Files.isRegularFile(path)
                    ? read(path, new String(Files.readAllBytes(path), StandardCharsets.UTF_8)) : null;
            if (now != null && now.found() != null && !now.found().id().equals(id)) {
                return Restored.refused("RESTORE_OTHER_ID", "The file holds " + now.found().id() + " now, not " + id
                        + ". Delete " + now.found().id() + " first.");
            }
            var result = loader.getDefinitionWriteCoordinator().writingEarlierFile(path, content,
                    () -> save(read.found().type(), id, read.definition(), actorType, permissionLevel));
            return new Restored(result.diagnostics(), read.found().type(), id);
        } catch (IOException | IllegalArgumentException | NoSuchElementException e) {
            return Restored.refused("RESTORE_FAILED", String.valueOf(e.getMessage()));
        }
    }

    /** Skins and buildings are not definitions: nothing refers to what is inside of them. */
    private Restored restorePicture(String file, Path path, byte[] content, String actorType) throws IOException {
        String problem = problemOf(file, content);
        if (problem != null) return Restored.refused("RESTORE_UNREADABLE", problem);
        try (var who = history.by(service.nameOfActor(actorType))) {
            history.before(path);
            SchematicWriter.write(path, content);
            history.after(path, true);
        }
        return new Restored(ValidationResult.valid(), file.substring(0, file.indexOf('/')), null);
    }

    private static boolean isDefinition(String file) {
        return !file.startsWith(BUILDINGS + "/") && !file.startsWith(SKINS);
    }

    private static String problemOf(String file, byte[] content) {
        if (file.startsWith(SKINS)) return SkinPng.problem(content).orElse(null);
        try {
            SchematicReader.read(file, content);
            return null;
        } catch (Exception unreadable) {
            return String.valueOf(unreadable.getMessage());
        }
    }

    private Read read(Path path, String text) {
        var registry = new DefinitionRegistry();
        ValidationResult result = ValidationResult.valid();
        Path root = loader.getLastLoadedRootPath().toAbsolutePath().normalize();
        var found = new YamlDefinitionLoader(registry).loadSingle(text, path, root, result);
        if (found == null) {
            var errors = result.getErrors();
            return new Read(null, null, errors.isEmpty() ? "It holds no definition."
                    : (errors.get(0).line() > 0 ? "line " + errors.get(0).line() + ": " : "")
                            + inOneLine(errors.get(0).message()));
        }
        return new Read(found, find(registry, found.type(), found.id()).orElseThrow(), null);
    }

    /** Without the drawing of where the mistake is, which the parser puts between its words. */
    private static String inOneLine(String message) {
        return message.lines().map(String::trim)
                .filter(line -> !line.isEmpty() && !line.equals("^") && !line.startsWith("in 'reader'"))
                .collect(java.util.stream.Collectors.joining(" "));
    }

    /** @param type the folder it belongs to, such as npcs */
    public static Optional<?> find(DefinitionRegistry registry, String type, NamespacedId id) {
        return switch (type) {
            case "npcs" -> registry.getNpc(id);
            case "dialogues" -> registry.getDialogue(id);
            case "factions" -> registry.getFaction(id);
            case "quests" -> registry.getQuest(id);
            case "transports" -> registry.getTransportLocation(id);
            case "templates" -> registry.getTemplate(id);
            case "spawners" -> registry.getSpawnerRule(id);
            case "worldtools" -> registry.getWorldTool(id);
            case "recipes" -> registry.getRecipe(id);
            case "scenes" -> registry.getScene(id);
            case "transforms" -> registry.getTransform(id);
            case "naturalspawns" -> registry.getNaturalSpawn(id);
            case "regions" -> registry.getRegion(id);
            case "titles" -> registry.getTitle(id);
            case "checks" -> registry.getCheck(id);
            case "boards" -> registry.getBoard(id);
            case "dungeons" -> registry.getDungeon(id);
            case "sites" -> registry.getSite(id);
            case "events" -> registry.getEvent(id);
            case "guilayouts" -> registry.getGuiLayout(id);
            case "presets" -> registry.getModelPreset(id);
            case "scripts" -> registry.getScript(id);
            case "animations" -> registry.getAnimation(id);
            default -> throw new IllegalArgumentException("Unknown kind of file: " + type);
        };
    }

    /** The singular that the service uses for a folder of definitions. */
    private static String kindOf(String type) {
        return type.equals("presets") ? "modelpreset" : type.substring(0, type.length() - 1);
    }

    private CanonicalMutationResult save(String type, NamespacedId id, Object definition, String actorType,
                                         int permissionLevel) {
        String kind = kindOf(type);
        var request = new MutationRequest(kind + ".replace", actorType, kind + ".mutate", id,
                service.currentRevision(kind, id), UUID.randomUUID(), permissionLevel);
        return switch (type) {
            case "npcs" -> service.replaceNpc(request, (com.storynpcs.domain.npc.NpcDefinition) definition);
            case "dialogues" -> service.replaceDialogue(request, (com.storynpcs.domain.dialogue.DialogueGraph) definition);
            case "factions" -> service.replaceFaction(request, (com.storynpcs.domain.faction.Faction) definition);
            case "quests" -> service.replaceQuest(request, (com.storynpcs.domain.quest.Quest) definition);
            case "transports" -> service.saveTransportLocation(request, (com.storynpcs.domain.transport.TransportLocation) definition);
            case "templates" -> service.saveTemplate(request, (com.storynpcs.creator.template.NpcTemplate) definition);
            case "spawners" -> service.saveSpawner(request, (com.storynpcs.creator.template.SpawnerRule) definition);
            case "worldtools" -> service.saveWorldTool(request, (com.storynpcs.creator.world.WorldToolDefinition) definition);
            case "recipes" -> service.saveRecipe(request, (com.storynpcs.creator.recipe.CarpentryRecipe) definition);
            case "scenes" -> service.saveScene(request, (com.storynpcs.creator.scene.SceneDefinition) definition);
            case "transforms" -> service.saveTransform(request, (com.storynpcs.creator.transform.TransformRule) definition);
            case "regions" -> service.saveRegion(request, (com.storynpcs.domain.region.Region) definition);
            case "titles" -> service.saveTitle(request, (com.storynpcs.domain.title.Title) definition);
            case "checks" -> service.saveCheck(request, (com.storynpcs.domain.check.SkillCheck) definition);
            case "boards" -> service.saveBoard(request, (com.storynpcs.domain.board.QuestBoard) definition);
            case "sites" -> service.saveSite(request, (com.storynpcs.domain.site.Site) definition);
            case "dungeons" -> service.saveDungeon(request, (com.storynpcs.domain.dungeon.Dungeon) definition);
            case "events" -> service.saveEvent(request, (com.storynpcs.domain.worldevent.WorldEvent) definition);
            case "naturalspawns" -> service.saveNaturalSpawn(request, (com.storynpcs.creator.spawn.NaturalSpawnRule) definition);
            case "guilayouts" -> service.saveGuiLayout(request, (com.storynpcs.creator.gui.CustomGuiLayout) definition);
            case "presets" -> service.saveModelPreset(request, (com.storynpcs.creator.gui.ModelPreset) definition);
            case "scripts" -> service.saveScript(request, (com.storynpcs.domain.script.ScriptDefinition) definition);
            case "animations" -> service.saveAnimation(request, (com.storynpcs.domain.animation.NpcAnimation) definition);
            default -> throw new IllegalArgumentException("Unknown kind of file: " + type);
        };
    }
}

package com.storynpcs.migration.cnpc;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.migration.FieldMappingRegistry.FieldMapping;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

/**
 * Turns the files of a CustomNPCs world into StoryNPCs definitions.
 *
 * <p>Only the file format was studied, on files saved by the mod: no code or
 * art of CustomNPCs is used here.
 */
public final class CnpcTranslator {

    /**
     * One definition.
     *
     * @param family the kind of definition, as in {@code DefinitionImporter}
     * @param source the file it comes from
     * @param title  what a player calls it, such as {@code Dialog 3 "Hello"}
     */
    public record Translated(String family, String source, String title, String yaml, List<FieldMapping> notes) {

        /** The title, and the file to look at when something is wrong. */
        public String name() {
            return title + " (" + source + ")";
        }
    }

    /** A file that gave nothing. */
    public record Refused(String family, String source, String reason) {}

    /**
     * What takes the place of a block that stands in the world.
     *
     * @param block    as in a command, such as {@code storynpcs:mailbox[facing=east]}, or blank for nothing
     * @param settings as {@code BlockKind} writes them, or blank for a block without
     * @param memory   what its scripts have saved
     */
    public record PlacedBlock(String title, String block, String settings, CompoundTag memory,
                              List<FieldMapping> notes) {}

    /**
     * @param placed for each entry of "standing": the id of the NPC that takes its place
     * @param blocks for each entry of "blocks": the block that takes its place
     */
    public record Result(List<Translated> definitions, List<Refused> refused, Map<String, String> placed,
                         Map<String, PlacedBlock> blocks) {}

    /** A definition before it is written as YAML. */
    record Output(String family, String source, String title, Map<String, Object> document, List<FieldMapping> notes) {}

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory()
            .disable(YAMLGenerator.Feature.SPLIT_LINES));

    private CnpcTranslator() {}

    /**
     * @param files   folder of CustomNPCs ("clones", "dialogs", "quests",
     *                "markets", "factions", "banks", "transport", "recipes",
     *                "script_files", "global_scripts"),
     *                or "standing" and "blocks" for characters and blocks found in the world,
     *                to path to SNBT text
     * @param items   reads item stacks
     * @param present whether the server already has a definition, by family and id
     * @param without sources to leave out, as an earlier result named them
     */
    public static Result translate(Map<String, Map<String, String>> files, CnpcItemReader items,
                                   BiPredicate<String, NamespacedId> present, Set<String> without) {
        return translate(files, items, present, without, (id, yaml) -> true);
    }

    /** @param same whether the NPC that the server has under an id is the one in this YAML text */
    public static Result translate(Map<String, Map<String, String>> files, CnpcItemReader items,
                                   BiPredicate<String, NamespacedId> present, Set<String> without,
                                   BiPredicate<NamespacedId, String> same) {
        CnpcExport export = new CnpcExport(files, items, present, without, same);
        List<Output> npcs = new CnpcNpcs(export).translate();
        Map<String, PlacedBlock> blocks = CnpcBlocks.translate(export);
        List<Output> outputs = new ArrayList<>(new CnpcDialogs(export).translate());
        outputs.addAll(CnpcQuests.translate(export));
        outputs.addAll(npcs);
        outputs.addAll(export.scripts.all());
        outputs.addAll(CnpcScenes.translate(export));
        outputs.addAll(CnpcPlaces.translate(export));
        outputs.addAll(CnpcRecipes.translate(export));
        // Last: the others tell which of the standard factions are in use.
        outputs.addAll(CnpcFactions.translate(export));

        Map<String, Refused> refused = new LinkedHashMap<>();
        export.unreadable.forEach((path, reason) -> refused.put(path, new Refused(
                export.unreadableFamily.get(path), path, "this file cannot be read: " + reason)));
        export.unused.forEach((path, family) -> refused.put(path, new Refused(family, path,
                "StoryNPCs has no place for this file")));
        export.refused.forEach(file -> refused.put(file.source(), file));
        List<Translated> definitions = new ArrayList<>();
        for (Output output : outputs) {
            definitions.add(new Translated(output.family(), output.source(), output.title(),
                    yaml(output.document()), output.notes()));
        }
        return new Result(List.copyOf(definitions), List.copyOf(refused.values()), Map.copyOf(export.placed),
                Collections.unmodifiableMap(blocks));
    }

    static String yaml(Map<String, Object> document) {
        try {
            return YAML.writeValueAsString(document);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}

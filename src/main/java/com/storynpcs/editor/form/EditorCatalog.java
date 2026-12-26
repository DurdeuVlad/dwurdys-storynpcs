package com.storynpcs.editor.form;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What the world has to offer an editor: the ids an author can pick from,
 * a few name suggestions, and what other mods know: each kind that works on this
 * server with its targets (see {@link com.storynpcs.integration.OutsideKind}). Definitions live on the server, so it sends this
 * along when the editor opens.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EditorCatalog(Map<FormField.Source, List<Entry>> entries, List<String> names,
                            Map<String, List<Entry>> outside) {

    /** Per kind. A list this long is searched by typing, not by reading. */
    public static final int MAX_ENTRIES = 1000;
    public static final int MAX_NAMES = 64;
    public static final EditorCatalog EMPTY = new EditorCatalog(Map.of(), List.of());

    private static final ObjectMapper JSON = new ObjectMapper();

    public record Entry(String id, String label) {}

    public EditorCatalog {
        entries = entries == null ? Map.of() : Map.copyOf(entries);
        names = names == null ? List.of() : List.copyOf(names);
        outside = outside == null ? Map.of() : Map.copyOf(outside);
    }

    public EditorCatalog(Map<FormField.Source, List<Entry>> entries, List<String> names) {
        this(entries, names, Map.of());
    }

    /** What a kind of another mod can be about; empty also when that mod is not there. */
    public List<Entry> outside(String kindId) { return outside.getOrDefault(kindId, List.of()); }

    /** The name of a target of another mod. */
    public Optional<String> outsideName(String kindId, String target) {
        return outside(kindId).stream().filter(e -> e.id().equals(target)).map(Entry::label).findFirst();
    }

    public List<Entry> of(FormField.Source source) {
        return entries.getOrDefault(source, List.of());
    }

    public Optional<String> labelOf(FormField.Source source, String id) {
        return of(source).stream().filter(e -> e.id().equals(id)).map(Entry::label)
                .filter(label -> label != null && !label.isBlank()).findFirst();
    }

    public boolean has(FormField.Source source, String id) {
        return of(source).stream().anyMatch(e -> e.id().equals(id));
    }

    /** The catalog after an entry was made or renamed while the editor is open. */
    public EditorCatalog with(FormField.Source source, Entry entry) {
        List<Entry> changed = new ArrayList<>(of(source));
        changed.removeIf(e -> e.id().equals(entry.id()));
        changed.add(entry);
        Map<FormField.Source, List<Entry>> all = new HashMap<>(entries);
        all.put(source, List.copyOf(changed));
        return new EditorCatalog(all, names, outside);
    }

    public String toJson() {
        try {
            return JSON.writeValueAsString(this);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("editor catalog cannot be written", e);
        }
    }

    /** An unreadable catalog costs the pick lists, never the editor. */
    public static EditorCatalog fromJson(String json) {
        if (json == null || json.isBlank()) return EMPTY;
        try {
            return JSON.readValue(json, EditorCatalog.class);
        } catch (JsonProcessingException e) {
            return EMPTY;
        }
    }
}

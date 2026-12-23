package com.storynpcs.editor.npc;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What the world has to offer the NPC editor: the ids an author can pick from,
 * and a few name suggestions. Definitions live on the server, so it sends this
 * along when the editor opens.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EditorCatalog(Map<FormField.Source, List<Entry>> entries, List<String> names) {

    /** Per kind. A list this long is searched by typing, not by reading. */
    public static final int MAX_ENTRIES = 1000;
    public static final int MAX_NAMES = 64;
    public static final EditorCatalog EMPTY = new EditorCatalog(Map.of(), List.of());

    private static final ObjectMapper JSON = new ObjectMapper();

    public record Entry(String id, String label) {}

    public EditorCatalog {
        entries = entries == null ? Map.of() : Map.copyOf(entries);
        names = names == null ? List.of() : List.copyOf(names);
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

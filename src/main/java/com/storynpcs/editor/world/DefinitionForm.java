package com.storynpcs.editor.world;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.storynpcs.editor.form.EditorCatalog;

import java.util.Optional;

/** A form over a definition that is kept as a file, such as a spawner. */
public abstract class DefinitionForm<T> extends WorldForm {

    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    protected final T definition;

    /** @param json the definition as the server has it; empty for a new one */
    protected DefinitionForm(Class<T> type, String json, T fresh, EditorCatalog catalog) {
        super(catalog);
        this.definition = json.isEmpty() ? fresh : read(type, json).orElse(fresh);
    }

    public T definition() { return definition; }

    @Override
    public String toJson() { return write(definition); }

    /** A definition without its id. */
    public static String write(Object definition) {
        ObjectNode tree = JSON.valueToTree(definition);
        tree.remove("id");
        return tree.toString();
    }

    /** Empty when the text is not such a definition. */
    public static <T> Optional<T> read(Class<T> type, String json) {
        try {
            return Optional.ofNullable(JSON.readValue(json, type));
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }
}

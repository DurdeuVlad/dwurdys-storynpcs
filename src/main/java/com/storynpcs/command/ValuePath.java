package com.storynpcs.command;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ContainerNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Changes one value of something from a file by its path, such as {@code phases.2.attacks.1.radius}.
 * The names are those of the file and entries count from 1, so a command can change whatever a file can.
 *
 * @param <T> what is in the file; read and written as it is there
 */
final class ValuePath<T> {

    /** Clears a value, so that the default counts again. */
    static final String NOTHING = "none";
    static final int MAX_TEXT = 1024;

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .serializationInclusion(JsonInclude.Include.NON_EMPTY)
            .build();
    private static final ObjectMapper YAML = new YAMLMapper();

    /** Short ways to write an entry or a value, such as {@code minecraft:zombie 5}. */
    interface Shorthand {
        /** @return null when the text is no such short way */
        @Nullable JsonNode read(Class<?> type, String text);
    }

    private final Class<T> kind;
    /** How an author calls it, such as "a boss". */
    private final String noun;
    private final Shorthand shorthand;

    ValuePath(Class<T> kind, String noun, Shorthand shorthand) {
        this.kind = kind;
        this.noun = noun;
        this.shorthand = shorthand;
    }

    static ObjectNode object() { return MAPPER.createObjectNode(); }

    /** @throws IllegalArgumentException with what is wrong, in words for the author */
    T set(T whole, String path, String value) {
        ObjectNode root = tree(whole);
        List<String> steps = steps(path);
        ContainerNode<?> parent = parent(root, steps, true);
        String last = steps.get(steps.size() - 1);
        JavaType type = typeAt(steps);
        boolean clears = value.isBlank() || value.equalsIgnoreCase(NOTHING);
        if (parent instanceof ArrayNode list) {
            int index = index(last, list, path);
            if (clears) throw new IllegalArgumentException("'" + path + "' is a whole entry: use 'remove' to take it out");
            list.set(index, read(type, path, value));
        } else if (clears) {
            ((ObjectNode) parent).remove(last);
        } else {
            ((ObjectNode) parent).set(last, read(type, path, value));
            // An item is one item unless the author says more.
            if (last.equals("itemId") && !parent.has("count")
                    && names(typeAt(steps.subList(0, steps.size() - 1))).contains("count")) {
                ((ObjectNode) parent).put("count", 1);
            }
        }
        return read(root, path);
    }

    /** Adds an entry to a list. */
    T add(T whole, String path, String value) {
        ObjectNode root = tree(whole);
        List<String> steps = steps(path);
        JavaType type = typeAt(steps);
        if (!type.isCollectionLikeType()) throw new IllegalArgumentException("'" + path + "' is no list; use 'set'");
        if (!(parent(root, steps, true) instanceof ObjectNode parent)) throw unknown(path);
        parent.withArray(steps.get(steps.size() - 1)).add(read(type.getContentType(), path, value));
        return read(root, path);
    }

    /** Takes out an entry or a value. */
    T remove(T whole, String path) {
        ObjectNode root = tree(whole);
        List<String> steps = steps(path);
        ContainerNode<?> parent = parent(root, steps, false);
        if (parent instanceof ArrayNode list) list.remove(index(steps.get(steps.size() - 1), list, path));
        else if (((ObjectNode) parent).remove(steps.get(steps.size() - 1)) == null) {
            throw new IllegalArgumentException("'" + path + "' is not set");
        }
        return read(root, path);
    }

    /** What can follow a path that is being typed, as whole paths. */
    List<String> suggest(@Nullable T whole, String typed) {
        int dot = typed.lastIndexOf('.');
        String before = dot < 0 ? "" : typed.substring(0, dot + 1);
        List<String> steps = dot < 0 ? List.of() : Arrays.asList(typed.substring(0, dot).split("\\."));
        JavaType type = typeAt(steps);
        if (type == null) return List.of();
        List<String> next = new ArrayList<>();
        if (type.isCollectionLikeType()) {
            JsonNode list = whole == null ? null : tree(whole);
            for (String step : steps) list = child(list, step);
            for (int i = 1; i <= (list == null ? 0 : list.size()); i++) next.add(before + i);
        } else {
            for (String name : names(type)) next.add(before + name);
        }
        return next;
    }

    /** The class of a value, or of the entries of a list; null when there is no such value. */
    @Nullable Class<?> typeOf(String path, boolean ofEntries) {
        JavaType type = typeAt(Arrays.asList(path.split("\\.")));
        if (type != null && ofEntries) type = type.isCollectionLikeType() ? type.getContentType() : null;
        return type == null ? null : type.getRawClass();
    }

    /** What a value can be, as far as that is a short list. */
    List<String> suggestValues(String path) {
        Class<?> type = typeOf(path, false);
        if (type == null) return List.of();
        List<String> values = new ArrayList<>();
        if (type.isEnum()) {
            for (Object value : type.getEnumConstants()) values.add(((Enum<?>) value).name().toLowerCase(Locale.ROOT));
        } else if (type == Boolean.class || type == boolean.class) {
            values.addAll(List.of("true", "false"));
        }
        values.add(NOTHING);
        return values;
    }

    private static ObjectNode tree(Object whole) { return MAPPER.valueToTree(whole); }

    /** A value as somebody types it: short, as in a file with braces, or a plain word or number. */
    private JsonNode read(JavaType type, String path, String text) {
        String value = text.trim();
        JsonNode brief = shorthand.read(type.getRawClass(), value);
        if (brief != null) return brief;
        if (value.startsWith("{") || value.startsWith("[")) {
            try {
                return YAML.readTree(value);
            } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
                throw new IllegalArgumentException("that cannot be read: "
                        + wrong.getOriginalMessage().lines().findFirst().orElse(""), wrong);
            }
        }
        if (type.isCollectionLikeType()) {
            throw new IllegalArgumentException("'" + path + "' is a list: use 'add', or write all of it in [ ]");
        }
        if (value.isEmpty() && !names(type).isEmpty()) return object();
        if (!names(type).isEmpty()) {
            throw new IllegalArgumentException("'" + path + "' has values of its own: name one, such as '" + path + "."
                    + names(type).get(0) + "', or write all of them in { }");
        }
        return scalar(value);
    }

    private T read(ObjectNode root, String path) {
        try {
            return MAPPER.treeToValue(root, kind);
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalArgumentException("that does not fit '" + path + "': "
                    + wrong.getOriginalMessage().lines().findFirst().orElse(""), wrong);
        }
    }

    private List<String> steps(String path) {
        List<String> steps = Arrays.asList(path.split("\\."));
        if (steps.isEmpty() || typeAt(steps) == null) throw unknown(path);
        return steps;
    }

    private IllegalArgumentException unknown(String path) {
        return new IllegalArgumentException(noun + " has no '" + path + "'");
    }

    /** What holds the last step. */
    private ContainerNode<?> parent(ObjectNode root, List<String> steps, boolean create) {
        JsonNode at = root;
        for (int i = 0; i < steps.size() - 1; i++) {
            String step = steps.get(i);
            String path = String.join(".", steps.subList(0, i + 1));
            JsonNode next;
            if (at instanceof ArrayNode list) next = list.get(index(step, list, path));
            else {
                next = at.get(step);
                if (next == null && create && !typeAt(steps.subList(0, i + 1)).isCollectionLikeType()) {
                    next = ((ObjectNode) at).putObject(step);
                }
            }
            if (!(next instanceof ContainerNode<?>)) throw new IllegalArgumentException("there is no '" + path + "' yet");
            at = next;
        }
        return (ContainerNode<?>) at;
    }

    private static int index(String step, ArrayNode list, String path) {
        int number = number(step);
        if (number < 1 || number > list.size()) {
            throw new IllegalArgumentException("there is no '" + path + "', only " + list.size());
        }
        return number - 1;
    }

    private static int number(String step) {
        return step.matches("[0-9]{1,3}") ? Integer.parseInt(step) : 0;
    }

    private static JsonNode child(JsonNode at, String step) {
        return at == null ? null : at.isArray() ? at.get(number(step) - 1) : at.get(step);
    }

    /** The type at a path of the file format, whether or not something is there now; null when there is none. */
    private JavaType typeAt(List<String> steps) {
        JavaType type = MAPPER.constructType(kind);
        for (String step : steps) {
            if (type.isCollectionLikeType()) {
                if (number(step) < 1) return null;
                type = type.getContentType();
            } else if (type.isMapLikeType()) {
                if (!names(type).contains(step)) return null;
                type = type.getContentType();
            } else {
                type = MAPPER.getSerializationConfig().introspect(type).findProperties().stream()
                        .filter(property -> property.getName().equals(step))
                        .map(property -> property.getPrimaryType()).findFirst().orElse(null);
            }
            if (type == null) return null;
        }
        return type;
    }

    private static List<String> names(JavaType type) {
        if (type == null) return List.of();
        if (type.isMapLikeType()) {
            Object[] keys = type.getKeyType().getRawClass().getEnumConstants();
            return keys == null ? List.of() : Arrays.stream(keys).map(key -> ((Enum<?>) key).name()).toList();
        }
        Package home = type.getRawClass().getPackage();
        if (home == null || type.isEnumType() || !home.getName().startsWith("com.storynpcs")) return List.of();
        var about = MAPPER.getSerializationConfig().introspect(type);
        if (about.findJsonValueAccessor() != null) return List.of(); // one word in the file, such as an id
        return about.findProperties().stream()
                .filter(property -> property.getAccessor() != null).map(property -> property.getName()).sorted().toList();
    }

    private static JsonNode scalar(String text) {
        String value = text.trim();
        if (value.matches("-?[0-9]{1,9}")) return MAPPER.getNodeFactory().numberNode(Integer.parseInt(value));
        if (value.matches("-?[0-9]{1,9}\\.[0-9]{1,6}")) return MAPPER.getNodeFactory().numberNode(Double.parseDouble(value));
        if (value.equals("true") || value.equals("false")) return MAPPER.getNodeFactory().booleanNode(value.equals("true"));
        if (value.length() > MAX_TEXT) {
            throw new IllegalArgumentException("the text is longer than " + MAX_TEXT + " characters");
        }
        return MAPPER.getNodeFactory().textNode(value);
    }
}

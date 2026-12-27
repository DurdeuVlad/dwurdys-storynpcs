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
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossAttackType;
import com.storynpcs.domain.boss.BossFight;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Changes one value of a boss fight by its path, such as {@code phases.2.attacks.1.radius}. The names
 * are those of the file and entries count from 1, so a command can change whatever a file can.
 */
final class BossPath {

    /** Clears a value, so that the default counts again. */
    static final String NOTHING = "none";

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .serializationInclusion(JsonInclude.Include.NON_EMPTY)
            .build();

    private BossPath() {}

    /** @throws IllegalArgumentException with what is wrong, in words for the author */
    static BossFight set(BossFight boss, String path, String value) {
        ObjectNode root = tree(boss);
        List<String> steps = steps(path);
        ContainerNode<?> parent = parent(root, steps, true);
        String last = steps.get(steps.size() - 1);
        if (parent instanceof ArrayNode) {
            throw new IllegalArgumentException("'" + path + "' is a whole entry: name a value in it, such as '"
                    + path + "." + names(typeAt(steps)).stream().findFirst().orElse("type") + "'");
        }
        if (value.isBlank() || value.equalsIgnoreCase(NOTHING)) ((ObjectNode) parent).remove(last);
        else ((ObjectNode) parent).set(last, scalar(value));
        // An item is one item unless the author says more.
        if (last.equals("itemId") && !parent.has("count")) ((ObjectNode) parent).put("count", 1);
        return read(root, path);
    }

    /** Adds an attack of a type, or a phase that begins at a percentage of health. */
    static BossFight add(BossFight boss, String path, String value) {
        ObjectNode root = tree(boss);
        List<String> steps = steps(path);
        ObjectNode entry = MAPPER.createObjectNode();
        switch (steps.get(steps.size() - 1)) {
            case "attacks" -> {
                if (value.isBlank()) throw new IllegalArgumentException("name the type of the attack: " + types());
                String[] words = value.trim().split("\\s+", 2);
                entry.put("type", words[0]);
                if (words.length > 1) entry.put(words[0].equalsIgnoreCase(BossAttackType.SPELL.name()) ? "spell" : "helper", words[1]);
            }
            case "phases" -> { if (!value.isBlank()) entry.set("belowHealthPercent", scalar(value)); }
            default -> throw new IllegalArgumentException("only 'attacks' and 'phases' take new entries, not '" + path + "'");
        }
        if (!(parent(root, steps, true) instanceof ObjectNode parent)) throw unknown(path);
        parent.withArray(steps.get(steps.size() - 1)).add(entry);
        return read(root, path);
    }

    /** Takes out an attack, a phase or a value. */
    static BossFight remove(BossFight boss, String path) {
        ObjectNode root = tree(boss);
        List<String> steps = steps(path);
        ContainerNode<?> parent = parent(root, steps, false);
        if (parent instanceof ArrayNode list) list.remove(index(steps.get(steps.size() - 1), list, path));
        else if (((ObjectNode) parent).remove(steps.get(steps.size() - 1)) == null) {
            throw new IllegalArgumentException("'" + path + "' is not set");
        }
        return read(root, path);
    }

    /** What can follow a path that is being typed, as whole paths. */
    static List<String> suggest(BossFight boss, String typed) {
        int dot = typed.lastIndexOf('.');
        String before = dot < 0 ? "" : typed.substring(0, dot + 1);
        List<String> steps = dot < 0 ? List.of() : Arrays.asList(typed.substring(0, dot).split("\\."));
        JavaType type = typeAt(steps);
        if (type == null) return List.of();
        List<String> next = new ArrayList<>();
        if (type.isCollectionLikeType()) {
            JsonNode list = tree(boss);
            for (String step : steps) list = child(list, step);
            for (int i = 1; i <= (list == null ? 0 : list.size()); i++) next.add(before + i);
        } else {
            for (String name : names(type)) next.add(before + name);
        }
        return next;
    }

    /** What a value can be, as far as that is a short list. */
    static List<String> suggestValues(String path, boolean adding) {
        List<String> steps = Arrays.asList(path.split("\\."));
        if (adding) return steps.get(steps.size() - 1).equals("attacks") ? types() : List.of();
        JavaType type = typeAt(steps);
        if (type == null) return List.of();
        List<String> values = new ArrayList<>();
        if (type.isEnumType()) {
            for (Object value : type.getRawClass().getEnumConstants()) values.add(((Enum<?>) value).name().toLowerCase(Locale.ROOT));
        } else if (type.hasRawClass(Boolean.class) || type.hasRawClass(boolean.class)) {
            values.addAll(List.of("true", "false"));
        }
        values.add(NOTHING);
        return values;
    }

    /** Whether a spell can follow: after the type of a new attack, or as the spell of one that is there. */
    static boolean takesSpell(String path, boolean adding) {
        return adding ? path.endsWith("attacks") : path.endsWith(".spell");
    }

    static List<String> types() {
        return Arrays.stream(BossAttackType.values()).map(type -> type.name().toLowerCase(Locale.ROOT)).toList();
    }

    private static ObjectNode tree(BossFight boss) { return MAPPER.valueToTree(boss == null ? new BossFight() : boss); }

    private static BossFight read(ObjectNode root, String path) {
        BossFight changed;
        try {
            changed = MAPPER.treeToValue(root, BossFight.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalArgumentException("that does not fit '" + path + "': "
                    + wrong.getOriginalMessage().lines().findFirst().orElse(""), wrong);
        }
        changed.validate();
        return changed;
    }

    private static List<String> steps(String path) {
        List<String> steps = Arrays.asList(path.split("\\."));
        if (steps.isEmpty() || typeAt(steps) == null) throw unknown(path);
        return steps;
    }

    private static IllegalArgumentException unknown(String path) {
        return new IllegalArgumentException("a boss has no '" + path + "'");
    }

    /** What holds the last step. */
    private static ContainerNode<?> parent(ObjectNode root, List<String> steps, boolean create) {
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

    /** The type at a path of the file format, whether or not this boss has something there; null when there is none. */
    private static JavaType typeAt(List<String> steps) {
        JavaType type = MAPPER.constructType(BossFight.class);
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
        return MAPPER.getSerializationConfig().introspect(type).findProperties().stream()
                .filter(property -> property.getAccessor() != null).map(property -> property.getName()).sorted().toList();
    }

    private static JsonNode scalar(String text) {
        String value = text.trim();
        if (value.matches("-?[0-9]{1,9}")) return MAPPER.getNodeFactory().numberNode(Integer.parseInt(value));
        if (value.matches("-?[0-9]{1,9}\\.[0-9]{1,6}")) return MAPPER.getNodeFactory().numberNode(Double.parseDouble(value));
        if (value.equals("true") || value.equals("false")) return MAPPER.getNodeFactory().booleanNode(value.equals("true"));
        if (value.length() > BossAttack.MAX_TEXT) {
            throw new IllegalArgumentException("the text is longer than " + BossAttack.MAX_TEXT + " characters");
        }
        return MAPPER.getNodeFactory().textNode(value);
    }
}

package com.storynpcs.zone;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.domain.region.RegionArea;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Changes ids and positions inside the text of a definition. Everything else stays letter by
 * letter as its author wrote it, comments included.
 */
public final class ZoneTexts {

    private static final YAMLFactory YAML = new YAMLFactory();
    /** Looks ahead only, so that in npc:larkhill:smith the second colon gets its turn as well. */
    private static final Pattern ID = Pattern.compile("(?<![a-z0-9_.-])(?=([a-z0-9_.-]+:[a-z0-9_./-]+))");
    private static final Pattern THREE_PLACES = Pattern.compile("(~?-?[0-9.]*)\\s+(~?-?[0-9.]*)\\s+(~?-?[0-9.]*)");
    private static final Pattern NUMBER = Pattern.compile("\\s*-?[0-9]+(\\.[0-9]+)?\\s*");

    private ZoneTexts() {}

    /** From one way to count positions to another. */
    public interface Move {
        Vec3 point(double x, double y, double z);

        float yaw(float yaw);
    }

    /** One value in the text, from its first letter to behind its last one. */
    private record Value(String text, int start, int end) {}

    private record Edit(int start, int end, String text) {}

    // ---- ids ----

    /** Everything in the text that looks like the id of something. */
    public static Set<String> idsIn(String text) {
        Set<String> ids = new LinkedHashSet<>();
        Matcher found = ID.matcher(text);
        while (found.find()) ids.add(withoutFullStop(found.group(1)));
        return ids;
    }

    /** Ids at the end of a sentence are followed by a full stop that is not theirs. */
    private static String withoutFullStop(String id) {
        int end = id.length();
        while (id.charAt(end - 1) == '.' || id.charAt(end - 1) == '/') end--;
        return id.substring(0, end);
    }

    public static String rename(String text, Map<String, String> names) {
        if (names.isEmpty()) return text;
        StringBuilder out = new StringBuilder(text.length() + 64);
        Matcher found = ID.matcher(text);
        int done = 0;
        while (found.find()) {
            if (found.start() < done) continue;
            String id = withoutFullStop(found.group(1));
            String name = names.get(id);
            if (name == null) continue;
            out.append(text, done, found.start()).append(name);
            done = found.start() + id.length();
        }
        return out.append(text, done, text.length()).toString();
    }

    // ---- positions ----

    /**
     * Moves every position in a definition.
     *
     * @param type      the folder it belongs to, such as npcs
     * @param dimension where the positions are from now on
     */
    public static String move(String type, String text, Move move, String dimension) throws IOException {
        List<Edit> edits = new ArrayList<>();
        Deque<String> path = new ArrayDeque<>();
        Deque<Map<String, Value>> objects = new ArrayDeque<>();
        Deque<Integer> firstKeys = new ArrayDeque<>();
        boolean flow = text.stripLeading().startsWith("{");
        try (JsonParser parser = YAML.createParser(text)) {
            String field = "";
            for (JsonToken token = parser.nextToken(); token != null; token = parser.nextToken()) {
                switch (token) {
                    case START_OBJECT, START_ARRAY -> {
                        path.addLast(field);
                        objects.addLast(new HashMap<>());
                        firstKeys.addLast(-1);
                        field = "*";
                    }
                    case END_OBJECT, END_ARRAY -> {
                        Map<String, Value> values = objects.removeLast();
                        if (token == JsonToken.END_OBJECT) {
                            moveObject(type, String.join("/", path), values, move, dimension, flow, edits);
                            addDimension(type, path, values, text, firstKeys.getLast(), dimension, edits);
                            if (type.equals("scenes") && String.join("/", path).endsWith("/shots/*")) {
                                turn(values, between(text, firstKeys.getLast()), move, edits);
                            }
                        }
                        firstKeys.removeLast();
                        path.removeLast();
                        field = "*";
                    }
                    case FIELD_NAME -> {
                        field = parser.currentName();
                        if (firstKeys.getLast() < 0) {
                            firstKeys.removeLast();
                            firstKeys.addLast(offset(text, parser.currentTokenLocation().getCharOffset()));
                        }
                    }
                    default -> {
                        if (!objects.isEmpty()) {
                            Value value = new Value(parser.getText(),
                                    offset(text, parser.currentTokenLocation().getCharOffset()),
                                    offset(text, parser.currentLocation().getCharOffset()));
                            objects.getLast().put(field, value);
                            if (type.equals("boards") && path.getLast().equals("otherTargets")) {
                                moveTarget(value, move, dimension, edits);
                            }
                        }
                    }
                }
            }
        }
        edits.sort(java.util.Comparator.comparingInt(Edit::start));
        StringBuilder out = new StringBuilder(text.length() + 64);
        int done = 0;
        for (Edit edit : edits) {
            out.append(text, done, edit.start()).append(edit.text());
            done = edit.end();
        }
        return out.append(text, done, text.length()).toString();
    }

    /** The parser counts a smiley as one letter, Java counts it as two. */
    private static int offset(String text, long letters) {
        return text.offsetByCodePoints(0, (int) letters);
    }

    private static void moveObject(String type, String path, Map<String, Value> values, Move move, String dimension,
                                   boolean flow, List<Edit> edits) {
        switch (type) {
            case "npcs" -> {
                if (path.endsWith("/waypoints/*")) movePoint(values, "x", "y", "z", move, false, edits);
                if (path.endsWith("routine/steps/*/place")) {
                    movePoint(values, "x", "y", "z", move, false, edits);
                    if (values.containsKey("yaw")) put(edits, values.get("yaw"), text(move.yaw(number(values.get("yaw")).floatValue())));
                }
            }
            case "transports" -> {
                if (!path.isEmpty()) return;
                movePoint(values, "x", "y", "z", move, false, edits);
                put(edits, values.get("dimensionId"), '"' + dimension + '"');
                turn(values, flow ? ", " : "\n", move, edits);
            }
            case "spawners" -> {
                if (!path.isEmpty()) return;
                movePoint(values, "anchorX", "anchorY", "anchorZ", move, true, edits);
                put(edits, values.get("dimension"), '"' + dimension + '"');
            }
            case "regions" -> {
                if (path.isEmpty() && values.containsKey("dimension")) {
                    put(edits, values.get("dimension"), '"' + dimension + '"');
                } else if (path.isEmpty() && values.containsKey("name")) {
                    int behind = values.get("name").end();
                    edits.add(new Edit(behind, behind, (flow ? ", " : "\n") + "dimension: \"" + dimension + '"'));
                }
                if (path.endsWith("/areas/*")) moveArea(values, move, edits);
            }
            case "sites" -> {
                if (path.isEmpty() && values.containsKey("dimension")) {
                    put(edits, values.get("dimension"), '"' + dimension + '"');
                } else if (path.isEmpty() && values.containsKey("name")) {
                    int behind = values.get("name").end();
                    edits.add(new Edit(behind, behind, (flow ? ", " : "\n") + "dimension: \"" + dimension + '"'));
                }
                if (path.endsWith("/area")) moveArea(values, move, edits);
            }
            case "events" -> {
                if (path.endsWith("/place")) put(edits, values.get("dimension"), '"' + dimension + '"');
                if (path.endsWith("/at") || path.endsWith("/route/*")) movePoint(values, "x", "y", "z", move, false, edits);
            }
            case "quests" -> {
                if (path.endsWith("/objectives/*")) moveQuestStep(values, move, dimension, edits);
            }
            case "boards" -> {
                if (path.endsWith("/tasks/*/step")) moveQuestStep(values, move, dimension, edits);
            }
            case "scenes" -> {
                if (path.endsWith("/steps/*")) moveStep(values.get("do"), values.get("value"), move, edits);
                if (path.endsWith("/shots/*")) movePoint(values, "x", "y", "z", move, false, edits);
            }
            default -> { }
        }
    }

    /** Only places have commas, so nothing else is mistaken for one. */
    private static void moveQuestStep(Map<String, Value> values, Move move, String dimension, List<Edit> edits) {
        for (String place : List.of("target", "destination", "guide")) moveTarget(values.get(place), move, dimension, edits);
    }

    /** An event that says nothing about its dimension means the overworld, also when it is moved to another one. */
    private static void addDimension(String type, Deque<String> path, Map<String, Value> values, String text,
                                     int firstKey, String dimension, List<Edit> edits) {
        if (!type.equals("events") || !path.getLast().equals("place") || values.containsKey("dimension")
                || values.containsKey("region") || firstKey < 0) return;
        edits.add(new Edit(firstKey, firstKey, "dimension: \"" + dimension + '"' + between(text, firstKey)));
    }

    /** What stands between two values of an object: a comma, or a new line that begins below the first key. */
    private static String between(String text, int firstKey) {
        String before = text.substring(0, firstKey);
        int column = firstKey - (before.lastIndexOf('\n') + 1);
        return before.stripTrailing().endsWith("{") ? ", " : '\n' + " ".repeat(column);
    }

    private static void movePoint(Map<String, Value> values, String x, String y, String z, Move move, boolean block,
                                  List<Edit> edits) {
        if (!values.containsKey(x) && !values.containsKey(y) && !values.containsKey(z)) return;
        double middle = block ? 0.5 : 0.0; // a block keeps its own column when the zone is turned
        Vec3 to = move.point(number(values.get(x)).doubleValue() + middle, number(values.get(y)).doubleValue(),
                number(values.get(z)).doubleValue() + middle);
        put(edits, values.get(x), text(to.x - middle));
        put(edits, values.get(y), text(to.y));
        put(edits, values.get(z), text(to.z - middle));
    }

    /** A direction that is not written is 0, which is another one after a turn. */
    private static void turn(Map<String, Value> values, String before, Move move, List<Edit> edits) {
        float yaw = values.containsKey("yaw") ? number(values.get("yaw")).floatValue() : 0.0F;
        float turned = move.yaw(yaw);
        if (values.containsKey("yaw")) {
            put(edits, values.get("yaw"), text(turned));
        } else if (turned != yaw && values.containsKey("z")) {
            int behind = values.get("z").end();
            edits.add(new Edit(behind, behind, before + "yaw: " + text(turned)));
        }
    }

    /** An area from bottom to top stays one. */
    private static void moveArea(Map<String, Value> values, Move move, List<Edit> edits) {
        for (String corner : List.of("1", "2")) {
            Value height = values.get("y" + corner);
            boolean isEnd = height != null && (number(height).intValue() <= RegionArea.LOWEST
                    || number(height).intValue() >= RegionArea.HIGHEST);
            List<Edit> moved = new ArrayList<>();
            movePoint(values, "x" + corner, "y" + corner, "z" + corner, move, true, moved);
            moved.stream().filter(edit -> !isEnd || edit.start() != height.start()).forEach(edits::add);
        }
    }

    /** "x,y,z" or "dimension@x,y,z,radius"; places with a name need no change. */
    private static void moveTarget(Value value, Move move, String dimension, List<Edit> edits) {
        if (value == null) return;
        var place = QuestTargets.parsePlace(value.text()).orElse(null);
        if (place == null || place.kind() != QuestTargets.PlaceKind.COORDINATES) return;
        Vec3 to = move.point(place.x(), place.y(), place.z());
        put(edits, value, '"' + dimension + '@' + text(to.x) + ',' + text(to.y) + ',' + text(to.z) + ','
                + text(place.radius()) + '"');
    }

    private static void moveStep(Value action, Value value, Move move, List<Edit> edits) {
        if (action == null || value == null) return;
        String what = action.text().trim().toUpperCase(java.util.Locale.ROOT);
        if (!Set.of("WALK", "TELEPORT", "LOOK").contains(what)) return;
        Matcher point = THREE_PLACES.matcher(value.text().trim());
        if (point.matches()) {
            String x = point.group(1), y = point.group(2), z = point.group(3);
            boolean relative = x.startsWith("~") && y.startsWith("~") && z.startsWith("~");
            if (relative) {
                Vec3 to = move.point(orZero(x.substring(1)), 0, orZero(z.substring(1))).subtract(move.point(0, 0, 0));
                put(edits, value, "\"~" + text(to.x) + ' ' + y + " ~" + text(to.z) + '"');
            } else if (!(x + y + z).contains("~")) {
                Vec3 to = move.point(middleOfBlock(x), Double.parseDouble(y), middleOfBlock(z));
                put(edits, value, '"' + exact(to.x) + ' ' + text(to.y) + ' ' + exact(to.z) + '"');
            }
        } else if (what.equals("LOOK") && NUMBER.matcher(value.text()).matches()) {
            put(edits, value, '"' + text(move.yaw(Float.parseFloat(value.text().trim()))) + '"');
        }
    }

    /** Scenes take a whole number for the middle of the block, as commands do. */
    private static double middleOfBlock(String number) {
        return Double.parseDouble(number) + (number.indexOf('.') < 0 ? 0.5 : 0.0);
    }

    private static String exact(double number) {
        String text = text(number);
        return text.indexOf('.') < 0 ? text + ".0" : text;
    }

    private static double orZero(String number) { return number.isEmpty() ? 0.0 : Double.parseDouble(number); }

    private static void put(List<Edit> edits, Value value, String text) {
        if (value != null) edits.add(new Edit(value.start(), value.end(), text));
    }

    private static BigDecimal number(Value value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(value.text().trim().replace("_", ""));
    }

    static String text(double number) {
        BigDecimal rounded = BigDecimal.valueOf(number).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();
        return rounded.signum() == 0 ? "0" : rounded.toPlainString();
    }
}

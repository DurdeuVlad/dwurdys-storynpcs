package com.storynpcs.migration.cnpc;

import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.creator.scene.SceneStep.Action;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Scenes. In CustomNPCs every NPC has its own lines, "3 say Hello" for the third
 * second, and all scenes of one name run together. Here they become one scene.
 */
final class CnpcScenes {

    /** Animations that go on until the next one. */
    private static final Set<String> LASTING = Set.of("hug", "crawl", "point", "wave");
    private static final Set<String> SHORT = Set.of("bow", "yes", "no");
    private static final int LONGEST_ANIMATION = 60;
    /** What may still be going on after the last line. */
    private static final int TICKS_AFTER_LAST = 6_000;

    private record Line(int second, String type, String param) {}

    private static final class Scene {
        final String name;
        final CnpcNotes notes = new CnpcNotes();
        final List<Map<String, Object>> steps = new ArrayList<>();
        int last;

        Scene(String name) { this.name = name; }
    }

    private final CnpcExport export;
    private final Map<String, Scene> scenes = new TreeMap<>();

    private CnpcScenes(CnpcExport export) {
        this.export = export;
    }

    static String id(String name) {
        return CnpcText.id("scene_" + CnpcText.slug(name));
    }

    static List<CompoundTag> of(CompoundTag npc) {
        return CnpcNbt.compounds(npc.getCompoundOrEmpty("NpcScenes"), "Scenes").stream()
                .filter(scene -> !scene.getStringOr("Lines", "").isBlank()).toList();
    }

    static List<CnpcTranslator.Output> translate(CnpcExport export) {
        CnpcScenes all = new CnpcScenes(export);
        export.characters.forEach((npc, tag) -> of(tag).forEach(scene -> all.add(npc, tag.getStringOr("Name", ""), scene)));
        List<CnpcTranslator.Output> out = new ArrayList<>();
        all.scenes.forEach((slug, scene) -> {
            String source = "scene/" + scene.name;
            if (scene.steps.isEmpty() || export.isLeftOut(source)) return;
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("schemaVersion", SceneDefinition.SCHEMA_VERSION);
            doc.put("id", id(scene.name));
            doc.put("maxEntities", 64);
            doc.put("maxDurationTicks", scene.last * 20 + TICKS_AFTER_LAST);
            doc.put("steps", scene.steps);
            doc.put("cancelRecovery", "RESTORE_POSITIONS");
            scene.notes.kept("NpcScenes", "a scene: /storynpcs scene start " + id(scene.name));
            out.add(new CnpcTranslator.Output("scene", source, "Scene \"" + scene.name + "\"", doc, scene.notes.list()));
        });
        return out;
    }

    private void add(String npc, String who, CompoundTag tag) {
        String name = tag.getStringOr("Name", "").trim();
        Scene scene = scenes.computeIfAbsent(CnpcText.slug(name), slug -> new Scene(name));
        if (!tag.getBooleanOr("Enabled", false)) {
            scene.notes.lost("Enabled", "the lines of " + who + ", which were switched off");
            return;
        }
        if (tag.getIntOr("Button", 0) > 0) {
            scene.notes.lost("Button", "the key that starts it: use a command, for example in a conversation");
        }
        List<Line> lines = new ArrayList<>();
        for (String text : tag.getStringOr("Lines", "").split("\\R")) {
            String[] parts = text.trim().split("\\s+", 3);
            if (parts.length < 2 || !parts[0].matches("\\d{1,5}")) {
                if (!text.isBlank()) lost(scene, who, text);
                continue;
            }
            lines.add(new Line(Integer.parseInt(parts[0]), parts[1].toLowerCase(Locale.ROOT),
                    parts.length < 3 ? "" : parts[2].trim()));
        }
        lines.sort(java.util.Comparator.comparingInt(Line::second));
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            if (line.second() > SceneStep.MAX_SECONDS || scene.steps.size() >= SceneDefinition.MAX_STEPS
                    || !add(scene, npc, line, lines.subList(i + 1, lines.size()))) {
                lost(scene, who, line.second() + " " + line.type() + " " + line.param());
            } else {
                scene.last = Math.max(scene.last, line.second());
            }
        }
    }

    private static void lost(Scene scene, String who, String line) {
        scene.notes.lost("Lines", "this line of " + who + ": " + line.trim());
    }

    /** Returns false when the line has no counterpart. */
    private boolean add(Scene scene, String npc, Line line, List<Line> later) {
        String param = line.param();
        String[] words = param.split("\\s+", 2);
        String first = words[0].toLowerCase(Locale.ROOT);
        String rest = words.length < 2 ? "" : words[1].trim();
        return switch (line.type()) {
            case "say" -> step(scene, npc, line, Action.SAY, CnpcText.said(param), null, null);
            case "move" -> switch (first) {
                case "to" -> step(scene, npc, line, Action.WALK, rest, null, null);
                case "tp" -> step(scene, npc, line, Action.TELEPORT, rest, null, null);
                default -> false;
            };
            case "rotate" -> {
                String who = export.npcNamed(param);
                yield step(scene, npc, line, Action.LOOK, who != null ? who
                        : param.equals("@p") ? SceneStep.PLAYER : param, null, null);
            }
            case "animate" -> animate(scene, npc, line, first, later);
            case "equip" -> equip(scene, npc, line, first, rest);
            case "faction" -> param.matches("\\d{1,5}") && export.hasFaction(Integer.parseInt(param))
                    && step(scene, npc, line, Action.FACTION, CnpcText.factionId(Integer.parseInt(param)), null, null);
            case "command" -> command(scene, npc, line);
            case "stats" -> {
                Double number = rest.matches("\\d{1,3}") ? Double.valueOf(rest) : null;
                yield number != null && switch (first) {
                    // The number 5 is the walking speed 0.25 in both mods.
                    case "walking_speed" -> step(scene, npc, line, Action.SPEED, String.valueOf(number / 20), null, null);
                    case "size" -> step(scene, npc, line, Action.SIZE, rest, null, null);
                    default -> false;
                };
            }
            case "follow" -> somebody(scene, npc, line, Action.FOLLOW);
            case "attack" -> somebody(scene, npc, line, Action.ATTACK);
            default -> false;
        };
    }

    private boolean animate(Scene scene, String npc, Line line, String animation, List<Line> later) {
        String pose = switch (animation) {
            case "none", "normal", "0", "" -> "NORMAL";
            case "sit" -> "SITTING";
            case "sleep", "lie" -> "LYING";
            case "sneak", "crouch" -> "SNEAKING";
            case "dance" -> "DANCING";
            case "aim" -> "AIMING";
            default -> null;
        };
        if (pose != null) return step(scene, npc, line, Action.POSE, pose, null, null);
        if (SHORT.contains(animation)) return step(scene, npc, line, Action.ANIMATE, animation, null, null);
        if (!LASTING.contains(animation)) return false;
        int until = later.stream().filter(next -> next.type().equals("animate")).mapToInt(Line::second).findFirst()
                .orElse(Integer.MAX_VALUE);
        int seconds = Math.clamp((long) until - line.second(), 1, LONGEST_ANIMATION);
        return step(scene, npc, line, Action.ANIMATE, animation + " " + seconds, null, null);
    }

    private boolean equip(Scene scene, String npc, Line line, String where, String what) {
        ItemSlot slot = switch (where) {
            case "main" -> ItemSlot.RIGHT_HAND;
            case "off" -> ItemSlot.LEFT_HAND;
            case "proj" -> ItemSlot.PROJECTILE;
            case "head" -> ItemSlot.HELMET;
            case "body" -> ItemSlot.CHESTPLATE;
            case "legs" -> ItemSlot.LEGGINGS;
            case "boots" -> ItemSlot.BOOTS;
            default -> null;
        };
        if (slot == null) return false;
        if (what.isEmpty() || what.equals("none") || what.equals("clear")) {
            return step(scene, npc, line, Action.EQUIP, SceneStep.NOTHING, slot, null);
        }
        String id = what.split("[\\[{\\s]", 2)[0];
        CompoundTag stack = new CompoundTag();
        stack.putString("id", id);
        CnpcItem item = export.items.read(stack).filter(CnpcItem::known).orElse(null);
        if (item == null || item.id().startsWith("customnpcs:")) return false;
        if (id.length() < what.length()) {
            scene.notes.lost("Lines", "the data of the item in this line: " + line.second() + " equip " + line.param());
        }
        return step(scene, npc, line, Action.EQUIP, item.id(), slot, null);
    }

    private boolean command(Scene scene, String npc, Line line) {
        String command = CnpcText.ownCommand(line.param());
        if (!step(scene, npc, line, Action.COMMAND, command, null, null)) return false;
        CnpcDialogs.checkCommand(line.param(), command, "Lines", export.items, scene.notes);
        return true;
    }

    private boolean somebody(Scene scene, String npc, Line line, Action action) {
        String who = line.param().isEmpty() || line.param().equalsIgnoreCase("none") ? SceneStep.NOTHING
                : line.param().equals("@p") ? SceneStep.PLAYER : export.npcNamed(line.param());
        return who != null && step(scene, npc, line, action, who, null, null);
    }

    private static boolean step(Scene scene, String npc, Line line, Action action, String value, ItemSlot slot,
                                String itemData) {
        SceneStep step = new SceneStep(line.second(), com.storynpcs.domain.common.NamespacedId.of(npc), action, value,
                slot, itemData);
        if (step.problem() != null) return false;
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("atSeconds", line.second());
        doc.put("npc", npc);
        doc.put("do", action.name());
        if (slot != null) doc.put("slot", slot.name());
        if (value != null && !value.isEmpty()) doc.put("value", value);
        scene.steps.add(doc);
        return true;
    }
}

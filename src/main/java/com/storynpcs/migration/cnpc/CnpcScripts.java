package com.storynpcs.migration.cnpc;

import com.storynpcs.domain.script.ScriptDefinition;
import com.storynpcs.script.ScriptHost;
import net.minecraft.nbt.CompoundTag;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Scripts. They are taken over as they are and run with the names that
 * CustomNPCs gave things, see {@code storynpcs/scripts/customnpcs.js}.
 */
final class CnpcScripts {

    /** Everything that file may need. */
    private static final List<String> CAPABILITIES = List.of("npc.say", "npc.walk", "npc.animate", "npc.attack",
            "npc.command", "quest.start", "quest.complete", "quest.reset", "faction.progress.adjust",
            "dialogue.mark.read", "dialogue.mark.clear");
    private static final List<String> BLOCK_CAPABILITIES = java.util.stream.Stream.concat(CAPABILITIES.stream()
            .filter(name -> !List.of("npc.walk", "npc.animate", "npc.attack").contains(name)),
            java.util.stream.Stream.of("block.change")).toList();
    private static final int MAX_SCRIPTS = 8;

    /** Function of a script to the hook that runs it. */
    private static final Map<String, String> HOOKS = new LinkedHashMap<>();
    /** Functions that CustomNPCs runs and StoryNPCs has no moment for. */
    private static final Map<String, String> NO_HOOK = new LinkedHashMap<>();
    /** The same for the scripts of blocks and doors. */
    private static final Map<String, String> BLOCK_HOOKS = new LinkedHashMap<>();
    private static final Map<String, String> NO_BLOCK_HOOK = new LinkedHashMap<>();

    static {
        for (String same : List.of("init", "tick", "interact", "damaged", "target", "timer", "dialog")) HOOKS.put(same, same);
        HOOKS.put("died", "killed");
        HOOKS.put("targetLost", "target_lost");
        HOOKS.put("dialogOption", "dialog");
        NO_HOOK.put("kill", "when it kills somebody");
        NO_HOOK.put("meleeAttack", "when it hits");
        NO_HOOK.put("rangedLaunched", "when it shoots");
        NO_HOOK.put("collide", "when somebody touches it");
        NO_HOOK.put("trigger", "when a command calls it");
        NO_HOOK.put("dialogClose", "when a talk ends");
        NO_HOOK.put("role", "when its role is used");
        for (String same : List.of("init", "tick", "interact", "timer", "redstone", "clicked")) BLOCK_HOOKS.put(same, same);
        BLOCK_HOOKS.put("collide", "touch");
        BLOCK_HOOKS.put("doorToggle", "door");
        NO_BLOCK_HOOK.put("fallenUpon", "when somebody falls on it");
        NO_BLOCK_HOOK.put("neighborChanged", "when a block beside it changes");
        NO_BLOCK_HOOK.put("broken", "when somebody breaks it");
        NO_BLOCK_HOOK.put("harvested", "when somebody takes it down");
        NO_BLOCK_HOOK.put("exploded", "when it blows up");
        NO_BLOCK_HOOK.put("rainFilled", "when rain falls on it");
        NO_BLOCK_HOOK.put("trigger", "when a command calls it");
    }

    private static final Pattern FUNCTION = Pattern.compile("\\bfunction\\s+([A-Za-z_$][\\w$]*)|\\b([A-Za-z_$][\\w$]*)\\s*[:=]\\s*function\\b");
    private static final Pattern CALL = Pattern.compile("\\.\\s*([A-Za-z_$][\\w$]*)\\s*\\(");
    private static final Pattern JAVA = Pattern.compile("Java\\s*\\.\\s*type\\s*\\(\\s*[\"']([^\"']+)[\"']");
    private static final Pattern COMMENTS_AND_TEXTS = Pattern.compile(
            "//[^\\n]*|/\\*.*?\\*/|\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*'", Pattern.DOTALL);
    private static final Pattern COMMAND = Pattern.compile("(?:noppes(?!\\s+scene\\s+(?:start|reset|stop)\\s)|customnpcs|kamkeel)\\s+\\w+[^\"'\\n]{0,40}");

    /** What JavaScript itself has. */
    private static final Set<String> LANGUAGE = Set.of("abs", "apply", "bind", "call", "ceil", "charAt", "charCodeAt",
            "concat", "endsWith", "entries", "every", "exec", "filter", "find", "findIndex", "floor", "forEach",
            "fromCharCode", "getDate", "getDay", "getFullYear", "getHours", "getMinutes", "getMonth", "getSeconds",
            "getTime", "hasOwnProperty", "includes", "indexOf", "isArray", "join", "keys", "lastIndexOf", "length",
            "log", "map", "match", "max", "min", "now", "parse", "pop", "pow", "push", "random", "reduce", "repeat",
            "replace", "reverse", "round", "set", "shift", "sin", "cos", "tan", "atan2", "atan", "slice", "some", "sort",
            "splice", "split", "sqrt", "startsWith", "stringify", "substr", "substring", "test", "toFixed",
            "toLowerCase", "toString", "toUpperCase", "trim", "type", "Instance", "unshift", "valueOf", "values");

    private final CnpcExport export;
    /** Source of each script to its definition; NPCs with the same script share it. */
    private final Map<String, CnpcTranslator.Output> bySource = new LinkedHashMap<>();

    CnpcScripts(CnpcExport export) {
        this.export = export;
    }

    List<CnpcTranslator.Output> all() {
        return List.copyOf(bySource.values());
    }

    /** The scripts of one NPC, as ids; what is lost of a script is told with the script. */
    List<String> of(CompoundTag npc, CnpcNotes notes) {
        return of(npc, npc.getStringOr("Name", ""), false, notes);
    }

    /** The scripts of a placed block or door. */
    List<String> ofBlock(CompoundTag block, CnpcNotes notes) {
        return of(block, "block", true, notes);
    }

    private List<String> of(CompoundTag npc, String owner, boolean block, CnpcNotes notes) {
        List<String> ids = new ArrayList<>();
        String language = npc.getStringOr("ScriptLanguage", "").trim();
        for (CompoundTag script : CnpcNbt.compounds(npc, "Scripts")) {
            StringBuilder source = new StringBuilder();
            String name = owner;
            boolean own = !script.getStringOr("Script", "").isBlank();
            List<String> missing = new ArrayList<>();
            for (CompoundTag shared : CnpcNbt.compounds(script, "ScriptList")) {
                String file = shared.getStringOr("Line", "").trim();
                String text = file.isEmpty() ? "" : export.scriptFile(file);
                if (text == null) {
                    missing.add(file);
                } else if (!text.isBlank()) {
                    source.append("// from ").append(file.replaceAll("[\\r\\n]", " ")).append('\n')
                            .append(text.strip()).append("\n\n");
                    if (!own) name = CnpcFolder.baseName(file);
                }
            }
            if (own) source.append(script.getStringOr("Script", "").strip()).append('\n');
            missing.forEach(file -> notes.lost("Scripts", "the shared script " + file
                    + ", which is not in the folder scripts"));
            String text = source.toString().replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ");
            if (text.isBlank()) continue;
            if (!language.isEmpty() && !language.toLowerCase(Locale.ROOT).matches(".*(ecma|java)script.*|graal.*|nashorn")) {
                notes.lost("Scripts", "its scripts, which are written in " + language + ": only JavaScript runs here");
                return ids;
            }
            if (text.getBytes(StandardCharsets.UTF_8).length > ScriptDefinition.MAX_SOURCE_BYTES) {
                notes.lost("Scripts", "a script that is longer than " + ScriptDefinition.MAX_SOURCE_BYTES / 1024 + " KB");
                continue;
            }
            CnpcTranslator.Output output = script(name, text, !npc.contains("ScriptEnabled")
                    || npc.getBooleanOr("ScriptEnabled", false), block);
            if (output == null) continue;
            String id = (String) output.document().get("id");
            if (ids.contains(id)) continue;
            if (ids.size() == MAX_SCRIPTS) {
                notes.lost("Scripts", "all scripts after the first " + MAX_SCRIPTS);
                break;
            }
            ids.add(id);
        }
        if (!ids.isEmpty()) notes.kept("Scripts", "scripts");
        return ids;
    }

    /** Null for a script that an earlier try could not use. */
    private CnpcTranslator.Output script(String name, String source, boolean enabled, boolean block) {
        String key = enabled + (block ? "block" : "") + source;
        // From what it says, so that a later import knows it again and never takes another script for it.
        String id = CnpcText.id("script_" + CnpcText.slug(name) + "_" + String.format("%06x", key.hashCode() & 0xFFFFFF));
        String title = "Script of " + (name.isBlank() ? "an NPC" : block && name.equals("block") ? "a block" : CnpcText.said(name).trim());
        String place = "script/" + id;
        if (export.isLeftOut(place)) return null;
        return bySource.computeIfAbsent(key, k -> {
            CnpcNotes notes = new CnpcNotes();
            notes.kept("Script", "a script");
            Set<String> hooks = new LinkedHashSet<>();
            Set<String> functions = functions(source);
            (block ? BLOCK_HOOKS : HOOKS).forEach((function, hook) -> {
                if (functions.contains(function)) hooks.add(hook);
            });
            String problem = ScriptHost.problemWith(source);
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("schemaVersion", ScriptDefinition.SCHEMA_VERSION);
            doc.put("id", id);
            doc.put("dialect", ScriptDefinition.Dialect.CUSTOMNPCS.name().toLowerCase(Locale.ROOT));
            doc.put("enabled", enabled && problem == null);
            doc.put("hooks", List.copyOf(hooks));
            doc.put("capabilities", block ? BLOCK_CAPABILITIES : CAPABILITIES);
            doc.put("source", source);
            if (problem != null) {
                notes.lost("Script", "it is switched off, because this game cannot read it: " + problem);
            } else {
                losses(source, functions, block ? NO_BLOCK_HOOK : NO_HOOK, notes);
            }
            return new CnpcTranslator.Output("script", place, title, doc, notes.list());
        });
    }

    private static Set<String> functions(String source) {
        Set<String> names = new TreeSet<>();
        FUNCTION.matcher(plain(source)).results().forEach(m -> names.add(m.group(1) != null ? m.group(1) : m.group(2)));
        return names;
    }

    private static String plain(String source) {
        return COMMENTS_AND_TEXTS.matcher(source).replaceAll(found ->
                found.group().startsWith("/") ? " " : "\"\"");
    }

    /** What the script does that has no effect here, as far as reading it can tell. */
    private static void losses(String source, Set<String> functions, Map<String, String> noHook,
                               CnpcNotes notes) {
        String plain = plain(source);
        noHook.forEach((function, when) -> {
            if (functions.contains(function)) notes.lost(function, "its function " + function + " never runs (" + when + ")");
        });
        Set<String> strange = new TreeSet<>();
        CALL.matcher(plain).results().map(found -> found.group(1)).filter(name -> !Known.CALLS.contains(name)
                && !LANGUAGE.contains(name) && !functions.contains(name)).forEach(strange::add);
        if (!strange.isEmpty()) {
            notes.lost("Script", "it stops where it calls " + String.join(", ", strange)
                    + ", which StoryNPCs does not have");
        }
        if (plain.contains("setCanceled")) {
            notes.lost("setCanceled", "it cannot prevent things with setCanceled: it runs after they happened");
        }
        if (Pattern.compile("\\.\\s*(damage|damageSource|droppedItems|expDropped)\\b(?!\\s*\\()").matcher(plain).find()) {
            notes.lost("damage", "it asks how much damage was done or what is dropped, which it cannot know here");
        }
        Set<String> classes = new TreeSet<>();
        JAVA.matcher(source).results().map(found -> found.group(1)).filter(name -> !name.endsWith(".NpcAPI"))
                .forEach(classes::add);
        if (!classes.isEmpty()) {
            notes.lost("Java", "it uses parts of Java, which scripts may not do here: " + String.join(", ", classes));
        }
        COMMAND.matcher(source).results().map(MatchResult::group).distinct().limit(5).forEach(command ->
                notes.lost("Script", "it runs the command \"" + command.trim() + "\", which needs CustomNPCs"));
    }

    /** Names of functions that scripts may call; read when the first script is imported. */
    private static final class Known {
        static final Set<String> CALLS = FUNCTION.matcher(ScriptHost.layerSource()).results()
                .map(found -> found.group(2)).filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
}

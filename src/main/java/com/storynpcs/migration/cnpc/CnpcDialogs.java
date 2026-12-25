package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Dialogs become conversations. In CustomNPCs every line is a dialog of its own
 * that any other can lead to; a StoryNPCs conversation holds its lines
 * together. So a dialog starts a conversation when something asks for it by
 * itself (an NPC opens it, a condition looks whether it was read, several
 * conversations lead to it), and is a line of the conversation that leads to it
 * otherwise. No dialog is copied.
 */
final class CnpcDialogs {

    private static final int GREY = 0xE0E0E0;

    private final CnpcExport export;
    /** Every dialog to the one that starts its conversation. */
    private final Map<Integer, Integer> starts = new TreeMap<>();
    /** Dialog to the "read these dialogs" quests that count it. */
    private final Map<Integer, Set<Integer>> countedBy = new HashMap<>();

    CnpcDialogs(CnpcExport export) {
        this.export = export;
        export.quests.forEach((quest, document) -> {
            if (document.tag().getIntOr("Type", 0) == 1) {
                CnpcNbt.ints(document.tag(), "QuestDialogs").values()
                        .forEach(dialog -> countedBy.computeIfAbsent(dialog, d -> new TreeSet<>()).add(quest));
            }
        });
        group(askedFor());
    }

    private Set<Integer> askedFor() {
        Set<Integer> asked = new TreeSet<>();
        List<CompoundTag> conditions = new ArrayList<>();
        for (var npc : export.npcs.values()) {
            asked.addAll(slots(npc.tag()).values());
            conditions.add(npc.tag().getCompoundOrEmpty("VisibleAvailability"));
        }
        export.dialogs.values().forEach(dialog -> conditions.add(dialog.tag()));
        for (CompoundTag condition : conditions) {
            for (String n : List.of("", "2", "3", "4")) {
                if (condition.getIntOr("AvailabilityDialog" + n, 0) != 0) {
                    asked.add(CnpcNbt.number(condition, "AvailabilityDialog" + n + "Id", -1));
                }
            }
        }
        asked.retainAll(export.dialogs.keySet());
        return asked;
    }

    private void group(Set<Integer> asked) {
        Map<Integer, Set<Integer>> leadsTo = new TreeMap<>();
        Set<Integer> reached = new TreeSet<>();
        export.dialogs.forEach((id, document) -> {
            Set<Integer> targets = new LinkedHashSet<>();
            for (CompoundTag option : options(document.tag())) {
                int target = option.getIntOr("Dialog", 0);
                if (option.getIntOr("OptionType", 0) == 1 && target != id && export.dialogs.containsKey(target)) {
                    targets.add(target);
                }
            }
            leadsTo.put(id, targets);
            reached.addAll(targets);
        });
        Set<Integer> leaders = new TreeSet<>(asked);
        leadsTo.keySet().stream().filter(id -> !reached.contains(id)).forEach(leaders::add);
        while (true) {
            starts.clear();
            leaders.forEach(leader -> starts.put(leader, leader));
            Set<Integer> shared = new TreeSet<>();
            for (int leader : leaders) {
                List<Integer> open = new ArrayList<>(List.of(leader));
                while (!open.isEmpty()) {
                    for (int target : leadsTo.get(open.removeLast())) {
                        Integer owner = starts.putIfAbsent(target, leader);
                        if (owner == null) open.add(target);
                        else if (owner != leader && !leaders.contains(target)) shared.add(target);
                    }
                }
            }
            if (!shared.isEmpty()) {
                leaders.addAll(shared);
                continue;
            }
            // Dialogs that only lead to each other: any of them can be the start.
            var forgotten = leadsTo.keySet().stream().filter(id -> !starts.containsKey(id)).findFirst();
            if (forgotten.isEmpty()) return;
            leaders.add(forgotten.get());
        }
    }

    /** The dialogs an NPC has, by slot. */
    static Map<Integer, Integer> slots(CompoundTag npc) {
        Map<Integer, Integer> slots = new TreeMap<>();
        for (CompoundTag slot : CnpcNbt.compounds(npc, "NPCDialogOptions")) {
            CompoundTag option = slot.get("NPCDialog") instanceof CompoundTag ? slot.getCompoundOrEmpty("NPCDialog")
                    : slot.get("Option") instanceof CompoundTag ? slot.getCompoundOrEmpty("Option") : slot;
            int number = slot.contains("DialogSlot") ? slot.getIntOr("DialogSlot", 0)
                    : slot.contains("OptionSlot") ? slot.getIntOr("OptionSlot", 0) : slot.getIntOr("Slot", 0);
            int dialog = CnpcNbt.number(option, "Dialog", -1);
            if (dialog >= 0) slots.put(number, dialog);
        }
        return slots;
    }

    private static List<CompoundTag> options(CompoundTag dialog) {
        Map<Integer, CompoundTag> ordered = new TreeMap<>();
        CnpcNbt.compounds(dialog, "Options").forEach(entry ->
                ordered.put(entry.getIntOr("OptionSlot", 0), entry.getCompoundOrEmpty("Option")));
        return List.copyOf(ordered.values());
    }

    /** One conversation for each dialog that starts one. */
    List<CnpcTranslator.Output> translate() {
        Map<Integer, List<Integer>> groups = new TreeMap<>();
        starts.forEach((dialog, leader) -> groups.computeIfAbsent(leader, l -> new ArrayList<>()).add(dialog));
        List<CnpcTranslator.Output> out = new ArrayList<>();
        groups.forEach((leader, dialogs) -> {
            CnpcNotes notes = new CnpcNotes();
            CompoundTag first = export.dialogs.get(leader).tag();
            Map<String, Object> graph = new LinkedHashMap<>();
            graph.put("schemaVersion", 1);
            graph.put("id", CnpcText.dialogId(leader));
            String title = first.getStringOr("DialogTitle", "").trim();
            graph.put("title", title.isEmpty() ? "Dialog " + leader : title);
            graph.put("entryNodeId", node(leader));
            graph.put("availability", CnpcConditions.read(first, export, notes));
            Map<String, Object> nodes = new LinkedHashMap<>();
            nodes.put(node(leader), line(leader, leader, notes));
            for (int dialog : dialogs) {
                if (dialog != leader) nodes.put(node(dialog), line(dialog, leader, notes));
            }
            graph.put("nodes", nodes);
            notes.kept("DialogText", dialogs.size() == 1 ? "a line of the conversation"
                    : dialogs.size() + " lines of the conversation");
            out.add(new CnpcTranslator.Output("dialogue", export.dialogs.get(leader).path(),
                    CnpcExport.title("Dialog", leader, first, "DialogTitle"), graph, notes.list()));
        });
        return out;
    }

    private Map<String, Object> line(int id, int leader, CnpcNotes all) {
        CompoundTag tag = export.dialogs.get(id).tag();
        CnpcNotes notes = new CnpcNotes();
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("id", node(id));
        node.put("text", CnpcText.said(tag.getStringOr("DialogText", "")));
        String sound = tag.getStringOr("DialogSound", "").trim();
        if (CnpcText.isId(sound)) {
            node.put("sound", sound);
            customSound(sound, "DialogSound", notes);
        }
        List<Map<String, Object>> actions = new ArrayList<>();
        int quest = CnpcNbt.number(tag, "DialogQuest", -1);
        if (quest >= 0) {
            if (export.hasQuest(quest)) actions.add(CnpcConditions.action("START_QUEST", CnpcText.questId(quest), ""));
            else notes.lost("DialogQuest", "the start of quest " + quest + ", which was not found");
        }
        for (int counting : countedBy.getOrDefault(id, Set.of())) {
            actions.add(CnpcConditions.action("ADVANCE_QUEST", CnpcText.questId(counting), CnpcQuests.dialogTask(id)));
        }
        command(tag.getStringOr("DialogCommand", ""), "DialogCommand", notes, actions);
        CnpcConditions.factionPoints(tag, export, notes, (faction, points) ->
                actions.add(CnpcConditions.action("ADJUST_FACTION", faction, String.valueOf(points))));
        node.put("actions", actions);
        CnpcConditions.mail(tag.getCompoundOrEmpty("DialogMail"), "DialogMail", notes);
        if (tag.getBooleanOr("DialogDisableEsc", false)) {
            notes.lost("DialogDisableEsc", "\"cannot be closed with Escape\"");
        }
        if (tag.getBooleanOr("DialogHideNPC", false)) notes.ignored("DialogHideNPC", "the look of the dialog window");
        if (tag.getBooleanOr("DialogShowWheel", false)) notes.ignored("DialogShowWheel", "the look of the dialog window");

        List<Map<String, Object>> answers = new ArrayList<>();
        for (CompoundTag option : options(tag)) {
            Map<String, Object> answer = answer(id, leader, option, notes);
            if (answer != null) answers.add(answer);
        }
        node.put("options", answers);
        for (var note : notes.list()) {
            String key = note.fieldPath().substring("cnpc:".length());
            if (note.action() == com.storynpcs.migration.FieldMappingRegistry.Action.UNSUPPORTED) {
                all.lost(key, id == leader ? note.note()
                        : CnpcExport.title("in dialog", id, tag, "DialogTitle") + ": " + note.note());
            } else if (note.action() == com.storynpcs.migration.FieldMappingRegistry.Action.IGNORED) {
                all.ignored(key, note.note());
            }
        }
        return node;
    }

    private Map<String, Object> answer(int id, int leader, CompoundTag option, CnpcNotes notes) {
        String title = CnpcText.said(option.getStringOr("Title", "")).trim();
        if (title.isEmpty()) title = "...";
        String shown = CnpcNbt.hasNumber(option, "DialogColor") && option.getIntOr("DialogColor", 0) != GREY
                ? CnpcText.colored(title, option.getIntOr("DialogColor", 0)) : title;
        List<Map<String, Object>> conditions = List.of();
        List<Map<String, Object>> actions = new ArrayList<>();
        String target = node(id);
        switch (option.getIntOr("OptionType", 0)) {
            case 0 -> actions.add(CnpcConditions.action("CLOSE_DIALOGUE", "", ""));
            case 1 -> {
                int dialog = CnpcNbt.number(option, "Dialog", -1);
                if (!export.dialogs.containsKey(dialog)) {
                    if (!export.hasDialog(dialog)) {
                        notes.lost("Options", "the answer \"" + title + "\", because it leads to dialog " + dialog
                                + ", which was not found");
                        return null;
                    }
                    actions.add(CnpcConditions.action("OPEN_DIALOGUE", CnpcText.dialogId(dialog), ""));
                } else if (starts.get(dialog) == leader) {
                    target = node(dialog);
                    // The conversation of its own start is open already, so only a way back needs its conditions.
                    conditions = CnpcConditions.read(export.dialogs.get(dialog).tag(), export, notes);
                } else {
                    actions.add(CnpcConditions.action("OPEN_DIALOGUE", CnpcText.dialogId(starts.get(dialog)), ""));
                }
            }
            case 3 -> {
                actions.add(CnpcConditions.action("OPEN_ROLE", "auto", ""));
                actions.add(CnpcConditions.action("CLOSE_DIALOGUE", "", ""));
            }
            case 4 -> {
                command(option.getStringOr("DialogCommand", ""), "Options", notes, actions);
                actions.add(CnpcConditions.action("CLOSE_DIALOGUE", "", ""));
            }
            default -> {
                return null; // switched off in CustomNPCs too
            }
        }
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("text", shown);
        answer.put("targetNodeId", target);
        answer.put("conditions", conditions);
        answer.put("actions", actions);
        return answer;
    }

    private void command(String command, String key, CnpcNotes notes, List<Map<String, Object>> actions) {
        String converted = CnpcText.command(command);
        if (converted.isEmpty()) return;
        actions.add(CnpcConditions.action("EXECUTE_COMMAND", converted, ""));
        checkCommand(command, converted, key, export.items, notes);
    }

    /** Commands are copied as they are; tells which ones do nothing here until somebody changes them. */
    static void checkCommand(String original, String converted, String key, CnpcItemReader game, CnpcNotes notes) {
        if (CnpcText.needsCustomNpcs(converted)) {
            notes.lost(key, "the command \"" + original.trim() + "\", which needs CustomNPCs: it was copied, but "
                    + "change it or take it out");
        } else if (!game.understands(converted)) {
            notes.lost(key, "the command \"" + original.trim() + "\", which this Minecraft version does not "
                    + "understand: it was copied, but change it");
        }
    }

    static void customSound(String sound, String key, CnpcNotes notes) {
        if (sound.startsWith("customnpcs:")) {
            notes.lost(key, "the sound " + sound + " is part of CustomNPCs and stays silent without that mod");
        }
    }

    private static String node(int dialog) {
        return "dialog_" + dialog;
    }
}

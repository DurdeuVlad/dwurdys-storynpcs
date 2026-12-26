package com.storynpcs.migration.cnpc;

import com.storynpcs.domain.quest.QuestTargets;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Quests: what is asked for becomes objectives, and the NPC that ends the quest is talked to last. */
final class CnpcQuests {

    private static final int MOST_ITEMS = 10_000;

    private CnpcQuests() {}

    /** The objective that reading a dialog fulfils. */
    static String dialogTask(int dialog) {
        return "dialog_" + dialog;
    }

    static List<CnpcTranslator.Output> translate(CnpcExport export) {
        List<CnpcTranslator.Output> out = new ArrayList<>();
        export.quests.forEach((id, document) -> out.add(translate(id, document, export)));
        return out;
    }

    private static CnpcTranslator.Output translate(int id, CnpcExport.Document document, CnpcExport export) {
        CompoundTag tag = document.tag();
        CnpcNotes notes = new CnpcNotes();
        Map<String, Object> quest = new LinkedHashMap<>();
        quest.put("schemaVersion", 1);
        quest.put("id", CnpcText.questId(id));
        String title = CnpcText.said(tag.getStringOr("Title", "")).trim();
        quest.put("title", title.isEmpty() ? "Quest " + id : title);
        quest.put("description", CnpcText.said(tag.getStringOr("Text", "")));
        if (!tag.getStringOr("CompleteText", "").isBlank()) {
            quest.put("completionText", CnpcText.said(tag.getStringOr("CompleteText", "")));
        }
        if (!document.category().isBlank()) quest.put("category", document.category());
        int repeat = tag.getIntOr("QuestRepeat", 0);
        quest.put("repeatType", switch (repeat) {
            case 1 -> "REPEATABLE";
            case 2, 4 -> "DAILY";
            case 3, 5 -> "WEEKLY";
            default -> "NORMAL";
        });
        if (repeat == 2 || repeat == 3) {
            notes.lost("QuestRepeat", "it can be repeated after a real " + (repeat == 2 ? "day" : "week")
                    + ", not after one in Minecraft time");
        }
        quest.put("objectives", objectives(tag, export, notes));
        quest.put("rewards", rewards(tag, export, notes));
        CnpcConditions.mail(tag.getCompoundOrEmpty("QuestMail"), "QuestMail", notes);
        return new CnpcTranslator.Output("quest", document.path(),
                CnpcExport.title("Quest", id, tag, "Title"), quest, notes.list());
    }

    private static List<Map<String, Object>> objectives(CompoundTag tag, CnpcExport export, CnpcNotes notes) {
        List<Map<String, Object>> out = new ArrayList<>();
        switch (tag.getIntOr("Type", 0)) {
            case 0 -> {
                boolean anyData = tag.getBooleanOr("IgnoreNBT", false);
                boolean anyDamage = tag.getBooleanOr("IgnoreDamage", false);
                List<CnpcItem> wanted = new ArrayList<>();
                for (CnpcItem item : CnpcNbt.items(tag, "Items", export.items).values()) {
                    CnpcItem asked = anyData ? item.plain() : item;
                    if (!item.known()) {
                        notes.lost("Items", "the wanted item " + item.id() + ", which no installed mod has");
                        continue;
                    }
                    if (anyDamage && asked.data().contains("minecraft:damage")) asked = asked.plain();
                    int same = -1;
                    for (int i = 0; i < wanted.size(); i++) {
                        if (wanted.get(i).sameItem(asked)) same = i;
                    }
                    if (same < 0) wanted.add(asked);
                    else wanted.set(same, asked.withCount(asked.count() + wanted.get(same).count()));
                }
                for (CnpcItem item : wanted) {
                    Map<String, Object> objective = objective("item_" + (out.size() + 1), "COLLECT_ITEM", item.id(),
                            Math.min(item.count(), MOST_ITEMS), "");
                    objective.put("consume", !tag.getBooleanOr("LeaveItems", false));
                    if (!item.data().isEmpty()) objective.put("itemData", item.data());
                    out.add(objective);
                }
            }
            case 1 -> {
                for (int dialog : CnpcNbt.ints(tag, "QuestDialogs").values()) {
                    if (!export.dialogs.containsKey(dialog)) {
                        notes.lost("QuestDialogs", "reading dialog " + dialog + ", which was not found");
                        continue;
                    }
                    String name = export.dialogs.get(dialog).tag().getStringOr("DialogTitle", "").trim();
                    out.add(objective(dialogTask(dialog), "CUSTOM", CnpcText.dialogId(dialog), 1,
                            "Talk about: " + (name.isEmpty() ? "dialog " + dialog : name)));
                }
            }
            case 2, 4 -> {
                for (CompoundTag target : CnpcNbt.compounds(tag, "QuestDialogs")) {
                    String name = target.getStringOr("Slot", "").trim();
                    int count = Math.max(1, target.getIntOr("Value", 0));
                    String wanted = CnpcText.entityType(name);
                    if (wanted == null) wanted = export.npcNamed(name);
                    if (wanted == null) {
                        notes.lost("QuestDialogs", "defeating " + count + " \"" + name + "\": "
                                + (name.equals("Player") ? "StoryNPCs cannot count players"
                                : "no imported NPC has that name"));
                    } else {
                        out.add(objective("kill_" + (out.size() + 1), "KILL_ENTITY", wanted, count, ""));
                    }
                }
                if (tag.getIntOr("Type", 0) == 4) {
                    notes.lost("Type", "\"counts for everybody nearby\": only the player who defeats it gets the point");
                }
            }
            case 3 -> {
                for (String key : List.of("QuestLocation", "QuestLocation2", "QuestLocation3")) {
                    String place = tag.getStringOr(key, "").trim();
                    if (place.isEmpty()) continue;
                    out.add(objective("place_" + (out.size() + 1), "VISIT_LOCATION", QuestTargets.PLACE_PREFIX + place, 1, ""));
                    if (!export.hasPlace(place)) {
                        notes.lost(key, "where the place \"" + place + "\" is: no block that marks it was found. "
                                + "Players can finish the quest once a Quest Location block has that name");
                    }
                }
            }
            case 5 -> {
                for (CompoundTag task : CnpcNbt.compounds(tag, "QuestManual")) {
                    String name = task.getStringOr("Slot", "").trim();
                    if (name.isEmpty()) continue;
                    out.add(objective("task_" + (out.size() + 1), "CUSTOM", name, Math.max(1, task.getIntOr("Value", 0)), name));
                }
                notes.lost("QuestManual", "whatever counts its tasks: a script or command of CustomNPCs did that. Use "
                        + "/storynpcs quest progress, or a conversation");
            }
            default -> notes.lost("Type", "what has to be done: StoryNPCs does not know this kind of quest");
        }
        String npc = tag.getStringOr("CompleterNpc", "").trim();
        boolean handedIn = tag.getIntOr("QuestCompletion", 0) == 0;
        String known = handedIn ? export.npcNamed(npc) : null;
        if (known != null) {
            out.add(objective("report", "TALK_TO_NPC", known, 1, ""));
        } else if (handedIn && !npc.isEmpty()) {
            notes.lost("CompleterNpc", "handing it in to \"" + npc + "\", who is not among the imported NPCs: it now "
                    + "ends as soon as everything is done");
        }
        if (out.isEmpty()) {
            out.add(objective("task_1", "CUSTOM", "task", 1, "Not set up yet"));
            notes.lost("Items", "something to do: open the quest and add an objective");
        }
        return out;
    }

    private static Map<String, Object> objective(String id, String type, String target, int count, String text) {
        Map<String, Object> objective = new LinkedHashMap<>();
        objective.put("id", id);
        objective.put("type", type);
        objective.put("target", target);
        objective.put("requiredCount", count);
        objective.put("description", CnpcText.said(text));
        return objective;
    }

    private static List<Map<String, Object>> rewards(CompoundTag tag, CnpcExport export, CnpcNotes notes) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (tag.getIntOr("RewardExp", 0) > 0) out.add(reward("EXPERIENCE", "xp", tag.getIntOr("RewardExp", 0)));
        var items = CnpcNbt.items(tag, "Rewards", export.items).values();
        for (CnpcItem item : items) {
            if (!item.known()) {
                notes.lost("Rewards", "the reward " + item.id() + ", which no installed mod has");
                continue;
            }
            Map<String, Object> reward = reward("ITEM", item.id(), item.count());
            if (!item.data().isEmpty()) reward.put("itemData", item.data());
            out.add(reward);
        }
        if (tag.getBooleanOr("RandomReward", false) && items.size() > 1) {
            notes.lost("RandomReward", "\"one random reward\": players now get all " + items.size() + " of them");
        }
        CnpcConditions.factionPoints(tag.getCompoundOrEmpty("QuestFactionPoints"), export, notes,
                (faction, points) -> out.add(reward("FACTION_POINTS", faction, points)));
        String command = CnpcText.command(tag.getStringOr("QuestCommand", ""));
        if (!command.isEmpty()) {
            out.add(reward("COMMAND", command, 1));
            CnpcDialogs.checkCommand(tag.getStringOr("QuestCommand", ""), command, "QuestCommand", export.items, notes);
        }
        int next = CnpcNbt.number(tag, "NextQuestId", -1);
        if (next >= 0) {
            if (export.hasQuest(next)) {
                out.add(reward("COMMAND", "storynpcs quest start " + CnpcText.questId(next) + " %player%", 1));
            } else {
                notes.lost("NextQuestId", "the next quest, " + next + ", which was not found");
            }
        }
        return out;
    }

    private static Map<String, Object> reward(String type, String target, int amount) {
        Map<String, Object> reward = new LinkedHashMap<>();
        reward.put("type", type);
        reward.put("target", target);
        reward.put("amount", amount);
        return reward;
    }
}

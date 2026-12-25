package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** "Availability" in CustomNPCs: when a dialog can be opened or an NPC can be seen. */
final class CnpcConditions {

    private static final String[] MORE = {"", "2", "3", "4"};

    private CnpcConditions() {}

    /** All conditions have to be met, in both mods. */
    static List<Map<String, Object>> read(CompoundTag tag, CnpcExport export, CnpcNotes notes) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String n : MORE) {
            quest(tag, "AvailabilityQuest" + n, export, notes, out);
        }
        for (String n : MORE) {
            int rule = tag.getIntOr("AvailabilityDialog" + n, 0);
            int id = CnpcNbt.number(tag, "AvailabilityDialog" + n + "Id", -1);
            if (rule == 0 || id < 0) continue;
            if (!export.hasDialog(id)) {
                notes.lost("AvailabilityDialog" + n, "a condition about dialog " + id + ", which was not found");
            } else {
                out.add(condition("DIALOGUE_SEEN", CnpcText.dialogId(id), "==", rule == 1 ? "true" : "false"));
            }
        }
        for (String n : List.of("", "2")) {
            faction(tag, "AvailabilityFaction" + n, export, notes, out);
        }
        for (String n : List.of("", "2")) {
            String objective = tag.getStringOr("AvailabilityScoreboard" + n + "Objective", "").trim();
            if (objective.isEmpty()) continue;
            String operator = switch (tag.getIntOr("AvailabilityScoreboard" + n + "Type", 0)) {
                case 0 -> "<";
                case 2 -> ">";
                default -> "==";
            };
            out.add(condition("SCOREBOARD", objective, operator,
                    String.valueOf(CnpcNbt.number(tag, "AvailabilityScoreboard" + n + "Value", 1))));
        }
        switch (tag.getIntOr("AvailabilityDayTime", 0)) {
            case 1 -> out.add(condition("TIME_OF_DAY", "NIGHT", "==", ""));
            case 2 -> out.add(condition("TIME_OF_DAY", "DAY", "==", ""));
            default -> { }
        }
        if (tag.getIntOr("AvailabilityMinPlayerLevel", 0) > 0) {
            out.add(condition("PLAYER_LEVEL", "LEVEL", ">=",
                    String.valueOf(tag.getIntOr("AvailabilityMinPlayerLevel", 0))));
        }
        return out;
    }

    private static void quest(CompoundTag tag, String key, CnpcExport export, CnpcNotes notes,
                              List<Map<String, Object>> out) {
        int rule = tag.getIntOr(key, 0);
        int id = CnpcNbt.number(tag, key + "Id", -1);
        if (rule == 0 || id < 0) return;
        if (!export.hasQuest(id)) {
            notes.lost(key, "a condition about quest " + id + ", which was not found");
            return;
        }
        String quest = CnpcText.questId(id);
        switch (rule) {
            case 1 -> out.add(condition("QUEST_STATUS", quest, "==", "COMPLETED"));
            case 2 -> out.add(condition("QUEST_STATUS", quest, "!=", "COMPLETED"));
            case 3 -> out.add(condition("QUEST_STATUS", quest, "==", "IN_PROGRESS"));
            case 4 -> out.add(condition("QUEST_STATUS", quest, "!=", "IN_PROGRESS"));
            case 5 -> {
                out.add(condition("QUEST_STATUS", quest, "==", "IN_PROGRESS"));
                notes.lost(key, "\"only when quest " + id + " is ready to hand in\": it now opens as soon as "
                        + "the quest is taken");
            }
            case 6 -> {
                var document = export.quests.get(id);
                boolean repeatable = document != null && document.tag().getIntOr("QuestRepeat", 0) != 0;
                out.add(repeatable ? condition("QUEST_STATUS", quest, "!=", "IN_PROGRESS")
                        : condition("QUEST_STATUS", quest, "==", "NOT_STARTED"));
            }
            default -> notes.lost(key, "a condition about quest " + id + " that StoryNPCs does not know");
        }
    }

    private static void faction(CompoundTag tag, String key, CnpcExport export, CnpcNotes notes,
                                List<Map<String, Object>> out) {
        int rule = tag.getIntOr(key, 0);
        int id = CnpcNbt.number(tag, key + "Id", -1);
        if (rule == 0 || id < 0) return;
        if (!export.hasFaction(id)) {
            notes.lost(key, "a condition about faction " + id + ", which was not found");
            return;
        }
        int stance = tag.getIntOr(key + "Stance", 0);
        String faction = CnpcText.factionId(id);
        if (rule == 1) {
            out.add(condition("FACTION_STANDING", faction, "==",
                    stance == 0 ? "FRIENDLY" : stance == 1 ? "NEUTRAL" : "HOSTILE"));
            return;
        }
        CnpcExport.Faction known = export.faction(id);
        if (known == null || stance == 1) {
            notes.lost(key, "the condition \"not " + (stance == 0 ? "friendly" : stance == 1 ? "neutral" : "hostile")
                    + " with faction " + id + "\"");
        } else if (stance == 0) {
            out.add(condition("FACTION_POINTS", faction, "<", String.valueOf(known.friendly())));
        } else {
            out.add(condition("FACTION_POINTS", faction, ">=", String.valueOf(known.neutral())));
        }
    }

    static Map<String, Object> condition(String type, String target, String operator, String value) {
        Map<String, Object> condition = new LinkedHashMap<>();
        condition.put("type", type);
        condition.put("target", target);
        condition.put("operator", operator);
        condition.put("value", value);
        return condition;
    }

    static Map<String, Object> action(String type, String target, String value) {
        Map<String, Object> action = new LinkedHashMap<>();
        action.put("type", type);
        action.put("target", target);
        action.put("value", value);
        return action;
    }

    /** {@code OptionFactions1/2}: points given or taken; {@code add} gets the faction id and the signed amount. */
    static void factionPoints(CompoundTag tag, CnpcExport export, CnpcNotes notes,
                              java.util.function.BiConsumer<String, Integer> add) {
        for (int n = 1; n <= 2; n++) {
            int id = CnpcNbt.number(tag, "OptionFactions" + n, -1);
            int points = tag.getIntOr("OptionFaction" + n + "Points", 0);
            if (id < 0 || points <= 0) continue;
            if (!export.hasFaction(id)) {
                notes.lost("OptionFactions" + n, points + " points for faction " + id + ", which was not found");
                continue;
            }
            add.accept(CnpcText.factionId(id), tag.getBooleanOr("DecreaseFaction" + n + "Points", false) ? -points : points);
        }
    }

    static void mail(CompoundTag mail, String key, CnpcNotes notes) {
        if (!mail.getStringOr("Subject", "").isBlank() || !mail.getStringOr("Sender", "").isBlank()
                || !CnpcNbt.compounds(mail, "MailItems").isEmpty()) {
            notes.lost(key, "the letter \"" + mail.getStringOr("Subject", "").trim() + "\" that it sends");
        }
    }
}

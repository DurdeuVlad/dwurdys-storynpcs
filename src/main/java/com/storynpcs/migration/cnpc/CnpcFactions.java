package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Factions: points are counted the same way in both mods. */
final class CnpcFactions {

    private CnpcFactions() {}

    static List<CnpcTranslator.Output> translate(CnpcExport export) {
        List<CnpcTranslator.Output> out = new ArrayList<>();
        for (CnpcExport.Faction faction : List.copyOf(export.factions.values())) {
            CompoundTag tag = faction.tag();
            CnpcNotes notes = new CnpcNotes();
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("schemaVersion", 1);
            doc.put("id", CnpcText.factionId(faction.id()));
            String name = tag.getStringOr("Name", "").trim();
            doc.put("name", name.isEmpty() ? "Faction " + faction.id() : name);
            doc.put("color", tag.getIntOr("Color", 0) & 0xFFFFFF);
            doc.put("defaultPoints", CnpcNbt.number(tag, "DefaultPoints", 1000));
            int hostile = faction.neutral();
            int friendly = Math.max(faction.friendly(), hostile + 1);
            doc.put("hostileThreshold", hostile);
            doc.put("friendlyThreshold", friendly);

            Map<String, Object> enemies = new LinkedHashMap<>();
            for (CompoundTag entry : CnpcNbt.compounds(tag, "AttackFactions")) {
                int enemy = entry.getIntOr("Integer", 0);
                if (enemy != faction.id() && export.factions.containsKey(enemy)) {
                    enemies.put(CnpcText.factionId(enemy), "HOSTILE");
                }
            }
            // In CustomNPCs every NPC decides whether it fights the enemies of its faction.
            List<CompoundTag> members = export.npcs.values().stream().map(CnpcExport.Document::tag)
                    .filter(npc -> npc.getIntOr("FactionID", 0) == faction.id()).toList();
            boolean fights = members.stream().anyMatch(npc -> npc.getBooleanOr("AttackOtherFactions", false));
            if (!enemies.isEmpty() && fights) {
                doc.put("relationships", enemies);
                notes.kept("AttackFactions", "enemy factions");
                if (!members.stream().allMatch(npc -> npc.getBooleanOr("AttackOtherFactions", false))) {
                    notes.lost("AttackOtherFactions", "\"does not attack other factions\" of single NPCs: now all "
                            + "members fight its enemies");
                }
            }
            if (tag.getBooleanOr("HideFaction", false)) notes.lost("HideFaction", "\"hidden from players\"");
            if (tag.getBooleanOr("GetsAttacked", false)) notes.lost("GetsAttacked", "\"gets attacked by monsters\"");
            notes.kept("DefaultPoints", "the points a new player has");
            out.add(new CnpcTranslator.Output("faction", faction.path(), "Faction \"" + doc.get("name") + "\"",
                    doc, notes.list()));
        }
        return out;
    }
}

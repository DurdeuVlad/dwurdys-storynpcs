package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The places of {@code transport.dat}, and the NPCs that travel between them. */
final class CnpcPlaces {

    private static final int FOUND_BY_TALKING = 2;
    private static final int KNOWN_FROM_THE_START = 1;

    /** @param path the file and the number of the place in it */
    record Place(int id, int category, String path, CompoundTag tag) {

        /** Whoever comes near finds it, unless the author wants players to talk to the NPC. */
        String discovery() {
            return tag.getIntOr("Type", 0) == FOUND_BY_TALKING ? "TALK" : "NEARBY";
        }
    }

    private CnpcPlaces() {}

    static void read(CnpcExport.Document file, Map<Integer, Place> places) {
        for (CompoundTag category : CnpcNbt.compounds(file.tag(), "NPCTransportCategories")) {
            for (CompoundTag place : CnpcNbt.compounds(category, "CategoryLocations")) {
                int id = place.getIntOr("Id", 0);
                places.put(id, new Place(id, category.getIntOr("CategoryId", 0), file.path() + "#" + id, place));
            }
        }
    }

    static List<CnpcTranslator.Output> translate(CnpcExport export) {
        List<CnpcTranslator.Output> out = new ArrayList<>();
        export.places.forEach((id, place) -> {
            CompoundTag tag = place.tag();
            CnpcNotes notes = new CnpcNotes();
            Map<String, Object> doc = new LinkedHashMap<>();
            String name = CnpcText.said(tag.getStringOr("Name", "")).trim();
            doc.put("id", CnpcText.placeId(id));
            doc.put("name", name.isEmpty() ? "Place " + id : name);
            doc.put("dimensionId", tag.getStringOr("DimensionType", "").isBlank() ? "minecraft:overworld"
                    : tag.getStringOr("DimensionType", ""));
            doc.put("x", tag.getDoubleOr("PosX", 0.0));
            doc.put("y", tag.getDoubleOr("PosY", 0.0));
            doc.put("z", tag.getDoubleOr("PosZ", 0.0));
            doc.put("lockedUntilFound", tag.getIntOr("Type", 0) != KNOWN_FROM_THE_START);
            notes.kept("Name", "a place to travel to");
            notes.kept("Type", switch (tag.getIntOr("Type", 0)) {
                case KNOWN_FROM_THE_START -> "open to everybody";
                case FOUND_BY_TALKING -> "opened by talking to the NPC there";
                default -> "opened by coming near the NPC there";
            });
            out.add(new CnpcTranslator.Output("transport", place.path(),
                    CnpcExport.title("Place", id, tag, "Name"), doc, notes.list()));
        });
        return out;
    }

    /** An NPC stands at one place and brings players to the others of the same category. */
    static Map<String, Object> transporter(CnpcExport export, CompoundTag npc, CnpcNotes notes) {
        int own = CnpcNbt.number(npc, "TransporterId", -1);
        Place station = export.places.get(own);
        if (station == null) {
            notes.lost("TransporterId", own < 0 ? "its role as transporter, which was not set up"
                    : "its role as transporter: place " + own + " was not found, copy the file \"transport.dat\" too");
            return null;
        }
        List<String> others = export.places.values().stream()
                .filter(place -> place.category() == station.category() && place.id() != own)
                .map(place -> CnpcText.placeId(place.id())).toList();
        Map<String, Object> role = new LinkedHashMap<>();
        role.put("stationId", CnpcText.placeId(own));
        role.put("discovery", station.discovery());
        role.put("offeredDestinationIds", others);
        notes.kept("TransporterId", "a transporter to " + others.size() + (others.size() == 1 ? " place" : " places"));
        return role;
    }
}

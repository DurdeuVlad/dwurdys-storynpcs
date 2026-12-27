package com.storynpcs.domain.npc;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.NamespacedId;

import java.util.EnumMap;
import java.util.Map;

/**
 * What a scene has changed about one NPC in the world: the part it plays. Its
 * definition stays as it is, and so do other NPCs with the same definition. The
 * change lasts, also over a restart, until a scene resets it.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class NpcPart {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @JsonProperty private NpcAi.AnimationStance pose;
    @JsonProperty private NamespacedId faction;
    @JsonProperty private Double speed;
    @JsonProperty private Integer size;
    /** A slot without an item is empty. */
    @JsonProperty private Map<NpcInventory.ItemSlot, NpcItemStack> equipment = new EnumMap<>(NpcInventory.ItemSlot.class);
    /** Where it stood and looked before: x, y, z, yaw. */
    @JsonProperty private double[] home;

    private NpcDefinition madeFrom;
    private NpcDefinition made;

    public static NpcPart fromJson(String json) {
        try {
            return MAPPER.readValue(json, NpcPart.class);
        } catch (Exception damaged) {
            return null;
        }
    }

    public String toJson() {
        try {
            return MAPPER.writeValueAsString(this);
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public void setPose(NpcAi.AnimationStance pose) { this.pose = pose; made = null; }
    public boolean hasPose() { return pose != null; }
    public void setFaction(NamespacedId faction) { this.faction = faction; made = null; }
    public void setSpeed(double speed) { this.speed = speed; made = null; }
    public void setSize(int size) { this.size = size; made = null; }

    /** @param item {@code null} for nothing */
    public void setEquipment(NpcInventory.ItemSlot slot, NpcItemStack item) {
        equipment.put(slot, item);
        made = null;
    }

    public void setHome(double x, double y, double z, float yaw) { home = new double[] {x, y, z, yaw}; }

    /** x, y, z and yaw, or {@code null} if it was never moved. */
    public double[] home() { return home == null || home.length != 4 ? null : home.clone(); }

    /** The definition with these changes. The same object comes back until one of the two changes. */
    public NpcDefinition playedBy(NpcDefinition npc) {
        if (made != null && madeFrom == npc) return made;
        NpcDefinition played = NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(npc)).orElse(npc);
        if (played != npc) {
            if (pose != null || speed != null) {
                if (played.getAi() == null) played.setAi(new NpcAi());
                if (played.getStats() == null) played.setStats(new NpcStats());
            }
            if (pose != null) played.getAi().setAnimationStance(pose);
            if (speed != null) played.getStats().setMovementSpeed(speed);
            if (faction != null) played.setFactionId(faction);
            if (size != null && played.getDisplay() != null) played.getDisplay().setModelSize(size);
            if (!equipment.isEmpty()) {
                if (played.getInventory() == null) played.setInventory(new NpcInventory());
                equipment.forEach((slot, item) -> {
                    if (item == null) played.getInventory().unequip(slot);
                    else played.getInventory().equip(slot, item);
                });
            }
        }
        madeFrom = npc;
        made = played;
        return played;
    }
}

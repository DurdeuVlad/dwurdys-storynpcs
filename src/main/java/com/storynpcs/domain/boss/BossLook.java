package com.storynpcs.domain.boss;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.npc.NpcStats;

import java.util.EnumMap;
import java.util.Map;

/** How a boss looks and moves during a phase. What is not named stays as it is in the rest of the file. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public class BossLook {

    private String name;
    private String title;
    private String skinTexture;
    private String skinPainted;
    private String glowTexture;
    /** A mob to turn into, such as {@code minecraft:ravager}. */
    private String modelId;
    private Integer modelSize;
    private Integer tint;
    private NpcDisplay.BossBarColor bossBarColor;
    private Double movementSpeed;
    @JsonProperty
    private Map<NpcInventory.ItemSlot, NpcItemStack> equipment = new EnumMap<>(NpcInventory.ItemSlot.class);

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSkinTexture() { return skinTexture; }
    public void setSkinTexture(String skinTexture) { this.skinTexture = skinTexture; }
    public String getSkinPainted() { return skinPainted; }
    public void setSkinPainted(String skinPainted) { this.skinPainted = skinPainted; }
    public String getGlowTexture() { return glowTexture; }
    public void setGlowTexture(String glowTexture) { this.glowTexture = glowTexture; }
    public String getModelId() { return modelId; }
    public void setModelId(String modelId) { this.modelId = modelId; }
    public Integer getModelSize() { return modelSize; }
    public void setModelSize(Integer modelSize) { this.modelSize = modelSize; }
    public Integer getTint() { return tint; }
    public void setTint(Integer tint) { this.tint = tint; }
    public NpcDisplay.BossBarColor getBossBarColor() { return bossBarColor; }
    public void setBossBarColor(NpcDisplay.BossBarColor bossBarColor) { this.bossBarColor = bossBarColor; }
    public Double getMovementSpeed() { return movementSpeed; }
    public void setMovementSpeed(Double movementSpeed) { this.movementSpeed = movementSpeed; }
    public Map<NpcInventory.ItemSlot, NpcItemStack> getEquipment() { return equipment; }
    public void setEquipment(Map<NpcInventory.ItemSlot, NpcItemStack> equipment) {
        this.equipment = new EnumMap<>(NpcInventory.ItemSlot.class);
        if (equipment != null) this.equipment.putAll(equipment);
    }

    public boolean changesNothing() {
        return blank(name) && blank(title) && blank(skinTexture) && blank(skinPainted) && blank(glowTexture)
                && blank(modelId) && modelSize == null && tint == null && bossBarColor == null
                && movementSpeed == null && equipment.isEmpty();
    }

    /** A copy of the NPC with this look; the NPC itself when there is nothing to change. */
    public NpcDefinition wornBy(NpcDefinition npc) {
        if (changesNothing()) return npc;
        NpcDefinition changed = NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(npc)).orElse(npc);
        if (changed == npc) return npc;
        if (changed.getDisplay() == null) changed.setDisplay(new NpcDisplay());
        applyTo(changed.getDisplay());
        if (movementSpeed != null) {
            if (changed.getStats() == null) changed.setStats(new NpcStats());
            changed.getStats().setMovementSpeed(movementSpeed);
        }
        if (!equipment.isEmpty()) {
            if (changed.getInventory() == null) changed.setInventory(new NpcInventory());
            equipment.forEach(changed.getInventory()::equip);
        }
        if (changed.getAi() == null) changed.setAi(new NpcAi());
        return changed;
    }

    private void applyTo(NpcDisplay display) {
        if (!blank(name)) display.setName(name);
        if (!blank(title)) display.setTitle(title);
        if (!blank(modelId)) display.becomeMob(modelId);
        if (!blank(skinTexture)) {
            display.setSkinTexture(skinTexture);
            display.setSkinSource(NpcDisplay.SkinSource.TEXTURE);
        }
        if (!blank(skinPainted)) display.setSkinPainted(skinPainted);
        if (!blank(glowTexture)) display.setGlowTexture(glowTexture);
        if (modelSize != null) display.setModelSize(modelSize);
        if (tint != null) display.setTint(tint);
        if (bossBarColor != null) display.setBossBarColor(bossBarColor);
    }

    /** @throws RuntimeException with what is wrong */
    public void validate() {
        applyTo(new NpcDisplay());
        if (movementSpeed != null) new NpcStats().setMovementSpeed(movementSpeed);
        if (equipment.containsValue(null)) throw new IllegalStateException("boss look: an equipment slot without an item");
    }

    private static boolean blank(String text) { return text == null || text.isBlank(); }
}

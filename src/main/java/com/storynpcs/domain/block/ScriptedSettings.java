package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

import java.util.ArrayList;
import java.util.List;

/** A block that does what scripts say. */
public class ScriptedSettings extends BlockSettings {

    @JsonProperty
    private List<NamespacedId> scripts = new ArrayList<>();
    /** The block it looks like, such as minecraft:oak_stairs[facing=east]. */
    @JsonProperty
    private String look = "minecraft:stone";
    @JsonProperty
    private boolean solid = true;
    @JsonProperty
    private int light = 0;
    /** The redstone signal it gives. */
    @JsonProperty
    private int power = 0;

    public List<NamespacedId> getScripts() { return scripts; }
    public void setScripts(List<NamespacedId> scripts) { this.scripts = scripts(scripts); }

    public String getLook() { return look; }
    public void setLook(String look) { this.look = text("the look", look, MAX_MESSAGE); }

    public boolean isSolid() { return solid; }
    public void setSolid(boolean solid) { this.solid = solid; }

    public int getLight() { return light; }
    public void setLight(int light) { this.light = within("the light", light, 0, 15); }

    public int getPower() { return power; }
    public void setPower(int power) { this.power = within("the power", power, 0, 15); }
}

package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

/** A bench on which players make what the recipes of this world allow. */
public class BenchSettings extends BlockSettings {

    /** Shown above the bench; blank for the usual name. */
    @JsonProperty
    private String title = "";
    /** Only recipes of this group; null for all. */
    @JsonProperty
    private NamespacedId group;
    /** Whether players see what can be made, or have to find out. */
    @JsonProperty
    private boolean showRecipes = true;

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = text("the title", title, MAX_NAME); }

    public NamespacedId getGroup() { return group; }
    public void setGroup(NamespacedId group) { this.group = group; }

    public boolean isShowRecipes() { return showRecipes; }
    public void setShowRecipes(boolean showRecipes) { this.showRecipes = showRecipes; }
}

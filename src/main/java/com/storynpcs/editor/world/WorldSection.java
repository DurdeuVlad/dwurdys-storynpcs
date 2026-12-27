package com.storynpcs.editor.world;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormText;

import java.util.Locale;

/** What the StoryNPCs screen lists, in the order of its side bar. */
public enum WorldSection {
    NPCS, PLAYERS, REGIONS, TRAVEL, SPAWNERS, WILD, SCENES, EVENTS, DUNGEONS, RECIPES, DIALOGUES, QUESTS, BOARDS, FACTIONS, CHECKS, TITLES, SITES, HISTORY;

    public FormText label() { return FormText.of("world.section." + key()); }

    /** The part of a text key that names this section. */
    public String key() { return name().toLowerCase(Locale.ROOT); }

    /** Whether its entries open in a {@link WorldForm}; the others have an editor of their own. */
    public boolean hasForm() {
        return switch (this) {
            case PLAYERS, REGIONS, TRAVEL, SPAWNERS, WILD, SCENES, EVENTS, DUNGEONS, RECIPES, BOARDS, CHECKS, TITLES, SITES -> true;
            default -> false;
        };
    }

    /**
     * The form for one entry.
     *
     * @param json what the server sent; empty for an entry that is still to be made
     * @param here where the author stands, for a new entry and for the "Here" buttons
     */
    public WorldForm open(String json, EditorCatalog catalog, WorldForm.Whereabouts here) {
        return switch (this) {
            case REGIONS -> new RegionForm(json, catalog, here);
            case BOARDS -> new BoardForm(json, catalog, here);
            case TITLES -> new TitleForm(json, catalog);
            case SITES -> new SiteForm(json, catalog, here);
            case CHECKS -> new CheckForm(json, catalog);
            case TRAVEL -> new TravelForm(json, catalog, here);
            case SPAWNERS -> new SpawnerForm(json, catalog, here);
            case WILD -> new WildForm(json, catalog, here);
            case SCENES -> new SceneForm(json, catalog, here);
            case EVENTS -> new EventForm(json, catalog, here);
            case DUNGEONS -> new DungeonForm(json, catalog, here);
            case RECIPES -> new RecipeForm(json, catalog);
            case PLAYERS -> new PlayerForm(json, catalog);
            default -> throw new IllegalArgumentException(this + " has no form");
        };
    }
}

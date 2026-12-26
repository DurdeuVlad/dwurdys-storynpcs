package com.storynpcs.migration.cnpc;

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The recipes of {@code recipes.dat}: for the carpentry bench, or "global" for every crafting table. */
final class CnpcRecipes {

    /** What the mod writes by itself: its own tools, which are gone together with it. */
    private static final Set<String> OF_THE_MOD = Set.of("customnpcs:npc_wand", "customnpcs:mob_cloner");
    private static final String GROUP = CnpcText.id("carpentry_bench");
    private static final int SMALL = 3;
    private static final int LARGE = 4;

    private CnpcRecipes() {}

    static List<CnpcTranslator.Output> translate(CnpcExport export) {
        List<CnpcTranslator.Output> out = new ArrayList<>();
        Set<String> taken = new LinkedHashSet<>();
        for (CnpcExport.Document file : export.recipes) {
            for (CompoundTag recipe : CnpcNbt.compounds(file.tag(), "Data")) {
                String own = recipe.getStringOr("Id", "");
                if (OF_THE_MOD.contains(own)) continue;
                String name = recipe.getStringOr("Name", "").trim();
                String slug = CnpcText.unique("recipe_" + CnpcText.slug(own.contains(":")
                        ? own.substring(own.indexOf(':') + 1) : name), taken);
                String source = file.path() + "#" + (own.isBlank() ? name : own);
                if (export.isLeftOut(source)) continue;
                translate(export, recipe, slug, name, source, out);
            }
        }
        return out;
    }

    private static void translate(CnpcExport export, CompoundTag recipe, String slug, String name, String source,
                                  List<CnpcTranslator.Output> out) {
        CnpcNotes notes = new CnpcNotes();
        CnpcItem made = export.items.read(recipe.getCompoundOrEmpty("Item")).orElse(null);
        Map<Integer, CnpcItem> materials = CnpcNbt.items(recipe, "Materials", export.items);
        String title = "Recipe \"" + (name.isEmpty() ? slug : name) + "\"";
        String missing = made == null ? "it makes nothing" : materials.isEmpty() ? "it needs nothing" : null;
        List<CnpcItem> all = new ArrayList<>(materials.values());
        if (made != null) all.add(made);
        for (CnpcItem item : all) {
            if (missing == null && item.id().startsWith("customnpcs:")) {
                missing = "it needs or makes " + item.id() + ", an item of CustomNPCs";
            } else if (missing == null && !item.known()) {
                missing = "no installed mod has " + item.id();
            }
        }
        int width = Math.max(1, Math.min(LARGE, recipe.getIntOr("Width", 0)));
        int height = Math.max(1, Math.min(LARGE, recipe.getIntOr("Height", 0)));
        if (missing != null) {
            export.refuse("recipe", title + " (" + source + ")", missing);
            return;
        }
        int side = width <= SMALL && height <= SMALL ? SMALL : LARGE;
        String[] grid = new String[side * side];
        String[] data = new String[side * side];
        java.util.Arrays.fill(grid, "");
        java.util.Arrays.fill(data, "");
        materials.forEach((slot, item) -> {
            int column = slot % width;
            int row = slot / width;
            if (row >= side) return;
            grid[row * side + column] = item.id();
            boolean anyData = recipe.getBooleanOr("IgnoreNBT", false)
                    || recipe.getBooleanOr("IgnoreDamage", false) && item.data().contains("minecraft:damage");
            if (!anyData) data[row * side + column] = item.data();
        });
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("schemaVersion", 1);
        doc.put("id", CnpcText.id(slug));
        doc.put("groupId", GROUP);
        doc.put("name", CnpcText.said(name));
        doc.put("grid", List.of(grid));
        if (java.util.Arrays.stream(data).anyMatch(text -> !text.isEmpty())) doc.put("gridItemData", List.of(data));
        doc.put("outputItemId", made.id());
        doc.put("outputCount", Math.min(64, made.count()));
        if (!made.data().isEmpty()) doc.put("outputItemData", made.data());
        boolean everywhere = recipe.getBooleanOr("Global", false) && side == SMALL;
        doc.put("craftingTable", everywhere);
        notes.kept("Global", everywhere ? "a recipe for the crafting table"
                : "a recipe for the carpentry bench: /storynpcs panel carpentry");
        if (!CnpcConditions.read(recipe.getCompoundOrEmpty("Availability"), export, new CnpcNotes()).isEmpty()) {
            notes.lost("Availability", "the conditions for using it: everybody can");
        }
        out.add(new CnpcTranslator.Output("recipe", source, title, doc, notes.list()));
    }
}

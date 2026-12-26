package com.storynpcs.editor.world;

import com.storynpcs.creator.recipe.CarpentryRecipe;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** What players can craft, and from what. The grid is drawn by its screen; the rest are rows. */
public final class RecipeForm extends DefinitionForm<CarpentryRecipe> {

    /** The place of the result; the places of the grid count from 0. */
    public static final int OUTPUT = -1;
    private static final NamespacedId GROUP = NamespacedId.of("storynpcs", "carpentry_bench");
    private static final int LARGE = 4;

    /** An item with its name, enchantments and so on, written as for NPC equipment; blank for a plain one. */
    public record Ingredient(String itemId, String data) {
        public static final Ingredient NONE = new Ingredient("", "");

        public Ingredient {
            itemId = itemId == null ? "" : itemId.trim();
            data = itemId.isEmpty() || data == null ? "" : data;
        }

        public boolean isEmpty() { return itemId.isEmpty(); }
    }

    public RecipeForm(String json, EditorCatalog catalog) {
        super(CarpentryRecipe.class, json, new CarpentryRecipe(), catalog);
        if (json.isEmpty()) definition.setCraftingTable(true);
        if (definition.getGroupId() == null) definition.setGroupId(GROUP);
    }

    @Override
    public String title() { return definition.getName(); }

    /** 3 or 4 places in each direction. */
    public int width() { return definition.width(); }

    public Ingredient at(int place) {
        return place == OUTPUT ? new Ingredient(definition.getOutputItemId(), definition.getOutputItemData())
                : new Ingredient(definition.getGrid().get(place), definition.itemDataAt(place));
    }

    public void put(int place, Ingredient item) {
        if (place == OUTPUT) {
            definition.setOutputItemId(item.itemId());
            definition.setOutputItemData(item.data());
            return;
        }
        List<Ingredient> grid = grid();
        grid.set(place, item);
        setGrid(grid);
    }

    private List<Ingredient> grid() {
        List<Ingredient> grid = new ArrayList<>();
        for (int i = 0; i < definition.getGrid().size(); i++) grid.add(at(i));
        return grid;
    }

    private void setGrid(List<Ingredient> grid) {
        definition.setGrid(grid.stream().map(Ingredient::itemId).toList());
        definition.setGridItemData(grid.stream().allMatch(item -> item.data().isEmpty())
                ? List.of() : grid.stream().map(Ingredient::data).toList());
    }

    /** Keeps the items where they are; refuses to throw any away. */
    private void resize(int width) {
        int before = width();
        if (width == before) return;
        List<Ingredient> old = grid();
        List<Ingredient> grid = new ArrayList<>(Collections.nCopies(width * width, Ingredient.NONE));
        for (int place = 0; place < old.size(); place++) {
            if (old.get(place).isEmpty()) continue;
            int column = place % before;
            int row = place / before;
            if (column >= width || row >= width) throw new FormException(FormText.of("world.error.grid_in_use"));
            grid.set(row * width + column, old.get(place));
        }
        setGrid(grid);
        if (width == LARGE) definition.setCraftingTable(false);
    }

    /** Blank for the group that every recipe belongs to at first. */
    private String group() {
        NamespacedId group = definition.getGroupId();
        return group.equals(GROUP) ? ""
                : group.getNamespace().equals(GROUP.getNamespace()) ? group.getPath() : group.toString();
    }

    /** Takes a plain name such as "Smith" as well as an id. */
    private void setGroup(String name) {
        String wanted = name.trim();
        definition.setGroupId(wanted.isEmpty() ? GROUP
                : (wanted.contains(":") ? NamespacedId.parse(wanted) : Optional.<NamespacedId>empty())
                        .orElseGet(() -> EntryIds.forName(wanted, GROUP.getPath(), taken -> false)));
    }

    @Override
    protected FormText missing() {
        if (at(OUTPUT).isEmpty()) return FormText.of("world.error.no_output");
        return grid().stream().allMatch(Ingredient::isEmpty) ? FormText.of("world.error.no_ingredients") : null;
    }

    @Override
    protected List<FormField> rows() { return new RecipeRows().build(); }

    private final class RecipeRows extends Rows {
        RecipeRows() { super(RecipeForm.this); }

        List<FormField> build() {
            whole("world.recipe.count", 1, 64, definition::getOutputCount, definition::setOutputCount);
            hinted(choice("world.recipe.size", List.of("3", "4"), "recipe_size", () -> String.valueOf(width()),
                    value -> resize(Integer.parseInt(value))));
            if (width() < LARGE) {
                hinted(toggle("world.recipe.crafting_table", definition::isCraftingTable,
                        definition::setCraftingTable));
            } else {
                note("world.recipe.bench_only");
            }
            hinted(toggle("world.recipe.shapeless", definition::isShapeless, definition::setShapeless));
            advanced = true;
            hinted(text("world.recipe.name", 64, definition::getName, value -> definition.setName(value.trim())));
            hinted(text("world.recipe.group", 64, RecipeForm.this::group, RecipeForm.this::setGroup));
            return rows();
        }
    }
}

package com.storynpcs.lite.editor;

import com.storynpcs.editor.world.RecipeForm;
import com.storynpcs.editor.world.RecipeForm.Ingredient;
import com.storynpcs.lite.window.Chest;
import com.storynpcs.lite.window.Items;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** The items of a recipe: a place is chosen, then an item of the author's own is copied into it. */
final class RecipeGrid extends Chest {
    private static final int OUTPUT_AT = WIDTH + 6;
    private static final int BACK_AT = 3 * WIDTH + 8;

    private final WorldEntryEditor editor;
    private final RecipeForm recipe;
    private int selected;

    RecipeGrid(WorldEntryEditor editor, RecipeForm recipe) {
        super(editor.desk.player, Component.translatable("gui.storynpcs.lite.recipe_items"), 4);
        this.editor = editor;
        this.recipe = recipe;
    }

    @Override protected void fill() {
        for (int place = 0; place < recipe.width() * recipe.width(); place++) {
            place(place / recipe.width() * WIDTH + place % recipe.width(), place,
                    Component.translatable("gui.storynpcs.lite.recipe_place", place + 1));
        }
        place(OUTPUT_AT, RecipeForm.OUTPUT, Component.translatable("gui.storynpcs.lite.recipe_result"));
        put(BACK_AT, picture(new ItemStack(net.minecraft.world.item.Items.ARROW),
                Component.translatable("gui.storynpcs.npc_form.back"), List.of()), () -> {
            player.getBukkitEntity().closeInventory();
            editor.show();
        });
    }

    private void place(int at, int place, Component name) {
        Ingredient held = recipe.at(place);
        boolean isSelected = place == selected;
        ItemStack item = held.isEmpty() ? new ItemStack(isSelected ? net.minecraft.world.item.Items.LIME_STAINED_GLASS_PANE
                : net.minecraft.world.item.Items.LIGHT_GRAY_STAINED_GLASS_PANE)
                : Items.icon(player, held.itemId(), 1, held.data());
        List<Component> lines = new ArrayList<>();
        if (isSelected) {
            item.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            lines.add(Component.translatable("gui.storynpcs.lite.click_to_copy").withStyle(ChatFormatting.YELLOW));
        }
        put(at, picture(item, held.isEmpty() ? name : null, lines), () -> {
            selected = place;
            redraw();
        });
        onRightClick(at, () -> {
            recipe.put(place, Ingredient.NONE);
            redraw();
        });
    }

    @Override protected void ownItem(int slot) {
        ItemStack own = player.getInventory().getItem(slot);
        if (own.isEmpty()) return;
        recipe.put(selected, new Ingredient(Lists.idOf(own).toString(), Lists.data(player, own).orElse("")));
        redraw();
    }
}

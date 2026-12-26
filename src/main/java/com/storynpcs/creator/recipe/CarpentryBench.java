package com.storynpcs.creator.recipe;

import com.storynpcs.item.SavedItemData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Carpentry-bench craft evaluation (issue #150, GuiNpcCarpentryBench parity).
 * The ingredient math is pure and unit-tested; the player-inventory consume
 * step runs last and only after every required stack is verified present, so
 * a failed craft never leaves a partially-consumed inventory.
 */
public final class CarpentryBench {

    private CarpentryBench() {}

    public enum CraftResult { CRAFTED, NO_RECIPE, MISSING_INGREDIENTS, INVENTORY_FULL }

    /** Multiset of required ingredients — empty slots contribute nothing. */
    public static Map<String, Integer> requiredItems(CarpentryRecipe recipe) {
        Map<String, Integer> required = new LinkedHashMap<>();
        if (recipe == null) {
            return required;
        }
        for (String slot : recipe.getGrid()) {
            if (slot != null && !slot.isBlank()) {
                required.merge(slot, 1, Integer::sum);
            }
        }
        return required;
    }

    /** Display lines like "minecraft:oak_planks x3" for the bench view. */
    public static List<String> ingredientSummary(CarpentryRecipe recipe) {
        return requiredItems(recipe).entrySet().stream()
                .map(e -> e.getKey() + " x" + e.getValue())
                .toList();
    }

    /** Whether the inventory multiset satisfies the recipe's requirements. */
    public static boolean hasIngredients(Map<String, Integer> inventoryCounts,
                                         CarpentryRecipe recipe) {
        for (var e : requiredItems(recipe).entrySet()) {
            if (inventoryCounts.getOrDefault(e.getKey(), 0) < e.getValue()) {
                return false;
            }
        }
        return true;
    }

    /** One kind of ingredient: the item, and what it must have on it (blank for anything). */
    private record Ingredient(Item item, String data) {
        boolean accepts(net.minecraft.core.HolderLookup.Provider registries, ItemStack stack) {
            return CarpentryBench.accepts(registries, stack, item, data);
        }
    }

    static boolean accepts(net.minecraft.core.HolderLookup.Provider registries, ItemStack stack, Item item,
                           String data) {
        try {
            return SavedItemData.matches(registries, stack, item, data);
        } catch (RuntimeException badData) {
            return false;
        }
    }

    /** Null when the recipe names an item that is not there. Special ingredients come first, plain ones take the rest. */
    private static Map<Ingredient, Integer> ingredients(CarpentryRecipe recipe) {
        Map<Ingredient, Integer> special = new LinkedHashMap<>();
        Map<Ingredient, Integer> plain = new LinkedHashMap<>();
        for (int slot = 0; slot < recipe.getGrid().size(); slot++) {
            String id = recipe.getGrid().get(slot);
            if (id == null || id.isBlank()) continue;
            Item item = resolveItem(id.trim());
            if (item == null) return null;
            String data = recipe.itemDataAt(slot);
            (data.isBlank() ? plain : special).merge(new Ingredient(item, data), 1, Integer::sum);
        }
        special.putAll(plain);
        return special;
    }

    /** The output of the recipe, or empty when its item is not there or its data is wrong. */
    public static ItemStack output(net.minecraft.core.HolderLookup.Provider registries, CarpentryRecipe recipe) {
        Item item = resolveItem(recipe.getOutputItemId());
        if (item == null) return ItemStack.EMPTY;
        try {
            return SavedItemData.stack(registries, item, recipe.getOutputCount(), recipe.getOutputItemData());
        } catch (RuntimeException badData) {
            return ItemStack.EMPTY; // a typo in a recipe must not break crafting
        }
    }

    /**
     * Craft once against the player's live inventory. Two phases: (1) find
     * every ingredient in sufficient count; (2) consume + grant.
     * Between them nothing external runs, so the consume cannot see a state
     * the verify phase did not approve. Output overflow drops at the player's
     * feet rather than voiding items.
     */
    public static CraftResult craft(ServerPlayer player, CarpentryRecipe recipe) {
        if (player == null || recipe == null) {
            return CraftResult.NO_RECIPE;
        }
        var registries = player.registryAccess();
        var required = ingredients(recipe);
        ItemStack result = output(registries, recipe);
        if (required == null || result.isEmpty()) {
            return CraftResult.NO_RECIPE;
        }
        // Phase 1: decide what to take from which slot, without touching anything.
        var inv = player.getInventory();
        int[] take = new int[inv.getContainerSize()];
        for (var e : required.entrySet()) {
            int remaining = e.getValue();
            for (int i = 0; i < take.length && remaining > 0; i++) {
                ItemStack stack = inv.getItem(i);
                int free = stack.getCount() - take[i];
                if (free <= 0 || !e.getKey().accepts(registries, stack)) {
                    continue;
                }
                int taken = Math.min(remaining, free);
                take[i] += taken;
                remaining -= taken;
            }
            if (remaining > 0) {
                return CraftResult.MISSING_INGREDIENTS;
            }
        }
        // Phase 2: consume exactly that, then grant the output.
        for (int i = 0; i < take.length; i++) {
            if (take[i] > 0) inv.getItem(i).shrink(take[i]);
        }
        if (!inv.add(result)) {
            player.drop(result, false);
        }
        return CraftResult.CRAFTED;
    }

    /** The first of the recipes that what lies on a table makes, or null. */
    public static CarpentryRecipe find(net.minecraft.core.HolderLookup.Provider registries,
                                       List<CarpentryRecipe> recipes,
                                       net.minecraft.world.item.crafting.CraftingInput input) {
        for (CarpentryRecipe recipe : recipes) {
            if (CarpentryBenchMatcher.matchesTable(recipe, input.width(), input.height(), input.items(),
                    ItemStack::isEmpty, (slot, stack) -> fits(registries, recipe, slot, stack))
                    && !output(registries, recipe).isEmpty()) {
                return recipe;
            }
        }
        return null;
    }

    /** Whether an item can lie in this place of the recipe's grid. */
    public static boolean fits(net.minecraft.core.HolderLookup.Provider registries, CarpentryRecipe recipe,
                               int slot, ItemStack stack) {
        Item item = itemAt(recipe, slot);
        return item != null && accepts(registries, stack, item, recipe.itemDataAt(slot));
    }

    /** What the recipe wants in this place of its grid, for showing it; empty for a free place. */
    public static ItemStack ingredient(net.minecraft.core.HolderLookup.Provider registries,
                                       CarpentryRecipe recipe, int slot) {
        Item item = itemAt(recipe, slot);
        if (item == null) return ItemStack.EMPTY;
        try {
            return SavedItemData.stack(registries, item, 1, recipe.itemDataAt(slot));
        } catch (RuntimeException badData) {
            return ItemStack.EMPTY;
        }
    }

    private static Item itemAt(CarpentryRecipe recipe, int slot) {
        String id = recipe.getGrid().get(slot);
        return id == null || id.isBlank() ? null : resolveItem(id.trim());
    }

    private static Item resolveItem(String itemId) {
        ResourceLocation rl = ResourceLocation.tryParse(itemId == null ? "" : itemId);
        return rl == null ? null : SavedItemData.item(rl).orElse(null);
    }
}

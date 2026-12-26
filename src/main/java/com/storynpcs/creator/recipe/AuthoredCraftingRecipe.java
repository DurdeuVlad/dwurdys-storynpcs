package com.storynpcs.creator.recipe;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.Comparator;

/**
 * Stands for all recipes with {@code craftingTable: true} at once. Minecraft reads
 * its own recipes from datapacks when the world starts; this single entry asks
 * StoryNPCs at the moment somebody crafts, so a new or changed recipe works right away.
 */
public final class AuthoredCraftingRecipe extends CustomRecipe {

    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, StoryNpcs.MOD_ID);

    private static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<AuthoredCraftingRecipe>>
            SERIALIZER = SERIALIZERS.register("authored_crafting",
                    () -> new SimpleCraftingRecipeSerializer<>(AuthoredCraftingRecipe::new));

    public AuthoredCraftingRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return find(StoryNpcsAccess.mod(level), input, level.registryAccess()) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        CarpentryRecipe recipe = find(StoryNpcsAccess.mod(ServerLifecycleHooks.getCurrentServer()), input, registries);
        return recipe == null ? ItemStack.EMPTY : CarpentryBench.output(registries, recipe);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height > 0;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER.get();
    }

    private static CarpentryRecipe find(StoryNpcs mod, CraftingInput input, HolderLookup.Provider registries) {
        if (mod == null || mod.getRegistry() == null || input.isEmpty()) return null;
        return mod.getRegistry().getAllRecipes().stream()
                .filter(CarpentryRecipe::isCraftingTable)
                .sorted(Comparator.comparing(recipe -> recipe.getId().toString()))
                .filter(recipe -> CarpentryBenchMatcher.matchesTable(recipe, input.width(), input.height(),
                        input.items(), ItemStack::isEmpty, (slot, stack) -> accepts(recipe, slot, stack, registries))
                        && !CarpentryBench.output(registries, recipe).isEmpty())
                .findFirst().orElse(null);
    }

    private static boolean accepts(CarpentryRecipe recipe, int slot, ItemStack stack, HolderLookup.Provider registries) {
        Item item = CarpentryBench.resolveItem(recipe.getGrid().get(slot).trim());
        return item != null && CarpentryBench.accepts(registries, stack, item, recipe.itemDataAt(slot));
    }
}

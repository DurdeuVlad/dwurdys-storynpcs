package com.storynpcs.creator.recipe;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import com.storynpcs.compat.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.server.ServerLifecycleHooks;


/**
 * Stands for all recipes with {@code craftingTable: true} at once. Minecraft reads
 * its own recipes from datapacks when the world starts; this single entry asks
 * StoryNPCs at the moment somebody crafts, so a new or changed recipe works right away.
 */
public final class AuthoredCraftingRecipe extends CustomRecipe {

    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, StoryNpcs.MOD_ID);

    private static final RegistryObject<SimpleCraftingRecipeSerializer<AuthoredCraftingRecipe>>
            SERIALIZER = SERIALIZERS.register("authored_crafting",
                    () -> new SimpleCraftingRecipeSerializer<>(AuthoredCraftingRecipe::new));

    public AuthoredCraftingRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer grid, Level level) {
        return find(StoryNpcsAccess.mod(level), CraftingInput.of(grid), level.registryAccess()) != null;
    }

    @Override
    public ItemStack assemble(CraftingContainer grid, RegistryAccess registries) {
        CarpentryRecipe recipe = find(StoryNpcsAccess.mod(ServerLifecycleHooks.getCurrentServer()),
                CraftingInput.of(grid), registries);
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
        return CarpentryBench.find(registries, mod.getRegistry().getAllRecipes().stream()
                .filter(CarpentryRecipe::isCraftingTable).toList(), input);
    }
}

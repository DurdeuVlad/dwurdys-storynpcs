package com.storynpcs.creator.recipe;

import net.minecraft.network.codec.StreamCodec;
import com.mojang.serialization.MapCodec;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * Stands for all recipes with {@code craftingTable: true} at once. Minecraft reads
 * its own recipes from datapacks when the world starts; this single entry asks
 * StoryNPCs at the moment somebody crafts, so a new or changed recipe works right away.
 */
public final class AuthoredCraftingRecipe extends CustomRecipe {

    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, StoryNpcs.MOD_ID);

    private static final AuthoredCraftingRecipe ONLY = new AuthoredCraftingRecipe();
    private static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<AuthoredCraftingRecipe>> SERIALIZER =
            SERIALIZERS.register("authored_crafting",
                    () -> new RecipeSerializer<>(MapCodec.unit(ONLY), StreamCodec.unit(ONLY)));

    private AuthoredCraftingRecipe() {}

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return find(StoryNpcsAccess.mod(level), input, level.registryAccess()) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return ItemStack.EMPTY;
        HolderLookup.Provider registries = server.registryAccess();
        CarpentryRecipe recipe = find(StoryNpcsAccess.mod(server), input, registries);
        return recipe == null ? ItemStack.EMPTY : CarpentryBench.output(registries, recipe);
    }

    @Override
    public RecipeSerializer<AuthoredCraftingRecipe> getSerializer() {
        return SERIALIZER.get();
    }

    private static CarpentryRecipe find(StoryNpcs mod, CraftingInput input, HolderLookup.Provider registries) {
        if (mod == null || mod.getRegistry() == null || input.isEmpty()) return null;
        return CarpentryBench.find(registries, mod.getRegistry().getAllRecipes().stream()
                .filter(CarpentryRecipe::isCraftingTable).toList(), input);
    }
}

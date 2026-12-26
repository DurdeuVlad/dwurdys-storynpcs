package com.storynpcs.creator.recipe;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;

/**
 * Replaces the mod's class of this name. It does the same, but a plugin cannot register a kind of
 * recipe that data packs may name, so the one recipe is put among the game's own by hand.
 */
public final class AuthoredCraftingRecipe extends CustomRecipe {
    private static final AuthoredCraftingRecipe ONLY = new AuthoredCraftingRecipe();
    private static final RecipeSerializer<AuthoredCraftingRecipe> SERIALIZER = new CustomRecipe.Serializer<>(category -> ONLY);

    public static final class Serializers {
        public void register(IEventBus modEventBus) {}
    }

    public static final Serializers SERIALIZERS = new Serializers();

    private AuthoredCraftingRecipe() { super(CraftingBookCategory.MISC); }

    /** To be done at the start and after every reload of the data packs, which starts the list anew. */
    public static void addTo(MinecraftServer server) {
        server.getRecipeManager().addRecipe(new RecipeHolder<>(ResourceKey.create(Registries.RECIPE,
                Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "authored_crafting")), ONLY));
    }

    @Override public boolean matches(CraftingInput input, Level level) {
        return level instanceof ServerLevel server && find(StoryNpcsAccess.mod(server), input, level.registryAccess()) != null;
    }

    @Override public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        CarpentryRecipe recipe = find(StoryNpcsAccess.mod(MinecraftServer.getServer()), input, registries);
        return recipe == null ? ItemStack.EMPTY : CarpentryBench.output(registries, recipe);
    }

    @Override public RecipeSerializer<AuthoredCraftingRecipe> getSerializer() { return SERIALIZER; }

    private static CarpentryRecipe find(StoryNpcs mod, CraftingInput input, HolderLookup.Provider registries) {
        if (mod == null || mod.getRegistry() == null || input.isEmpty()) return null;
        return CarpentryBench.find(registries, mod.getRegistry().getAllRecipes().stream()
                .filter(CarpentryRecipe::isCraftingTable).toList(), input);
    }
}

package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.creator.recipe.CarpentryBench;
import com.storynpcs.creator.recipe.CarpentryRecipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.stream.IntStream;

/** What can be made on the carpentry bench that just opened, in the order that the menu knows it by. */
public record ClientboundBenchRecipesPayload(int containerId, List<Entry> recipes) implements CustomPacketPayload {

    /**
     * @param name what the author calls it; blank for the item's own name
     * @param grid three or four rows of three or four places
     */
    public record Entry(String name, ItemStack output, boolean shapeless, List<ItemStack> grid) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                MutationProtocolCodecs.TEXT_CODEC, Entry::name,
                ItemStack.OPTIONAL_STREAM_CODEC, Entry::output,
                ByteBufCodecs.BOOL, Entry::shapeless,
                ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(CarpentryRecipe.LARGE_GRID)), Entry::grid,
                Entry::new);

        public int width() { return grid.size() == CarpentryRecipe.LARGE_GRID ? 4 : 3; }
    }

    public static final Type<ClientboundBenchRecipesPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "bench_recipes"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientboundBenchRecipesPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, ClientboundBenchRecipesPayload::containerId,
                    Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), ClientboundBenchRecipesPayload::recipes,
                    ClientboundBenchRecipesPayload::new);

    public static ClientboundBenchRecipesPayload of(int containerId, List<CarpentryRecipe> recipes,
                                                    HolderLookup.Provider registries) {
        return new ClientboundBenchRecipesPayload(containerId, recipes.stream().map(recipe -> new Entry(
                recipe.getName(), CarpentryBench.output(registries, recipe), recipe.isShapeless(),
                IntStream.range(0, recipe.getGrid().size())
                        .mapToObj(slot -> CarpentryBench.ingredient(registries, recipe, slot)).toList())).toList());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

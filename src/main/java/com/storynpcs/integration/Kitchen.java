package com.storynpcs.integration;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * The cooking pots of another mod, for NPCs who cook. Asked through {@link Integrations#inKitchen}, so that a
 * failure of that mod costs a meal and never the server.
 */
public interface Kitchen {

    /**
     * One recipe of the pot.
     *
     * @param servedIn what one portion is put into, such as a bowl; empty for a meal that needs nothing
     */
    record Dish(ResourceLocation recipe, ItemStack meal, List<Ingredient> ingredients, ItemStack servedIn, int ticks) {}

    /**
     * What a pot looks like now.
     *
     * @param hot whether something below heats it
     * @param cooking whether there are ingredients in it
     * @param meal what is ready and waits to be served
     * @param empty whether nothing at all is in it, so that nobody else is using it
     */
    record Pot(boolean hot, boolean cooking, ItemStack meal, boolean empty) {}

    /** Every recipe, in an order that stays the same. */
    List<Dish> dishes(ServerLevel level);

    boolean isPot(BlockState state);

    /** Only for a place where {@link #isPot} holds. */
    Pot look(ServerLevel level, BlockPos pot);

    /** Puts one of each into an empty pot. @return whether it took them; otherwise it took none */
    boolean fill(ServerLevel level, BlockPos pot, List<ItemStack> ingredients);

    /** Takes portions of the meal that is ready. */
    ItemStack serve(ServerLevel level, BlockPos pot, int portions);

    /** What an ingredient leaves behind, such as the bucket of milk; empty for most. */
    ItemStack leftover(ItemStack ingredient);
}

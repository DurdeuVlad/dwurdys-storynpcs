package com.storynpcs.item;

import com.storynpcs.compat.ItemData;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * Reads the items StoryNPCs keeps in its own files. Same calls as in the 1.21.1
 * line, where item data needs the registries; here {@link ItemData} does the work.
 */
public final class SavedItemData {

    private SavedItemData() {}

    /** A stack written by {@link ItemStack#save}; empty when it does not exist here. */
    public static Optional<ItemStack> readStack(HolderLookup.Provider registries, CompoundTag saved) {
        return Optional.ofNullable(ItemData.read(saved));
    }

    /**
     * Puts the data of an item (name, enchantments, dye) on {@code stack}.
     *
     * @throws RuntimeException when the text is not readable; the stack is then unchanged
     */
    public static void apply(HolderLookup.Provider registries, ItemStack stack, String text) {
        ItemData.apply(stack, text);
    }

    /** A stack of {@code item} with this data; blank data makes a plain one. */
    public static ItemStack stack(HolderLookup.Provider registries, Item item, int count, String data) {
        return ItemData.stack(item, count, data);
    }

    /** The name that the data gives an item, for a line of text; empty when it keeps its own. */
    public static Optional<Component> name(String data) {
        return data == null || data.isBlank() ? Optional.empty() : Optional.ofNullable(ItemData.name(data));
    }

    /** Whether {@code stack} is the item, with exactly this data unless it is blank. */
    public static boolean matches(HolderLookup.Provider registries, ItemStack stack, Item item, String data) {
        return ItemData.matches(stack, item, data);
    }

    public static Optional<Item> item(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id);
    }
}

package com.storynpcs.client.gui;

import com.storynpcs.item.SavedItemData;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Items that definitions keep as text, as real ones to draw. */
final class ItemStacks {

    private ItemStacks() {}

    /** The item to draw; a barrier for one that this game does not have. */
    static ItemStack icon(String itemId, int count, String data) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        Item item = id != null ? SavedItemData.item(id).orElse(null) : null;
        if (item == null || item == Items.AIR) return new ItemStack(Items.BARRIER);
        ItemStack stack = new ItemStack(item, count);
        if (!data.isBlank()) {
            try {
                SavedItemData.apply(Minecraft.getInstance().player.level().registryAccess(), stack, data);
            } catch (RuntimeException malformed) {
                // The plain item is still the right picture; the server reports the payload.
            }
        }
        return stack;
    }
}

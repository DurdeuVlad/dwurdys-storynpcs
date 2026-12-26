package com.storynpcs.client.gui;

import com.mojang.serialization.JsonOps;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.item.SavedItemData;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Optional;

/** Real items as the text that definitions keep, and back. */
final class ItemStacks {

    private ItemStacks() {}

    /** Name, enchantments and so on; blank for a plain item, empty when there is too much of it to keep. */
    static Optional<String> dataOf(ItemStack stack) {
        if (stack.getComponentsPatch().isEmpty()) return Optional.of("");
        var ops = Minecraft.getInstance().player.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        return DataComponentPatch.CODEC.encodeStart(ops, stack.getComponentsPatch()).result().map(Object::toString)
                .filter(data -> !data.isEmpty() && data.length() <= NpcItemStack.MAX_COMPONENTS_LENGTH);
    }

    /** The item to draw; a barrier for one that this game does not have. */
    static ItemStack icon(String itemId, int count, String data) {
        ResourceLocation id = ResourceLocation.tryParse(itemId);
        Item item = id != null ? SavedItemData.item(id).orElse(null) : null;
        if (item == null || item == Items.AIR) return new ItemStack(Items.BARRIER);
        ItemStack stack = new ItemStack(item, count);
        if (!data.isBlank()) {
            try {
                SavedItemData.apply(Minecraft.getInstance().player.registryAccess(), stack, data);
            } catch (RuntimeException malformed) {
                // The plain item is still the right picture; the server reports the payload.
            }
        }
        return stack;
    }
}

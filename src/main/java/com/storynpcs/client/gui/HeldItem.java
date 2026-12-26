package com.storynpcs.client.gui;

import com.mojang.serialization.JsonOps;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.item.CreatorToolItem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/** Items from the player's own hands, as the editors write them down. */
final class HeldItem {

    private HeldItem() {}

    /** What the player holds, with its data; the other hand when this one has the tool that opened the editor. */
    static Optional<ItemKind> kind() {
        var player = Minecraft.getInstance().player;
        if (player == null) return Optional.empty();
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || held.getItem() instanceof CreatorToolItem) held = player.getOffhandItem();
        if (held.isEmpty()) return Optional.empty();
        return Optional.of(new ItemKind(
                NamespacedId.of(BuiltInRegistries.ITEM.getKey(held.getItem()).toString()), data(held).orElse("")));
    }

    /** Name, enchantments and so on as text; blank for a plain item, empty when it cannot be written down. */
    static Optional<String> data(ItemStack stack) {
        if (stack.getComponentsPatch().isEmpty()) return Optional.of("");
        var ops = Minecraft.getInstance().player.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        return DataComponentPatch.CODEC.encodeStart(ops, stack.getComponentsPatch()).result().map(Object::toString)
                .filter(data -> data.length() <= NpcItemStack.MAX_COMPONENTS_LENGTH);
    }
}

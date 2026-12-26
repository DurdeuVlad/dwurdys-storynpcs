package com.storynpcs.lite.entity;

import com.mojang.datafixers.util.Pair;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;

import java.util.List;

/**
 * Moves the arm of a mannequin. A client poses it after the item in use: a trident is held up, a
 * horn forward, a bow with both hands. So the clients are told that the item in the hand, or one
 * that nobody sees, is such an item and is being used.
 */
final class Arm {
    private static final int HANDS = 8;
    private static final byte USING = 1, IDLE = 0;
    private static final float WITHOUT_END_SECONDS = 1_000_000;

    private final StoryNpcEntity npc;
    private ItemUseAnimation held;

    Arm(StoryNpcEntity npc) { this.npc = npc; }

    /** @param how null lets the arm down */
    void hold(ItemUseAnimation how) {
        if (how == held) return;
        if (held != null) use(IDLE);
        held = how;
        show();
    }

    void again() { if (held != null) show(); }

    private void show() {
        ItemStack real = npc.getItemBySlot(EquipmentSlot.MAINHAND);
        item(held == null ? real : posed(real, held));
        if (held != null) use(USING);
    }

    private static ItemStack posed(ItemStack real, ItemUseAnimation how) {
        ItemStack item = real.copy();
        if (real.isEmpty()) {
            item = new ItemStack(Items.STICK);
            item.set(DataComponents.ITEM_MODEL, Identifier.withDefaultNamespace("air"));
        }
        item.set(DataComponents.CONSUMABLE, Consumable.builder().consumeSeconds(WITHOUT_END_SECONDS).animation(how)
                .sound(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.EMPTY)).hasConsumeParticles(false).build());
        return item;
    }

    private void item(ItemStack item) {
        Viewers.send(npc, new ClientboundSetEquipmentPacket(npc.getId(), List.of(Pair.of(EquipmentSlot.MAINHAND, item.copy()))));
    }

    private void use(byte flag) {
        Viewers.send(npc, new ClientboundSetEntityDataPacket(npc.getId(),
                List.of(new DataValue<>(HANDS, EntityDataSerializers.BYTE, flag))));
    }
}

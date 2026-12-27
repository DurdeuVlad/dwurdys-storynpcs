package com.storynpcs.item;

import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;

/** Replaces the mod's class of this name: Lite has no blacksmiths yet, so no item has a level. */
public record GearUpgrade(int level, int failures) {
    public static final GearUpgrade NONE = new GearUpgrade(0, 0);
    /** What a price names that asks for a level. */
    public static final String ID = "storynpcs:upgrade";

    public static void register(IEventBus modEventBus) {}

    public static GearUpgrade of(ItemStack stack) { return NONE; }

    public void putOn(ItemStack stack) {}

    public GearUpgrade failed(boolean losesLevel) { return NONE; }
}

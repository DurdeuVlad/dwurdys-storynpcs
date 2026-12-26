package com.storynpcs.creator.recipe;

import net.neoforged.bus.api.IEventBus;

/** Replaces the mod's class of this name: crafting tables are looked after by lite.Crafting. */
public final class AuthoredCraftingRecipe {
    public static final class Serializers {
        public void register(IEventBus modEventBus) {}
    }

    public static final Serializers SERIALIZERS = new Serializers();

    private AuthoredCraftingRecipe() {}
}

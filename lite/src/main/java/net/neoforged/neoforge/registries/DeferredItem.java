package net.neoforged.neoforge.registries;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

import java.util.function.Supplier;

public class DeferredItem<T extends Item> extends DeferredHolder<Item, T> {
    DeferredItem(Identifier id, Supplier<? extends T> maker) { super(id, maker); }

    public Item asItem() { return get(); }
}

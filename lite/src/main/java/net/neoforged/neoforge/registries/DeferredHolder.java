package net.neoforged.neoforge.registries;

import net.minecraft.resources.Identifier;

import java.util.function.Supplier;

public class DeferredHolder<R, T extends R> implements Supplier<T> {
    private final Identifier id;
    private final Supplier<? extends T> maker;
    private T value;

    DeferredHolder(Identifier id, Supplier<? extends T> maker) {
        this.id = id;
        this.maker = maker;
    }

    public Identifier getId() { return id; }

    /** Made when it is first needed: blocks and items never are, because a client would not know them. */
    @Override public T get() {
        if (value == null) value = maker.get();
        return value;
    }

    public T value() { return get(); }

    public boolean isBound() { return value != null; }
}

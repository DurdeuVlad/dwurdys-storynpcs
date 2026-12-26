package net.neoforged.neoforge.registries;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/** Collects what the mod adds to the game. The plugin registers only the entity types. */
public class DeferredRegister<R> {
    private final String namespace;
    private final List<DeferredHolder<R, ? extends R>> entries = new ArrayList<>();

    protected DeferredRegister(String namespace) { this.namespace = namespace; }

    public static <R> DeferredRegister<R> create(ResourceKey<? extends Registry<R>> registry, String namespace) {
        return new DeferredRegister<>(namespace);
    }

    protected Identifier id(String name) { return Identifier.fromNamespaceAndPath(namespace, name); }

    protected <T extends R, H extends DeferredHolder<R, T>> H add(H holder) {
        entries.add(holder);
        return holder;
    }

    public <T extends R> DeferredHolder<R, T> register(String name, Supplier<? extends T> maker) {
        return add(new DeferredHolder<>(id(name), maker));
    }

    public <T extends R> DeferredHolder<R, T> register(String name, Function<Identifier, ? extends T> maker) {
        return add(new DeferredHolder<>(id(name), () -> maker.apply(id(name))));
    }

    public Collection<DeferredHolder<R, ? extends R>> getEntries() { return entries; }

    public void register(IEventBus bus) {}
}

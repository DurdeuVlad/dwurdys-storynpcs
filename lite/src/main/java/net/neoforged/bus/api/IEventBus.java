package net.neoforged.bus.api;

import java.io.Serializable;
import java.lang.invoke.MethodType;
import java.lang.invoke.SerializedLambda;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** The part of NeoForge's event bus that StoryNPCs uses. Everything runs on the server thread. */
public final class IEventBus {
    /** Serializable, because that is how a lambda can tell which event it takes. */
    public interface Listener<T extends Event> extends Consumer<T>, Serializable {}

    private record Entry(EventPriority priority, Class<?> type, Listener<Event> listener) {}

    private final List<Entry> listeners = new ArrayList<>();

    public <T extends Event> void addListener(Listener<T> listener) {
        addListener(EventPriority.NORMAL, listener);
    }

    @SuppressWarnings("unchecked")
    public <T extends Event> void addListener(EventPriority priority, Listener<T> listener) {
        listeners.add(new Entry(priority, eventOf(listener), (Listener<Event>) listener));
        listeners.sort(Comparator.comparing(Entry::priority));
    }

    public <T extends Event> T post(T event) {
        for (Entry entry : List.copyOf(listeners)) {
            if (entry.type().isInstance(event)) entry.listener().accept(event);
        }
        return event;
    }

    public void clear() { listeners.clear(); }

    private static Class<?> eventOf(Listener<?> listener) {
        try {
            var method = listener.getClass().getDeclaredMethod("writeReplace");
            method.setAccessible(true);
            var lambda = (SerializedLambda) method.invoke(listener);
            return MethodType.fromMethodDescriptorString(lambda.getInstantiatedMethodType(),
                    listener.getClass().getClassLoader()).parameterType(0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("Listeners have to be lambdas or method references", e);
        }
    }
}

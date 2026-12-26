package com.storynpcs.domain.animation;

import com.storynpcs.domain.common.NamespacedId;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The animations a client knows: those of the world, as the server sent them, and those of the mod. */
public final class AnimationLibrary {

    /** @param revision what the server expects back when this animation is saved again */
    public record Entry(NpcAnimation animation, long revision) {}

    private final Map<NamespacedId, Entry> own = new ConcurrentHashMap<>();

    public void clear() { own.clear(); }

    public void add(Collection<Entry> entries) {
        for (Entry entry : entries) own.put(entry.animation().getId(), entry);
    }

    /** The animation, or null. One of the world wins over one of the mod. */
    public NpcAnimation get(NamespacedId id) {
        if (id == null) return null;
        Entry entry = own.get(id);
        return entry != null ? entry.animation() : ReadyAnimations.get(id);
    }

    public boolean isOwn(NamespacedId id) { return id != null && own.containsKey(id); }

    public long revision(NamespacedId id) {
        Entry entry = id == null ? null : own.get(id);
        return entry == null ? 0 : entry.revision();
    }

    /** The animations of the world, by name. */
    public List<NpcAnimation> own() {
        List<NpcAnimation> sorted = new ArrayList<>();
        for (Entry entry : own.values()) sorted.add(entry.animation());
        sorted.sort(Comparator.comparing(NpcAnimation::label, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(animation -> animation.getId().toString()));
        return sorted;
    }
}

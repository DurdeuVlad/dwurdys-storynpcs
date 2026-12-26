package com.storynpcs.runtime.block;

import com.storynpcs.block.LocationBlockEntity;
import com.storynpcs.block.StoryBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.server.ServerStoppedEvent;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The mod's blocks in loaded chunks, so that nothing has to search the world for them. */
public final class StoryBlockRuntime {

    private final Map<Level, Set<StoryBlockEntity<?>>> loaded = new IdentityHashMap<>();
    private final BorderGuard borders = new BorderGuard(this);

    public void register(IEventBus events) {
        events.addListener(this::onServerStopped);
        borders.register(events);
    }

    public void add(StoryBlockEntity<?> block) {
        loaded.computeIfAbsent(block.getLevel(), level -> new LinkedHashSet<>()).add(block);
    }

    public void remove(StoryBlockEntity<?> block) {
        Set<StoryBlockEntity<?>> blocks = loaded.get(block.getLevel());
        if (blocks != null) blocks.remove(block);
    }

    public Collection<StoryBlockEntity<?>> in(Level level) {
        return loaded.getOrDefault(level, Set.of());
    }

    public <B extends StoryBlockEntity<?>> List<B> in(Level level, Class<B> type) {
        return in(level).stream().filter(type::isInstance).map(type::cast).toList();
    }

    /** Whether the player is at a quest location block of this name; several blocks may share one. */
    public boolean isAtLocation(ServerPlayer player, String name) {
        for (StoryBlockEntity<?> block : in(player.level())) {
            if (block instanceof LocationBlockEntity location && location.settings().isCalled(name)
                    && location.isAt(player)) {
                return true;
            }
        }
        return false;
    }

    private void onServerStopped(ServerStoppedEvent event) {
        loaded.clear();
        borders.clear();
    }
}

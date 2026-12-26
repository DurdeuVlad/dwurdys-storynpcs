package com.storynpcs.config;

import com.storynpcs.StoryNpcs;
import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.persistence.RuntimeTunablesStore;
import com.storynpcs.service.StoryNpcsApplicationService;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Brings the numbers of {@code storynpcs-server.toml} into the {@link RuntimeTunables} of the open
 * world, and changes made there back into the file.
 *
 * <p>StoryNPCs 1.5 and older kept such changes in the world, in {@code runtime_tunables.json}. What
 * differs from the default there still counts, over the file, until it is changed or reset.
 */
public final class TunableSettings implements StoryNpcsApplicationService.RuntimeTunablesPersister {

    private final RuntimeTunables live;
    private final RuntimeTunablesStore world;
    private final Map<String, String> fromWorld = new HashMap<>();

    public TunableSettings(RuntimeTunables live, RuntimeTunablesStore world) {
        this.live = live;
        this.world = world;
    }

    /** Reads what the world has of its own, then the file. */
    public synchronized void open() throws IOException {
        world.load().ifPresent(saved -> saved.values().forEach((name, value) -> {
            Setting<Long> known = ServerSettings.tunables().get(name);
            if (known != null && !known.defaultValue().toString().equals(value)) fromWorld.put(name, value);
        }));
        if (!fromWorld.isEmpty()) {
            StoryNpcs.LOGGER.info("Settings that an older StoryNPCs saved in this world count over {}: {}",
                    "storynpcs-server.toml", fromWorld);
        }
        apply();
    }

    /** Takes over the file as it is now. */
    public synchronized void apply() {
        Map<String, String> values = new HashMap<>();
        ServerSettings.tunables().forEach((name, setting) -> values.put(name, Long.toString(setting.get())));
        values.putAll(fromWorld);
        var problems = live.adopt(values);
        if (problems.hasErrors()) {
            // Each number is fine by itself, or the file would have been corrected: it is the order of the distances.
            StoryNpcs.LOGGER.warn("The distances sim.band.* are ignored: {}", problems.formatReport(3));
            ServerSettings.tunables().forEach((name, setting) -> {
                if (name.startsWith("sim.band.")) values.put(name, Long.toString(setting.defaultValue()));
            });
            live.adopt(values);
        }
    }

    @Override
    public synchronized void persist(long revision, Map<String, String> snapshot) throws IOException {
        fromWorld.entrySet().removeIf(old -> !old.getValue().equals(snapshot.get(old.getKey())));
        try {
            ServerSettings.tunables().forEach((name, setting) -> {
                long value = Long.parseLong(snapshot.get(name).trim());
                if (!fromWorld.containsKey(name) && setting.get() != value) setting.put(value);
            });
            ServerSettings.save();
        } catch (RuntimeException failure) {
            throw new IOException("storynpcs-server.toml: " + failure.getMessage(), failure);
        }
        world.save(revision, fromWorld);
    }
}

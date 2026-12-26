package com.storynpcs.lite;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** NPCs that died and are on their way back. Kept in a file, so a restart does not lose them. */
final class Respawns {
    /** The world by name: it may be loaded by another plugin after this one. */
    private record Entry(String npc, String world, List<Double> at, long dueMillis) {
        Location place() {
            World in = Bukkit.getWorld(world);
            return in == null ? null : new Location(in, at.get(0), at.get(1), at.get(2), at.get(3).floatValue(), 0);
        }
    }

    private final File file;
    private final Logger log;
    private final List<Entry> waiting = new ArrayList<>();

    Respawns(File file, Logger log) {
        this.file = file;
        this.log = log;
        for (Map<?, ?> row : YamlConfiguration.loadConfiguration(file).getMapList("waiting")) {
            if (row.get("npc") instanceof String npc && row.get("world") instanceof String world
                    && row.get("at") instanceof List<?> at && at.size() == 4 && row.get("due") instanceof Number due) {
                waiting.add(new Entry(npc, world,
                        at.stream().map(n -> ((Number) n).doubleValue()).toList(), due.longValue()));
            }
        }
    }

    void add(String npc, Location at, int seconds) {
        waiting.add(new Entry(npc, at.getWorld().getName(),
                List.of(at.getX(), at.getY(), at.getZ(), (double) at.getYaw()), System.currentTimeMillis() + seconds * 1000L));
        save();
    }

    /** Hands out those whose time has come. One in a place that nobody is near waits until somebody is. */
    void due(BiConsumer<String, Location> spawn) {
        long now = System.currentTimeMillis();
        List<Entry> ready = waiting.stream()
                .filter(e -> e.dueMillis() <= now && e.place() != null && e.place().isChunkLoaded()).toList();
        if (ready.isEmpty()) return;
        waiting.removeAll(ready);
        save();
        ready.forEach(e -> spawn.accept(e.npc(), e.place()));
    }

    private void save() {
        YamlConfiguration out = new YamlConfiguration();
        out.set("waiting", waiting.stream().map(e -> {
            Map<String, Object> row = new HashMap<>();
            row.put("npc", e.npc());
            row.put("world", e.world());
            row.put("at", e.at());
            row.put("due", e.dueMillis());
            return row;
        }).toList());
        try {
            out.save(file);
        } catch (IOException e) {
            log.log(Level.SEVERE, "Could not write " + file, e);
        }
    }
}

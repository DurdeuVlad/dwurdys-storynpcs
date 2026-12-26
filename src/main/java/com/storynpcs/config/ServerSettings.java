package com.storynpcs.config;

import com.storynpcs.admin.RuntimeTunables;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * The rules of a server: {@code config/storynpcs-server.toml}, or the copy in
 * {@code <world>/serverconfig/}, which wins for that world. A new setting is one more constant
 * here; the file and {@code /storynpcs config} follow by themselves, and tests ask for its name
 * in {@code en_us.json} and its row in {@code docs/CONFIGURATION.md}.
 *
 * <p>The game sends this file to every player who joins, so nothing secret may go in here.
 *
 * <p>Read a setting with {@link Setting#get} each time it is needed. Then a change applies at
 * once, whether it came from a command or from an editor on the disk.
 */
public final class ServerSettings {

    /** Texts of the settings screen: {@code <this><name of the setting or section>}. */
    public static final String LANG = "storynpcs.configuration.server.";

    private static final ModConfigSpec.Builder FILE = new ModConfigSpec.Builder();
    private static final Map<String, Setting<?>> ALL = new LinkedHashMap<>();
    /** The numbers of {@link RuntimeTunables}, by the same names. */
    private static final Map<String, Setting<Long>> TUNABLES = new LinkedHashMap<>();

    public static final Setting<Boolean> NATURAL_SPAWN_ENABLED;

    static {
        section("naturalSpawn", "NPCs that appear by themselves near players, as your natural spawn rules say.");
        NATURAL_SPAWN_ENABLED = toggle("naturalSpawn.enabled", true,
                "Whether new ones appear. NPCs that are already there stay until they despawn.");

        section("dialogue", "Conversations.");
        section("script", "Scripts of NPCs and blocks.");
        section("schematic", "Buildings.");
        section("sim", "How much NPCs do, by the distance to the nearest player. For servers with very many NPCs.");
        section("sim.band", "How far each group of NPCs reaches, in blocks from the nearest player. Each number must be at least as high as the one before it.");
        section("sim.budget", "How often NPCs of each group do something, in ticks (20 are a second). 1 is every tick, -1 is never.");
        RuntimeTunables.keys().forEach((name, tunable) -> {
            if (tunable.about() != null) {
                TUNABLES.put(name, whole(name, tunable.defaultValue(), tunable.min(), tunable.max(), tunable.about()));
            }
        });
    }

    public static final ModConfigSpec SPEC = FILE.build();

    private ServerSettings() {}

    // ---- how a setting is declared ----

    private static void section(String name, String about) {
        FILE.comment(about).translation(LANG + name).push(name);
        FILE.pop(name.split("\\.").length);
    }

    private static Setting<Boolean> toggle(String name, boolean normally, String about) {
        return add(name, about, "true or false", FILE.comment(about, " Default: " + normally)
                .translation(LANG + name).define(name, normally), text -> switch (text) {
            case "true" -> Optional.of(true);
            case "false" -> Optional.of(false);
            default -> Optional.empty();
        });
    }

    private static Setting<Long> whole(String name, long normally, long min, long max, String about) {
        return add(name, about, min + " to " + max, FILE.comment(about)
                .translation(LANG + name).defineInRange(name, normally, min, max), text -> {
            try {
                return Optional.of(Long.parseLong(text)).filter(value -> value >= min && value <= max);
            } catch (NumberFormatException noNumber) {
                return Optional.empty();
            }
        });
    }

    private static <T> Setting<T> add(String name, String about, String allowed,
                                      ModConfigSpec.ConfigValue<T> value, Function<String, Optional<T>> parser) {
        Setting<T> setting = new Setting<>(name, about, allowed, value, parser);
        ALL.put(name, setting);
        return setting;
    }

    // ---- all of them ----

    /** Every setting, in the order of the file. */
    public static Collection<Setting<?>> all() { return Collections.unmodifiableCollection(ALL.values()); }

    public static Optional<Setting<?>> find(String name) { return Optional.ofNullable(ALL.get(name)); }

    public static List<String> sections() { return ALL.values().stream().map(Setting::section).distinct().toList(); }

    static Map<String, Setting<Long>> tunables() { return Collections.unmodifiableMap(TUNABLES); }

    /** Only while a world is open. */
    public static boolean isLoaded() { return SPEC.isLoaded(); }

    /** Writes the file. The game then reports a changed config, as after a change on the disk. */
    static void save() { SPEC.save(); }
}

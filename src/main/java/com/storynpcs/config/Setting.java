package com.storynpcs.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * One line of {@code storynpcs-server.toml}. The same object feeds the file, {@code /storynpcs config}
 * and the code that reads the value, so none of them can miss a setting.
 */
public sealed class Setting<T> permits IdListSetting {

    private final String name;
    private final String about;
    private final String allowed;
    private final List<String> choices;
    private final ModConfigSpec.ConfigValue<T> value;
    /** Reads what somebody typed; empty if it is no such value or out of range. */
    private final Function<String, Optional<T>> parser;
    /** The last change by a command or the code; null if there was none. */
    private Change<T> lastChange;

    private record Change<T>(T value, long nanoTime) {}

    Setting(String name, String about, String allowed, List<String> choices, ModConfigSpec.ConfigValue<T> value,
            Function<String, Optional<T>> parser) {
        this.name = name;
        this.about = about;
        this.allowed = allowed;
        this.choices = choices;
        this.value = value;
        this.parser = parser;
    }

    /** The path in the file with dots, which is also what the commands call it. */
    public String name() { return name; }

    /** The first part of the name; the commands list settings by it. */
    public String section() { return name.substring(0, name.indexOf('.')); }

    /** What it does, in English. */
    public String about() { return about; }

    /** Which values it takes, for example {@code 16 to 65536}. */
    public String allowed() { return allowed; }

    /** The words it takes; empty for a number. */
    public List<String> choices() { return choices; }

    /** The value in the file, or the default while no world is open. */
    public T get() { return ServerSettings.isLoaded() ? value.get() : value.getDefault(); }

    public T defaultValue() { return value.getDefault(); }

    public Optional<T> parse(String text) { return parser.apply(text.trim()); }

    /** Changes the value without writing the file, see {@link ServerSettings#save}. */
    synchronized void put(T changed) {
        lastChange = new Change<>(changed, System.nanoTime());
        value.set(changed);
    }

    /**
     * Puts a change of the last moments back if the game lost it, see {@link ServerSettings#keepRecentChanges}.
     *
     * @return whether it was lost
     */
    synchronized boolean keepRecentChange(long nanoTime) {
        if (lastChange == null || nanoTime - lastChange.nanoTime() > ServerSettings.RECENT_NANOS
                || value.get().equals(lastChange.value())) return false;
        value.set(lastChange.value());
        return true;
    }

    /** Changes the value and writes the file. */
    public void set(T changed) {
        put(changed);
        ServerSettings.save();
    }
}

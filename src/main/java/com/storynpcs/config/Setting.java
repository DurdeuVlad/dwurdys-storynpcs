package com.storynpcs.config;

import net.minecraftforge.common.ForgeConfigSpec;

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
    private final ForgeConfigSpec.ConfigValue<T> value;
    /** Reads what somebody typed; empty if it is no such value or out of range. */
    private final Function<String, Optional<T>> parser;

    Setting(String name, String about, String allowed, List<String> choices, ForgeConfigSpec.ConfigValue<T> value,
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
    void put(T changed) { value.set(changed); }

    /** Changes the value and writes the file. */
    public void set(T changed) {
        put(changed);
        ServerSettings.save();
    }
}

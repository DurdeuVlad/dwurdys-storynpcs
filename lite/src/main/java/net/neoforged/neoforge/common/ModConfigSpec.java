package net.neoforged.neoforge.common;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The settings of StoryNPCs as plugins keep them: {@code config.yml} with an explanation above each
 * line. NeoForge has the same settings in a TOML file.
 */
public final class ModConfigSpec {
    private final Map<String, List<String>> sections;
    private final Map<String, ConfigValue<?>> values;
    private static final List<String> ONLY_IN_THE_MOD =
            List.of("lifepath.", "irons_spellbooks.", "farmersdelight.", "levels.lifepathSkills",
                    "coins.", "auctions.", "blacksmiths.", "dungeons.");
    /** What Lite does not have yet is off, whatever the mod starts with. */
    private static final Set<String> OFF =
            Set.of("coins.wallet", "auctions.enabled", "blacksmiths.enabled", "dungeons.enabled");

    private Path file;
    private String lastRead;

    /** Settings about what a Paper server does not have. They keep their defaults and are not shown. */
    public static boolean isOnlyInTheMod(String name) { return ONLY_IN_THE_MOD.stream().anyMatch(name::startsWith); }

    private ModConfigSpec(Builder made) {
        sections = made.sections;
        values = made.values;
    }

    public boolean isLoaded() { return file != null; }

    /**
     * Reads the file, puts right what is missing or wrong in it, and writes it.
     * @param problem gets one sentence for each value that is not possible
     */
    public void open(Path path, Consumer<String> problem) throws IOException, InvalidConfigurationException {
        read(path, problem);
        file = path;
        save();
    }

    public void close() { file = null; }

    /** Whether somebody changed the file since it was read or written here. Then its values count now. */
    public boolean readAgainIfChanged(Consumer<String> problem) throws IOException, InvalidConfigurationException {
        if (file == null || !Files.exists(file) || Files.readString(file).equals(lastRead)) return false;
        read(file, problem);
        return true;
    }

    private void read(Path path, Consumer<String> problem) throws IOException, InvalidConfigurationException {
        String text = Files.exists(path) ? Files.readString(path) : "";
        lastRead = text;
        var yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        values.forEach((name, value) -> value.take(yaml.get(name), problem));
    }

    public void save() {
        if (file == null) return;
        var yaml = new YamlConfiguration();
        yaml.options().width(200);
        values.forEach((name, value) -> {
            if (!isOnlyInTheMod(name)) yaml.set(name, value.written());
        });
        sections.forEach((name, about) -> {
            if (!yaml.isConfigurationSection(name)) return;
            List<String> comment = new ArrayList<>(about);
            if (name.indexOf('.') < 0) comment.addFirst(null); // an empty line above
            yaml.setComments(name, comment);
        });
        values.forEach((name, value) -> {
            if (!isOnlyInTheMod(name)) yaml.setComments(name, value.about);
        });
        String text = yaml.saveToString();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text);
            lastRead = text;
        } catch (IOException e) {
            throw new IllegalStateException("cannot write " + file + ": " + e.getMessage(), e);
        }
    }

    public static final class ConfigValue<T> {
        private final String name;
        private final T normally;
        private final List<String> about;
        /** The value for what the file has; null if it is not possible. */
        private final Function<Object, T> reader;
        private volatile T value;

        private ConfigValue(String name, T normally, List<String> about, Function<Object, T> reader) {
            this.name = name;
            this.normally = normally;
            this.about = about;
            this.reader = reader;
            this.value = normally;
        }

        public T get() { return value; }

        public T getDefault() { return normally; }

        public void set(T changed) { value = Objects.requireNonNull(changed); }

        private void take(Object inFile, Consumer<String> problem) {
            T read = inFile == null ? normally : reader.apply(inFile);
            if (read == null) {
                problem.accept(name + ": " + inFile + " is not possible here, so the default counts: " + normally);
                read = normally;
            }
            value = read;
        }

        private Object written() { return value instanceof Enum<?> word ? word.name() : value; }
    }

    public static final class Builder {
        private final Map<String, List<String>> sections = new LinkedHashMap<>();
        private final Map<String, ConfigValue<?>> values = new LinkedHashMap<>();
        private List<String> comment = List.of();

        public Builder comment(String... lines) {
            comment = Arrays.stream(lines).map(String::strip).toList();
            return this;
        }

        public Builder translation(String key) { return this; }

        public Builder push(String section) {
            sections.put(section, comment);
            return this;
        }

        public Builder pop(int depth) { return this; }

        public ConfigValue<Boolean> define(String name, boolean normally) {
            return add(name, normally && !OFF.contains(name), comment, found -> found instanceof Boolean known ? known : null);
        }

        public ConfigValue<String> define(String name, String normally, Predicate<Object> possible) {
            return add(name, normally, comment, found -> possible.test(found) ? (String) found : null);
        }

        public ConfigValue<String> defineText(String name) {
            return add(name, "", comment, found -> found instanceof String text ? text : null);
        }

        public ConfigValue<Long> defineInRange(String name, long normally, long min, long max) {
            List<String> about = new ArrayList<>(comment);
            about.add("Default: " + normally + ". From " + min + " to " + max + ".");
            return add(name, normally, about, found -> found instanceof Number number
                    && number.doubleValue() == number.longValue() && number.longValue() >= min
                    && number.longValue() <= max ? number.longValue() : null);
        }

        @SafeVarargs
        public final <E extends Enum<E>> ConfigValue<E> defineEnum(String name, E normally, E... words) {
            List<String> about = new ArrayList<>(comment);
            about.add("One of: " + String.join(", ", Arrays.stream(words).map(Enum::name).toList()));
            return add(name, normally, about, found -> Arrays.stream(words)
                    .filter(word -> word.name().equalsIgnoreCase(String.valueOf(found))).findFirst().orElse(null));
        }

        public ConfigValue<List<?>> defineListAllowEmpty(String name, List<?> normally, Supplier<?> example,
                                                         Predicate<Object> possible) {
            return add(name, normally, comment, found -> found instanceof List<?> list
                    && list.stream().allMatch(possible) ? List.copyOf(list) : null);
        }

        private <T> ConfigValue<T> add(String name, T normally, List<String> about, Function<Object, T> reader) {
            var value = new ConfigValue<>(name, normally, about, reader);
            values.put(name, value);
            return value;
        }

        public ModConfigSpec build() { return new ModConfigSpec(this); }
    }
}

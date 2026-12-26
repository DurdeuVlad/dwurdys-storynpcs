package com.storynpcs.lite;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Every key of config.yml, once: the file, the config command and the plugin all go by this list. */
public final class Settings {
    /** min and max only matter for whole numbers. */
    public record Key(String path, Object standard, int min, int max) {
        /** The value in the right type, or null when it does not fit. */
        public Object parse(Object raw) {
            String text = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
            if (standard instanceof Boolean) {
                return text.equals("true") ? Boolean.TRUE : text.equals("false") ? Boolean.FALSE : null;
            }
            try {
                int number = Integer.parseInt(text);
                return number < min || number > max ? null : (Object) number;
            } catch (NumberFormatException e) {
                return null;
            }
        }

        public String allowed() {
            return standard instanceof Boolean ? "true or false" : "a whole number from " + min + " to " + max;
        }
    }

    public static final Key REACH = number("conversations.reachBlocks", 8, 2, 64);
    public static final Key WIDTH = number("conversations.windowWidth", 300, 100, 1000);
    public static final Key TURN = toggle("conversations.turnToPlayer", true);
    public static final Key SIDEBAR = toggle("sidebar.enabled", true);
    public static final Key SIDEBAR_QUESTS = number("sidebar.quests", 3, 1, 10);
    public static final Key SIDEBAR_OBJECTIVES = number("sidebar.objectives", 5, 1, 10);
    public static final Key TITLES = toggle("quests.titles", true);
    public static final Key SOUNDS = toggle("quests.sounds", true);
    public static final Key PROGRESS = toggle("quests.progressAboveHotbar", true);
    public static final Key REWARDS = toggle("quests.rewardsInChat", true);
    public static final Key SHOPS = toggle("shops.enabled", true);
    public static final Key RESPAWNING = toggle("respawning.enabled", true);
    public static final Key SKINS = toggle("npcs.resourcePackSkins", false);

    public static final List<Key> ALL = List.of(REACH, WIDTH, TURN, SIDEBAR, SIDEBAR_QUESTS, SIDEBAR_OBJECTIVES,
            TITLES, SOUNDS, PROGRESS, REWARDS, SHOPS, RESPAWNING, SKINS);

    private Map<Key, Object> values = Map.of();

    private static Key toggle(String path, boolean standard) {
        return new Key(path, standard, 0, 0);
    }

    private static Key number(String path, int standard, int min, int max) {
        return new Key(path, standard, min, max);
    }

    public static Key find(String path) {
        return ALL.stream().filter(k -> k.path().equalsIgnoreCase(path)).findFirst().orElse(null);
    }

    /** Takes over what the file says. A missing key gets its default, a value that does not fit too, with a warning. */
    public void read(Function<String, Object> file, Consumer<String> warn) {
        Map<Key, Object> fresh = new HashMap<>();
        for (Key key : ALL) {
            Object raw = file.apply(key.path());
            Object value = raw == null ? key.standard() : key.parse(raw);
            if (value == null) {
                warn.accept("config.yml: " + key.path() + " is \"" + raw + "\" but has to be " + key.allowed()
                        + ". Using " + key.standard() + ".");
                value = key.standard();
            }
            fresh.put(key, value);
        }
        values = fresh;
    }

    public Object get(Key key) {
        return values.getOrDefault(key, key.standard());
    }

    public boolean on(Key key) {
        return (Boolean) get(key);
    }

    public int amount(Key key) {
        return (Integer) get(key);
    }
}

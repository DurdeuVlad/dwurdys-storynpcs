package com.storynpcs.config;

import com.storynpcs.domain.auction.ItemFilter;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A list of ids such as {@code minecraft:the_nether}. {@code othermod:*} stands for all ids of one mod.
 * A list of items also takes tags, such as {@code #minecraft:swords}.
 */
public final class IdListSetting extends Setting<List<String>> {

    private static final Pattern ENTRY = Pattern.compile("[a-z0-9_.-]+:(\\*|[a-z0-9_./-]+)");

    IdListSetting(String name, String about, boolean items, ModConfigSpec.ConfigValue<List<String>> value) {
        super(name, about, items ? "ids, #tags, or modid:* for all of a mod" : "ids, or modid:* for all of a mod", List.of(), value,
                text -> read(text, items));
    }

    static boolean isEntry(String text, boolean items) {
        return items ? ItemFilter.isEntry(text) : ENTRY.matcher(text).matches();
    }

    /** Reads {@code a:b, c:d}, with or without the brackets of the file. */
    private static Optional<List<String>> read(String text, boolean items) {
        String inside = text.startsWith("[") && text.endsWith("]") ? text.substring(1, text.length() - 1) : text;
        List<String> entries = new ArrayList<>();
        for (String entry : inside.replace("\"", "").trim().split("[,\\s]+")) {
            if (entry.isEmpty()) continue;
            if (!isEntry(entry, items)) return Optional.empty();
            if (!entries.contains(entry)) entries.add(entry);
        }
        return Optional.of(List.copyOf(entries));
    }

    public boolean covers(String id) {
        List<String> entries = get();
        return !entries.isEmpty()
                && (entries.contains(id) || entries.contains(id.substring(0, id.indexOf(':') + 1) + "*"));
    }

    /** The list with one more entry, at its end. */
    public List<String> with(String entry) {
        List<String> entries = new ArrayList<>(get());
        entries.add(entry);
        return List.copyOf(entries);
    }

    public List<String> without(String entry) {
        return get().stream().filter(other -> !other.equals(entry)).toList();
    }
}

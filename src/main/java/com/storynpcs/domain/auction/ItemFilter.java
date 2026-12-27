package com.storynpcs.domain.auction;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Which items a list means: {@code minecraft:diamond}, {@code #minecraft:swords} or {@code othermod:*}. */
public final class ItemFilter {

    private static final Pattern ENTRY = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+|[a-z0-9_.-]+:\\*");

    private ItemFilter() {}

    public static boolean isEntry(String text) { return text != null && ENTRY.matcher(text).matches(); }

    /** Reads entries with commas or spaces between them; empty when one of them is wrong. */
    public static Optional<List<String>> parse(String text) {
        var entries = new LinkedHashSet<String>();
        for (String entry : text.trim().split("[,\\s]+")) {
            if (entry.isEmpty()) continue;
            if (!isEntry(entry)) return Optional.empty();
            entries.add(entry);
        }
        return Optional.of(new ArrayList<>(entries));
    }

    /**
     * @param itemId with its namespace
     * @param hasTag whether the item is in the tag with this id, without the {@code #}
     */
    public static boolean covers(List<String> entries, String itemId, Predicate<String> hasTag) {
        for (String entry : entries) {
            if (entry.startsWith("#") ? hasTag.test(entry.substring(1))
                    : entry.endsWith(":*") ? itemId.startsWith(entry.substring(0, entry.length() - 1))
                    : entry.equals(itemId)) return true;
        }
        return false;
    }
}

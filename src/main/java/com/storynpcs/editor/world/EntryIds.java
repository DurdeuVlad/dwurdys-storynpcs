package com.storynpcs.editor.world;

import com.storynpcs.domain.common.NamespacedId;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

/** Ids for entries made on the StoryNPCs screen, so nobody has to think of one. */
public final class EntryIds {

    private static final int MAX_LENGTH = 48;

    private EntryIds() {}

    /**
     * An id that reads like the name: "Fântâna Veche" becomes storynpcs:fantana_veche.
     *
     * @param fallback the id's path for a name without a single usable letter
     * @param taken    whether something has that id already; a number behind it makes the next one
     */
    public static NamespacedId forName(String name, String fallback, Predicate<NamespacedId> taken) {
        String plain = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (plain.length() > MAX_LENGTH) plain = plain.substring(0, MAX_LENGTH).replaceAll("_+$", "");
        String path = plain.isEmpty() ? fallback : plain;
        NamespacedId id = NamespacedId.of(NamespacedId.DEFAULT_NAMESPACE, path);
        for (int i = 2; taken.test(id); i++) id = NamespacedId.of(NamespacedId.DEFAULT_NAMESPACE, path + "_" + i);
        return id;
    }
}

package com.storynpcs.editor.form;

import java.util.List;

/**
 * A text of an editor form: a language key with its arguments, or a plain text
 * for names that come from the world. The form stays free of Minecraft
 * classes; the screen turns this into a component.
 */
public record FormText(String key, String literal, List<Object> args) {

    public static final String PREFIX = "gui.storynpcs.npc_form.";

    /** {@code path} is the part of the language key after {@link #PREFIX}. */
    public static FormText of(String path, Object... args) {
        return new FormText(PREFIX + path, null, List.of(args));
    }

    public static FormText literal(String text) {
        return new FormText(null, text == null ? "" : text, List.of());
    }
}

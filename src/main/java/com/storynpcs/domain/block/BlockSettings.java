package com.storynpcs.domain.block;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;

import java.util.ArrayList;
import java.util.List;

/**
 * What an author sets on one placed block. The setters refuse values the block
 * could not work with, so settings that were read are always usable.
 */
public abstract class BlockSettings {

    public static final int MAX_CONDITIONS = 8;
    public static final int MAX_SCRIPTS = 8;
    public static final int MAX_NAME = 64;
    public static final int MAX_MESSAGE = 256;

    static int within(String what, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(what + " must be from " + min + " to " + max);
        }
        return value;
    }

    static String text(String what, String value, int max) {
        String text = value == null ? "" : value.trim();
        if (text.length() > max) {
            throw new IllegalArgumentException(what + " is longer than " + max + " characters");
        }
        return text;
    }

    static List<DialogueCondition> conditions(List<DialogueCondition> conditions) {
        return checked("conditions", conditions, MAX_CONDITIONS);
    }

    static List<NamespacedId> scripts(List<NamespacedId> scripts) {
        return checked("scripts", scripts, MAX_SCRIPTS);
    }

    private static <T> List<T> checked(String what, List<T> values, int max) {
        List<T> checked = new ArrayList<>();
        if (values != null) {
            for (T value : values) {
                if (value == null) throw new IllegalArgumentException(what + " cannot contain null");
                checked.add(value);
            }
        }
        if (checked.size() > max) {
            throw new IllegalArgumentException("a block cannot have more than " + max + " " + what);
        }
        return checked;
    }
}

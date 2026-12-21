package com.storynpcs.client.ui;

import net.minecraft.client.resources.language.I18n;

/** Screen text that is drawn or measured as a plain string, in the player's language. */
public final class UiText {

    private UiText() {}

    public static String tr(String key, Object... args) {
        return I18n.get(key, args);
    }
}

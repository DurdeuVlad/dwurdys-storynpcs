package com.storynpcs.runtime;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Text the server sends to players. It carries its English wording along, since a player may
 * have an older release of the same minor version, which does not know the newest texts yet.
 */
public final class PlayerText {

    private PlayerText() {}

    public static MutableComponent of(String key, Object... args) {
        return Component.translatableWithFallback(key, Language.getInstance().getOrDefault(key), args);
    }
}

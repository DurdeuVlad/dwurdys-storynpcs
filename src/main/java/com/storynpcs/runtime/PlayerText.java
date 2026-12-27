package com.storynpcs.runtime;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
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

    /** For windows that get their texts as part of a larger record. */
    public static String toJson(HolderLookup.Provider registries, Component text) {
        return ComponentSerialization.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), text)
                .getOrThrow().toString();
    }

    /** What {@link #toJson} wrote; nothing at all when it cannot be read. */
    public static Component fromJson(HolderLookup.Provider registries, String json) {
        if (json.isEmpty()) return Component.empty();
        try {
            return ComponentSerialization.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE),
                    JsonParser.parseString(json)).result().orElseGet(Component::empty);
        } catch (JsonParseException e) {
            return Component.empty();
        }
    }
}

package com.storynpcs.network;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

/** Chat components as JSON text, for payloads that carry a whole view as one JSON document. */
public final class ComponentJson {

    private ComponentJson() {}

    public static String toJson(Component component, HolderLookup.Provider registries) {
        return ComponentSerialization.CODEC.encodeStart(
                registries.createSerializationContext(JsonOps.INSTANCE), component).getOrThrow().toString();
    }

    /** @throws RuntimeException when the text is not a component */
    public static Component fromJson(String json, HolderLookup.Provider registries) {
        return ComponentSerialization.CODEC.parse(
                registries.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(json)).getOrThrow();
    }
}

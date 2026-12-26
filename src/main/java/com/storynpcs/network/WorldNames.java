package com.storynpcs.network;

import com.storynpcs.domain.common.NamespacedId;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/** Readable names for things that Minecraft only has an id for. */
public final class WorldNames {

    private WorldNames() {}

    /** "The Nether" instead of minecraft:the_nether; dimensions of mods show the readable part of their id. */
    public static Component dimension(String id) {
        return switch (id) {
            case "minecraft:overworld", "minecraft:the_nether", "minecraft:the_end" ->
                    Component.translatable("gui.storynpcs.world.dimension." + id.substring(id.indexOf(':') + 1));
            default -> Component.literal(readable(NamespacedId.of(id)));
        };
    }

    public static MutableComponent biome(String id) {
        return Component.translatable(Util.makeDescriptionId("biome", ResourceLocation.parse(id)));
    }

    /** The end of an id as words: storynpcs:mill/old_mill becomes "Old mill". */
    static String readable(NamespacedId id) {
        String words = leaf(id).replace('_', ' ').trim();
        return words.isEmpty() ? id.toString() : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    static String leaf(NamespacedId id) {
        return id == null ? "" : id.getPath().substring(id.getPath().lastIndexOf('/') + 1);
    }
}

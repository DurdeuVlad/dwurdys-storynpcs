package com.storynpcs.lite;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.YamlConfiguration;

/** The words of messages.yml. A text the server's file lacks comes from the plugin's own file. */
final class Messages {
    private YamlConfiguration texts;

    Messages(YamlConfiguration standard) {
        texts = standard;
    }

    void use(YamlConfiguration file, YamlConfiguration standard) {
        file.setDefaults(standard);
        texts = file;
    }

    Component get(String key, TagResolver... words) {
        return MiniMessage.miniMessage().deserialize(texts.getString(key, key), words);
    }

    static TagResolver word(String name, Object value) {
        return value instanceof Component component ? Placeholder.component(name, component)
                : Placeholder.unparsed(name, String.valueOf(value));
    }
}

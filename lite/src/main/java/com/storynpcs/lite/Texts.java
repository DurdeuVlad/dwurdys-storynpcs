package com.storynpcs.lite;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.translation.GlobalTranslator;
import net.kyori.adventure.translation.Translator;
import net.kyori.adventure.util.TriState;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FormattedCharSequence;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills in the mod's texts on the server, because the client does not have them. An owner can
 * change every one of them, and add languages, in files like {@code lang/en_us.json}.
 */
public final class Texts implements Translator {
    private static final String FALLBACK = "en_us";
    private static final Pattern PLACE = Pattern.compile("%(?:(\\d+)\\$)?([%sd])");

    private final JavaPlugin plugin;
    private final Path folder;
    private final Map<String, Map<String, String>> languages = new ConcurrentHashMap<>();

    private Texts(JavaPlugin plugin) {
        this.plugin = plugin;
        folder = plugin.getDataFolder().toPath().resolve("lang");
    }

    static Texts register(JavaPlugin plugin) {
        Texts texts = new Texts(plugin);
        GlobalTranslator.translator().addSource(texts);
        Language.inject(texts.new ForServer(Language.getInstance()));
        return texts;
    }

    /** What Minecraft itself writes, such as to the console, in English like everything there. */
    private final class ForServer extends Language {
        private final Language minecraft;

        ForServer(Language minecraft) { this.minecraft = minecraft; }

        @Override public String getOrDefault(String key, String fallback) {
            String own = language(FALLBACK).get(key);
            return own != null ? own : minecraft.getOrDefault(key, fallback);
        }

        @Override public boolean has(String key) { return language(FALLBACK).containsKey(key) || minecraft.has(key); }

        @Override public boolean isDefaultRightToLeft() { return minecraft.isDefaultRightToLeft(); }

        @Override public FormattedCharSequence getVisualOrder(FormattedText text) { return minecraft.getVisualOrder(text); }
    }

    /** A text of the mod as this player reads it. */
    public static Component render(ServerPlayer player, net.minecraft.network.chat.Component text) {
        return GlobalTranslator.render(PaperAdventure.asAdventure(text), player.getBukkitEntity().locale());
    }

    /** The same, for Minecraft's own packets. */
    public static net.minecraft.network.chat.Component vanilla(ServerPlayer player, net.minecraft.network.chat.Component text) {
        return PaperAdventure.asVanilla(render(player, text));
    }

    /** For what is kept, such as the name of an item: the client fills in nothing there. */
    public static net.minecraft.network.chat.Component written(net.minecraft.network.chat.Component text) {
        return PaperAdventure.asVanilla(GlobalTranslator.render(PaperAdventure.asAdventure(text), Locale.US));
    }

    void reload() { languages.clear(); }

    @Override public Key name() { return Key.key("storynpcs", "texts"); }

    @Override public TriState hasAnyTranslations() { return TriState.TRUE; }

    @Override public MessageFormat translate(String key, Locale locale) { return null; }

    @Override public Component translate(TranslatableComponent text, Locale locale) {
        String pattern = find(text.key(), locale);
        if (pattern == null) return null;
        TextComponent.Builder result = Component.text().style(text.style());
        Matcher places = PLACE.matcher(pattern);
        int done = 0;
        int next = 0;
        while (places.find()) {
            if (places.start() > done) result.append(Component.text(pattern.substring(done, places.start())));
            done = places.end();
            if (places.group(2).equals("%")) {
                result.append(Component.text("%"));
                continue;
            }
            int number = places.group(1) == null ? next++ : Integer.parseInt(places.group(1)) - 1;
            if (number >= 0 && number < text.arguments().size()) {
                result.append(GlobalTranslator.render(text.arguments().get(number).asComponent(), locale));
            }
        }
        if (done < pattern.length()) result.append(Component.text(pattern.substring(done)));
        for (Component child : text.children()) result.append(GlobalTranslator.render(child, locale));
        return result.build();
    }

    /** The text itself, for the places that need plain words. */
    String find(String key, Locale locale) {
        String text = language(locale.toString().toLowerCase(Locale.ROOT)).get(key);
        return text != null ? text : language(FALLBACK).get(key);
    }

    private Map<String, String> language(String name) {
        return languages.computeIfAbsent(name, this::load);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> load(String name) {
        Map<String, String> texts = new HashMap<>();
        if (!name.matches("[a-z0-9_]+")) return texts;
        ObjectMapper json = new ObjectMapper();
        try (InputStream own = plugin.getResource("assets/storynpcs/lang/" + name + ".json");
             InputStream lite = plugin.getResource("lang/" + name + ".json")) {
            if (own != null) texts.putAll(json.readValue(own, Map.class));
            if (lite != null) texts.putAll(json.readValue(lite, Map.class));
        } catch (IOException e) {
            plugin.getLogger().severe("The texts for " + name + " in the plugin cannot be read: " + e.getMessage());
        }
        Path changed = folder.resolve(name + ".json");
        if (Files.isRegularFile(changed)) {
            try {
                texts.putAll(json.readValue(changed.toFile(), Map.class));
            } catch (IOException e) {
                plugin.getLogger().warning(changed + " cannot be read, so the usual texts are used: " + e.getMessage());
            }
        }
        return texts;
    }
}

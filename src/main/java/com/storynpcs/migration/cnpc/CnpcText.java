package com.storynpcs.migration.cnpc;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Texts, commands and ids of CustomNPCs in the form StoryNPCs uses. */
final class CnpcText {

    static final String NAMESPACE = "cnpc";

    private static final Pattern COLOR = Pattern.compile("&([0-9a-fk-orA-FK-OR])");
    private static final Pattern PLAYER = Pattern.compile("\\{player}|@p(?![A-Za-z0-9_\\[])");
    private static final Pattern SCENE = Pattern.compile("(^|\\brun\\s+)/?noppes\\s+scene\\s+(start|reset|stop)\\s+(\\S+)");
    /** A command that depends on where it runs or whom it finds nearby. */
    private static final Pattern PLACED = Pattern.compile("[~^]|@[pesan]\\b\\[?");

    private static final int[] COLORS = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00,
            0xAAAAAA, 0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    private CnpcText() {}

    static String id(String path) {
        return NAMESPACE + ":" + path;
    }

    static String dialogId(int id) { return id("dialog_" + id); }
    static String questId(int id) { return id("quest_" + id); }
    static String placeId(int id) { return id("place_" + id); }
    static String factionId(int id) { return id("faction_" + id); }

    /** Text said to a player. */
    static String said(String text) {
        String plain = text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n');
        plain = PLAYER.matcher(plain).replaceAll("@player").replace("@target", "@player");
        return COLOR.matcher(plain).replaceAll("\u00a7$1");
    }

    /**
     * A command that StoryNPCs runs from the server console. CustomNPCs runs it
     * where the NPC stands; the player is right in front of the NPC then.
     */
    static String command(String command) {
        String text = ownCommand(command);
        if (text.isEmpty()) return "";
        String named = text.replaceAll("@p(?![A-Za-z0-9_\\[])", "%player%");
        return PLACED.matcher(named).find() ? "execute at %player% run " + named : named;
    }

    /** A command that the NPC itself runs from where it stands, as in CustomNPCs. */
    static String ownCommand(String command) {
        String text = command == null ? "" : command.trim();
        while (text.startsWith("/")) text = text.substring(1).trim();
        text = text.replace("@dp", "%player%").replace("{player}", "%player%");
        return SCENE.matcher(text).replaceAll(scene -> Matcher.quoteReplacement(scene.group(1) + "storynpcs scene "
                + (scene.group(2).equals("start") ? "start " : "cancel ") + CnpcScenes.id(scene.group(3))));
    }

    static boolean needsCustomNpcs(String command) {
        return Pattern.compile("(^|\\brun\\s+)/?(noppes|customnpcs|kamkeel)\\b").matcher(command).find()
                || command.contains("customnpcs:");
    }

    /** The chat colour closest to {@code rgb}, as a code in front of the text; white needs none. */
    static String colored(String text, int rgb) {
        int best = 15;
        long bestDistance = Long.MAX_VALUE;
        for (int i = 0; i < COLORS.length; i++) {
            long r = ((COLORS[i] >> 16) & 255) - ((rgb >> 16) & 255);
            long g = ((COLORS[i] >> 8) & 255) - ((rgb >> 8) & 255);
            long b = (COLORS[i] & 255) - (rgb & 255);
            long distance = 2 * r * r + 4 * g * g + 3 * b * b;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best == 15 ? text : "\u00a7" + Integer.toHexString(best) + text;
    }

    /** An id made from a name; letters with accents lose them, and names in other alphabets give "npc". */
    static String slug(String name) {
        String plain = Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        String slug = plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]+", "_").replaceAll("^[_.]+|[_.]+$", "");
        return slug.isBlank() ? "npc" : slug.substring(0, Math.min(slug.length(), 64));
    }

    static String unique(String wanted, Set<String> taken) {
        String free = wanted;
        for (int n = 2; !taken.add(free); n++) free = wanted + "_" + n;
        return free;
    }

    /** {@code entity.minecraft.zombie} and {@code minecraft:zombie} are the same mob; null for anything else. */
    static String entityType(String target) {
        String text = target.trim();
        if (text.startsWith("entity.")) {
            String[] parts = text.split("\\.", 3);
            text = parts.length == 3 ? parts[1] + ":" + parts[2].replace('.', '/') : text;
        }
        return text.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") ? text : null;
    }

    static boolean isId(String text) {
        return text != null && text.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");
    }
}

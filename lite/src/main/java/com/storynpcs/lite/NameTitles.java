package com.storynpcs.lite;

import io.papermc.paper.adventure.PaperAdventure;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Titles behind the names of players in the chat and in the list of players. They are added to what
 * other plugins make of a name, so a rank before it or a nickname stays.
 */
public final class NameTitles implements Listener {
    /** Read while a message is on its way, outside the server's own thread. */
    private static final Map<UUID, net.kyori.adventure.text.Component> CHAT = new ConcurrentHashMap<>();
    private static final Map<UUID, Listed> LISTED = new HashMap<>();

    /**
     * What was written into the list of players.
     *
     * @param before  what stood there without the title, null for the plain name
     * @param text    what was asked for
     * @param written how the player keeps it
     */
    private record Listed(Component before, Component text, Component written) {}

    NameTitles() {}

    static void forget(UUID player) {
        CHAT.remove(player);
        LISTED.remove(player);
    }

    /** @param title with a space before it, or null */
    public static void inChat(ServerPlayer player, Component title) {
        if (title == null) CHAT.remove(player.getUUID());
        else CHAT.put(player.getUUID(), PaperAdventure.asAdventure(title));
    }

    /** After the plugins that decide how the chat looks. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void on(AsyncChatEvent event) {
        var title = CHAT.get(event.getPlayer().getUniqueId());
        if (title == null) return;
        var usual = event.renderer();
        event.renderer((sender, name, message, reader) -> usual.render(sender, name.append(title), message, reader));
    }

    /** Asked again and again, because another plugin or a team can change the name at any time. */
    public static void inTabList(ServerPlayer player, Component title) {
        Listed last = LISTED.get(player.getUUID());
        if (last == null && title == null) return;
        boolean isOurs = last != null && last.written().equals(player.listName);
        Component before = isOurs ? last.before() : player.listName;
        if (title == null) {
            LISTED.remove(player.getUUID());
            if (isOurs) write(player, before);
            return;
        }
        Component text = Component.empty().append(before != null ? before
                : PlayerTeam.formatNameForTeam(player.getTeam(), player.getName())).append(title);
        if (isOurs && text.equals(last.text())) return;
        write(player, text);
        LISTED.put(player.getUUID(), new Listed(before, text, player.listName));
    }

    private static void write(ServerPlayer player, Component name) {
        player.getBukkitEntity().playerListName(name == null ? null : PaperAdventure.asAdventure(name));
    }
}

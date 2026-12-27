package com.storynpcs.runtime.title;

import com.storynpcs.StoryNpcs;
import com.storynpcs.api.event.StoryNpcsEvent;
import com.storynpcs.api.event.TitleEvent;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.panel.PlayerPanels.TitleRow;
import com.storynpcs.domain.title.Title;
import com.storynpcs.domain.title.TitleNews;
import com.storynpcs.network.ClientboundTitlePayload;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import com.storynpcs.compat.net.PacketDistributor;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Gives players the titles whose conditions they meet and shows the one that each of them wears.
 * A title is always added to the name, never written into it, so that the prefixes, colors and
 * nicknames of teams and other mods stay as they are.
 */
public final class PlayerTitles {

    private static final int PERIOD_TICKS = 40;
    private static final String KEY = "message.storynpcs.title.";

    /** What others were told last about a player; a player who comes back to life is a new object. */
    private record Shown(ServerPlayer player, ClientboundTitlePayload overHead, MutableComponent inChat, boolean inTabList) {}

    private final StoryNpcs mod;
    private final Map<UUID, Shown> shown = new HashMap<>();
    /** Who has each player in sight. */
    private final Map<UUID, Set<ServerPlayer>> watchers = new HashMap<>();

    public PlayerTitles(StoryNpcs mod) {
        this.mod = mod;
    }

    public void register(IEventBus bus) {
        bus.addListener(this::onStartTracking);
        bus.addListener(this::onStopTracking);
        bus.addListener(this::onLogin);
        bus.addListener(this::onLogout);
        bus.addListener(this::onRespawn);
        bus.addListener(EventPriority.LOWEST, this::onTabListName);
    }

    public void clear() {
        shown.clear();
        watchers.clear();
    }

    // ---- which one ----

    /** The title that others see now; empty when there is none, or it is switched off. */
    public Optional<Title> wornBy(ServerPlayer player) {
        if (!ServerSettings.TITLES_ENABLED.get() || mod.getProgressionRepository() == null) return Optional.empty();
        NamespacedId worn = mod.getProgressionRepository().getOrCreate(player.getUUID()).getWornTitle();
        return worn == null ? Optional.empty() : mod.getRegistry().getTitle(worn).filter(Title::isEnabled);
    }

    /** For the journal: what the player has, then what they can still earn, except for what is secret. */
    public List<TitleRow> rowsFor(ServerPlayer player) {
        if (!ServerSettings.TITLES_ENABLED.get()) return List.of();
        var progression = mod.getProgressionRepository().getOrCreate(player.getUUID());
        return mod.getRegistry().getAllTitles().stream().filter(Title::isEnabled)
                .map(title -> new TitleRow(title.getId().toString(), title.getName(), title.getColor(), title.getAbout(),
                        progression.getEarnedTitles().contains(title.getId()),
                        title.getId().equals(progression.getWornTitle()), title.isHidden()))
                .filter(row -> row.earned() || !row.hidden())
                .sorted(Comparator.comparing(TitleRow::earned).reversed().thenComparing(TitleRow::name))
                .toList();
    }

    // ---- earning ----

    public void onServerTick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if ((server.getTickCount() + player.getId()) % PERIOD_TICKS != 0 || player instanceof FakePlayer) continue;
            if (ServerSettings.TITLES_ENABLED.get()) checkConditions(player);
            refresh(player);
        }
    }

    /** Gives what the player has earned by now, and takes what holds only while its conditions do. */
    public void checkConditions(ServerPlayer player) {
        var service = mod.getApplicationService();
        var earned = mod.getProgressionRepository().getOrCreate(player.getUUID()).getEarnedTitles();
        for (Title title : mod.getRegistry().getAllTitles()) {
            if (!title.isEnabled() || title.getConditions().isEmpty()) continue;
            boolean has = earned.contains(title.getId());
            if (has && title.isKeep()) continue;
            if (service.meetsConditions(player.getUUID(), title.getConditions()) == has) continue;
            if (has) service.loseTitle(player.getUUID(), title.getId());
            else service.earnTitle(player.getUUID(), title.getId());
        }
    }

    public void onStoryEvent(StoryNpcsEvent event) {
        if (!(event instanceof TitleEvent news)) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(news.playerUuid());
        if (player == null || player.connection == null) return;
        refresh(player);
        if (!ServerSettings.TITLES_ENABLED.get()) return;
        mod.getRegistry().getTitle(news.titleId()).filter(Title::isEnabled).ifPresent(title -> tell(player, title, news.kind()));
    }

    private void tell(ServerPlayer player, Title title, TitleEvent.Kind kind) {
        TitleNews readers = ServerSettings.TITLES_ANNOUNCE.get();
        if (readers == TitleNews.NOBODY) return;
        if (kind == TitleEvent.Kind.LOST) {
            player.sendSystemMessage(PlayerText.of(KEY + "lost", text(title)));
        } else if (kind == TitleEvent.Kind.EARNED) {
            String command = "/storynpcs title wear " + title.getId();
            player.sendSystemMessage(PlayerText.of(KEY + "earned", text(title)).append(" ")
                    .append(PlayerText.of(KEY + "wear").withStyle(style -> style.withColor(ChatFormatting.AQUA)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))))));
            if (readers != TitleNews.EVERYBODY) return;
            for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
                if (other != player) {
                    other.sendSystemMessage(PlayerText.of(KEY + "earned_by", player.getDisplayName(), text(title)));
                }
            }
        }
    }

    public static MutableComponent text(Title title) {
        return Component.literal(title.getName()).withStyle(style -> style.withColor(title.getColor()));
    }

    // ---- showing ----

    /** Brings what everybody sees of this player's title up to date. */
    public void refresh(ServerPlayer player) {
        Shown before = shown.get(player.getUUID());
        Title worn = wornBy(player).orElse(null);
        ClientboundTitlePayload overHead = overHead(player, worn);
        boolean inTabList = worn != null && ServerSettings.TITLES_IN_TAB_LIST.get();
        MutableComponent inChat = worn == null || !ServerSettings.TITLES_IN_CHAT.get() ? null : behindName(worn);

        // A player who came back to life or from the End is a new object, without what was added to the old one.
        MutableComponent added = before == null || before.player() != player ? null : before.inChat();
        if (Objects.equals(added, inChat)) {
            inChat = added;
        } else {
            if (added != null) player.getSuffixes().removeIf(suffix -> suffix == added);
            if (inChat != null) player.getSuffixes().add(inChat);
        }
        shown.put(player.getUUID(), new Shown(player, overHead, inChat, inTabList));
        // Tells the players only when the name in the list is another one than before.
        if (inTabList || before != null && before.inTabList()) player.refreshTabListName();
        if (before == null ? overHead.text().isEmpty() : before.overHead().equals(overHead)) return;
        send(player, overHead);
        for (ServerPlayer watcher : watchers.getOrDefault(player.getUUID(), Set.of())) send(watcher, overHead);
    }

    private static MutableComponent behindName(Title title) {
        return Component.literal(" [").withStyle(ChatFormatting.GRAY).append(text(title))
                .append(Component.literal("]"));
    }

    private static ClientboundTitlePayload overHead(ServerPlayer player, Title worn) {
        return worn == null || !ServerSettings.TITLES_OVER_HEAD.get()
                ? new ClientboundTitlePayload(player.getUUID(), "", 0)
                : new ClientboundTitlePayload(player.getUUID(), worn.getName(), worn.getColor());
    }

    private static void send(ServerPlayer to, ClientboundTitlePayload payload) {
        if (PacketDistributor.canReceive(to)) PacketDistributor.sendToPlayer(to, payload);
    }

    // ---- events ----

    private void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof ServerPlayer seen) || !(event.getEntity() instanceof ServerPlayer watcher)) return;
        watchers.computeIfAbsent(seen.getUUID(), id -> new HashSet<>()).add(watcher);
        // Also without a title, for a client that saw the player with one before.
        send(watcher, overHead(seen, wornBy(seen).orElse(null)));
    }

    private void onStopTracking(PlayerEvent.StopTracking event) {
        Set<ServerPlayer> seenBy = watchers.get(event.getTarget().getUUID());
        if (seenBy != null && event.getEntity() instanceof ServerPlayer watcher) seenBy.remove(watcher);
    }

    private void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) refresh(player);
    }

    private void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) refresh(player);
    }

    private void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        shown.remove(event.getEntity().getUUID());
        watchers.remove(event.getEntity().getUUID());
        watchers.values().forEach(seenBy -> seenBy.remove(event.getEntity()));
    }

    private void onTabListName(PlayerEvent.TabListNameFormat event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ServerSettings.isLoaded()
                || !ServerSettings.TITLES_IN_TAB_LIST.get()) return;
        wornBy(player).ifPresent(title -> {
            Component name = event.getDisplayName() != null ? event.getDisplayName()
                    : PlayerTeam.formatNameForTeam(player.getTeam(), player.getName());
            event.setDisplayName(Component.empty().append(name).append(behindName(title)));
        });
    }
}

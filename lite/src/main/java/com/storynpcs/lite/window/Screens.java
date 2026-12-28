package com.storynpcs.lite.window;

import com.storynpcs.client.NpcMusic;
import com.storynpcs.lite.Texts;
import com.storynpcs.lite.editor.Editors;
import com.storynpcs.lite.site.SiteLights;
import com.storynpcs.network.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/** Shows with what Minecraft has what the mod would open in its own screens. */
public final class Screens {
    /** Pictures and movements that a client without the mod cannot show. */
    private static final Set<CustomPacketPayload.Type<?>> NOT_SHOWN =
            Set.of(ClientboundAnimationsPayload.TYPE, ClientboundSkinPayload.TYPE,
                    ClientboundPlayerLevelPayload.TYPE, ClientboundWalletPayload.TYPE, ClientboundUpgradeRulesPayload.TYPE);

    private final JavaPlugin plugin;
    private final Answers answers;
    private final Rolls rolls = new Rolls(this::say);
    private final Tracker tracker = new Tracker();
    private final Overheads overheads = new Overheads();
    private final Surroundings surroundings = new Surroundings();
    private final Editors editors;
    private final Fades fades = new Fades();
    /** Who sees a scene through its camera now. */
    private final Map<UUID, Film> films = new HashMap<>();

    public Screens(JavaPlugin plugin, PayloadRegistrar mod) {
        this.plugin = plugin;
        answers = new Answers(mod);
        editors = new Editors(answers);
        plugin.getServer().getPluginManager().registerEvents(new Chest.Clicks(), plugin);
    }

    public static boolean shows(CustomPacketPayload.Type<?> type) { return !NOT_SHOWN.contains(type); }

    public void tick(ServerPlayer player, int tick) {
        overheads.tick(player, tick);
        tracker.tick(player, tick);
        surroundings.tick(player, tick);
        TaskBoard.tick(player, tick);
        AuctionHouse.tick(player, tick);
        Film film = films.get(player.getUUID());
        if (film != null && !film.tick(() -> answers.send(player, new ServerboundSkipCutscenePayload(false)))) endFilm(player);
        fades.tick(player);
        rolls.tick(player);
    }

    /** @param roll the dice that led to this line, or null */
    private void say(ServerPlayer player, ClientboundDialogueOpenPayload talk, com.storynpcs.service.CheckRoll roll) {
        Talk.show(player, answers, talk, roll);
    }

    private void film(ServerPlayer player, ClientboundCutscenePayload scene) {
        rolls.breakOff(player);
        if (scene.shots().isEmpty()) endFilm(player);
        else {
            films.put(player.getUUID(), new Film(player, scene, fades, films.get(player.getUUID())));
            tracker.setAway(player, true);
        }
    }

    private void endFilm(ServerPlayer player) {
        Film film = films.remove(player.getUUID());
        if (film == null) return;
        film.end();
        tracker.setAway(player, false);
        if (film.talk() != null && player.isAlive()) show(player, film.talk());
    }

    private void fade(ServerPlayer player, ClientboundFadePayload fade) {
        if (!films.containsKey(player.getUUID())) fades.start(player, fade, player.getId(), player.position());
    }

    /** The client starts anew, after a death or in another world. */
    public void startsAnew(ServerPlayer player) {
        overheads.forget(player);
        surroundings.startsAnew(player);
        fades.forget(player);
        endFilm(player);
    }

    /** @param other whom this player no longer sees */
    public void lostSight(ServerPlayer player, ServerPlayer other) { overheads.lostSight(player, other.getUUID()); }

    public void left(ServerPlayer player) {
        editors.forget(player.getUUID());
        rolls.forget(player);
        fades.forget(player);
        films.remove(player.getUUID());
        AuctionHouse.forget(player);
    }

    public boolean toggleTracker(ServerPlayer player) { return tracker.toggle(player); }

    public void show(ServerPlayer player, CustomPacketPayload payload) {
        try {
            open(player, payload);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "The window " + payload.type().id() + " cannot be shown", e);
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "gui.storynpcs.story_npcs_client.panel_data_could_not_be_read"), false);
        }
    }

    private void open(ServerPlayer player, CustomPacketPayload payload) {
        Film film = films.get(player.getUUID());
        switch (payload) {
            case ClientboundCutscenePayload scene -> film(player, scene);
            case ClientboundCutsceneLinePayload line -> {
                if (film != null) film.say(line);
            }
            case ClientboundFadePayload fade -> fade(player, fade);
            case ClientboundSiteLightPayload box -> SiteLights.ask(player, box);
            // What an NPC says now is not a window over the picture.
            case ClientboundDialogueOpenPayload talk when film != null -> film.keep(talk);
            case ClientboundDialogueClosePayload end when film != null -> film.keep(null);
            case ClientboundDialogueOpenPayload talk -> {
                if (!rolls.holdBack(player, talk)) say(player, talk, null);
            }
            case ClientboundCheckRollPayload check -> rolls.start(player, check.roll());
            case ClientboundDialogueClosePayload end -> {
                rolls.breakOff(player);
                Window.close(player);
            }
            case ClientboundTradeOpenPayload shop -> Shop.show(player, answers, shop);
            case ClientboundBankOpenPayload bank -> Bank.show(player, answers, bank);
            case ClientboundPlayerPanelPayload panel -> Panels.show(player, answers, panel);
            case ClientboundCustomGuiOpenPayload gui -> OwnGui.show(player, answers, gui);
            case ClientboundQuestToastPayload news -> announce(player, news);
            case ClientboundQuestTrackerPayload quests -> {
                tracker.quests(player, quests.entries());
                overheads.marks(player, quests.marks());
            }
            case ClientboundQuestGuidePayload way -> tracker.guide(player, way.guide());
            case ClientboundPartyPayload party -> tracker.party(player, party.members());
            case ClientboundBossWarningPayload attack -> surroundings.warn(player, attack);
            case ClientboundRegionShapesPayload regions -> surroundings.outline(player, regions.shapes());
            case ClientboundRegionNamePayload region -> Surroundings.enter(player, region);
            case ClientboundRegionMusicPayload music -> surroundings.music(player, NpcMusic.Slot.REGION, music.sound());
            case ClientboundFightMusicPayload music -> surroundings.music(player,
                    music.event() ? NpcMusic.Slot.EVENT : NpcMusic.Slot.FIGHT, music.sound());
            case ClientboundNpcSpeechPayload line -> overheads.say(player, line);
            case ClientboundTitlePayload title -> overheads.title(player, title.player(), title.text(), title.color());
            case ClientboundBoardPayload board -> TaskBoard.show(player, answers, board);
            case ClientboundAuctionPayload auction -> AuctionHouse.show(player, answers, auction);
            case ClientboundDungeonPayload dungeon -> DungeonDoor.show(player, answers, dungeon);
            case ClientboundRankingPayload ranking -> RankingList.show(player, ranking);
            case ClientboundRewardChoicePayload choice -> RewardChoice.show(player, answers, choice);
            default -> {
                if (!editors.show(player, payload)) plugin.getLogger().fine("Not shown: " + payload.type().id());
            }
        }
    }

    private static void announce(ServerPlayer player, ClientboundQuestToastPayload news) {
        Component head = Texts.render(player, net.minecraft.network.chat.Component.translatable(
                "quest.storynpcs.toast." + news.kind().name().toLowerCase(Locale.ROOT)));
        var bukkit = player.getBukkitEntity();
        bukkit.showTitle(Title.title(head, Texts.render(player, news.title())));
        bukkit.playSound(bukkit, news.kind() == ClientboundQuestToastPayload.Kind.COMPLETED
                ? "minecraft:ui.toast.challenge_complete" : "minecraft:ui.toast.in", 1, 1);
    }
}

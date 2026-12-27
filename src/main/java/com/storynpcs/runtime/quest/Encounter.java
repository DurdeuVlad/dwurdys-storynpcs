package com.storynpcs.runtime.quest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.runtime.PlayerSound;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** One step that is going on in the world, for all players who take part in it. */
abstract class Encounter {

    private static final String KEY = "quest.storynpcs.encounter.";

    protected final StoryNpcs mod;
    protected final Quest quest;
    protected final QuestObjective step;
    protected final Attackers attackers;
    /** Who takes part now: alive, near, and with the step still open. */
    protected List<ServerPlayer> company = List.of();
    /** Whoever has been part of the company, also when they are dead or on their way back now. */
    protected final Set<UUID> helpers = new HashSet<>();
    private final List<ServerBossEvent> bars = new ArrayList<>();
    private boolean over;

    protected Encounter(StoryNpcs mod, Quest quest, QuestObjective step) {
        this.mod = mod;
        this.quest = quest;
        this.step = step;
        this.attackers = new Attackers(quest.getId() + "/" + step.getId(), step.getEnemies());
    }

    /** Twice a second. */
    abstract void tick(MinecraftServer server, int now);

    boolean isStep(Quest quest, QuestObjective step) {
        return this.quest.getId().equals(quest.getId()) && this.step.getId().equals(step.getId());
    }

    boolean isOver() { return over; }

    /** Whatever came for it leaves; what was won so far stays. */
    void end() {
        over = true;
        attackers.sendAway();
        bars.forEach(ServerBossEvent::removeAllPlayers);
    }

    protected boolean canTakePart(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && isOpenFor(player);
    }

    protected boolean isOpenFor(ServerPlayer player) {
        return mod.getQuestWorldTracker().isOpen(player, quest.getId(), step.getId());
    }

    /** Those who are still in the game and need this step. */
    protected List<ServerPlayer> allWhoHelped(MinecraftServer server) {
        return helpers.stream().map(server.getPlayerList()::getPlayer).filter(Objects::nonNull)
                .filter(this::isOpenFor).toList();
    }

    protected ServerBossEvent bar(net.minecraft.world.BossEvent.BossBarColor color,
                                  net.minecraft.world.BossEvent.BossBarOverlay overlay) {
        var bar = new ServerBossEvent(UUID.randomUUID(), Component.empty(), color, overlay);
        bar.setVisible(false);
        bars.add(bar);
        return bar;
    }

    protected void show(ServerBossEvent bar, Component name, float progress) {
        bar.setName(name);
        bar.setProgress(Math.clamp(progress, 0.0F, 1.0F));
        bar.setVisible(true);
    }

    protected void setCompany(List<ServerPlayer> now) {
        company = List.copyOf(now);
        company.forEach(player -> helpers.add(player.getUUID()));
        for (ServerBossEvent bar : bars) {
            for (ServerPlayer player : List.copyOf(bar.getPlayers())) {
                if (!company.contains(player)) bar.removePlayer(player);
            }
            company.forEach(bar::addPlayer);
        }
    }

    protected static Component text(String key, Object... args) { return PlayerText.of(KEY + key, args); }

    /** A line in the chat that stays to be read. */
    protected void tell(ChatFormatting color, String key, Object... args) {
        for (ServerPlayer player : company) player.sendSystemMessage(text(key, args).copy().withStyle(color));
    }

    /** A line above the hotbar that is gone soon. */
    protected void hint(String key, Object... args) {
        for (ServerPlayer player : company) {
            player.sendSystemMessage(text(key, args).copy().withStyle(ChatFormatting.YELLOW), true);
        }
    }

    protected void warn() {
        for (ServerPlayer player : company) {
            PlayerSound.play(player, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 32.0F, 1.0F);
        }
    }
}

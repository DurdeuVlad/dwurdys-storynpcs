package com.storynpcs.runtime.level;

import com.storynpcs.runtime.PlayerSound;
import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.level.PartyLevel;
import com.storynpcs.domain.level.PlayerLevelCurve;
import com.storynpcs.domain.level.PlayerLevelSource;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.network.ClientboundPlayerLevelPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.scores.ScoreHolder;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What level a player has. StoryNPCs has no classes and skills of its own: it reads the level from
 * where the owner of the server says, see {@link PlayerLevelSource}. Server thread only.
 */
public final class PlayerLevels {

    private static final int PERIOD_TICKS = 20;

    private final StoryNpcs mod;
    /** The level that each player online was told last; 0 while the world has no levels. */
    private final Map<UUID, Integer> shown = new HashMap<>();

    public PlayerLevels(StoryNpcs mod) {
        this.mod = mod;
    }

    // ---- questions ----

    /** The level of a player, at least 1. */
    public int of(ServerPlayer player) {
        int level = switch (source()) {
            case EARNED_XP -> earnedLevel(player);
            case XP_LEVEL -> player.experienceLevel;
            case LIFEPATH -> mod.getIntegrations().highestSkill(player, PlayerLevels::counts);
            case SCOREBOARD -> score(player);
        };
        return Mth.clamp(level, 1, highest());
    }

    /** Where levels come from now: Lifepath cannot be asked while it is missing. */
    public PlayerLevelSource source() {
        PlayerLevelSource wanted = ServerSettings.LEVELS_PLAYER_LEVEL_FROM.get();
        return wanted == PlayerLevelSource.LIFEPATH && !mod.getIntegrations().hasSkills()
                ? PlayerLevelSource.EARNED_XP : wanted;
    }

    /** The level of a player and the members of their party who are near them. */
    public int together(ServerPlayer player) {
        List<Integer> levels = new ArrayList<>();
        levels.add(of(player));
        for (ServerPlayer member : mod.getParties().near(player, player.level(), player.position())) {
            levels.add(of(member));
        }
        return together(levels, ServerSettings.LEVELS_PARTY_LEVEL.get());
    }

    static int together(List<Integer> levels, PartyLevel rule) {
        var all = levels.stream().mapToInt(Integer::intValue);
        return rule == PartyLevel.HIGHEST ? all.max().orElse(1) : (int) Math.round(all.average().orElse(1));
    }

    private static boolean counts(String skill) {
        return ServerSettings.LEVELS_LIFEPATH_SKILLS.get().isEmpty()
                || ServerSettings.LEVELS_LIFEPATH_SKILLS.covers(skill);
    }

    private static int score(ServerPlayer player) {
        var board = player.level().getScoreboard();
        var objective = board.getObjective(ServerSettings.LEVELS_SCOREBOARD_OBJECTIVE.get());
        var score = objective == null ? null
                : board.getPlayerScoreInfo(ScoreHolder.forNameOnly(player.getScoreboardName()), objective);
        return score == null ? 0 : score.value();
    }

    private static int highest() {
        return ServerSettings.LEVELS_MAX_LEVEL.get().intValue();
    }

    /** The level of somebody who may be away: what they earned, or else what they had when they were last here. */
    public int stored(PlayerProgression progress) {
        if (source() == PlayerLevelSource.EARNED_XP && progress.getEarnedExperience() != PlayerProgression.EARNED_UNKNOWN) {
            return PlayerLevelCurve.levelAt(progress.getEarnedExperience(),
                    ServerSettings.LEVELS_XP_NEEDED_PERCENT.get().intValue(), highest());
        }
        return Math.min(progress.getLastLevel(), highest());
    }

    // ---- experience ever earned ----

    private int earnedLevel(ServerPlayer player) {
        PlayerProgression progress = progress(player).orElse(null);
        if (progress == null) return player.experienceLevel;
        return PlayerLevelCurve.levelAt(progress.getEarnedExperience(),
                ServerSettings.LEVELS_XP_NEEDED_PERCENT.get().intValue(), highest());
    }

    /** Knows from the first moment what the player already had when the mod came to this world. */
    private Optional<PlayerProgression> progress(ServerPlayer player) {
        var progressions = mod.getProgressionRepository();
        if (progressions == null || player instanceof FakePlayer
                || progressions.isUnavailable(player.getUUID())) return Optional.empty();
        PlayerProgression progress = progressions.getOrCreate(player.getUUID());
        if (progress.getEarnedExperience() == PlayerProgression.EARNED_UNKNOWN) {
            progress.setEarnedExperience(PlayerLevelCurve.experienceAt(player.experienceLevel)
                    + Math.round(player.experienceProgress * (double) player.getXpNeededForNextLevel()));
        }
        return Optional.of(progress);
    }

    /** Runs last, when no other mod changes the amount any more, and before the player gets it. */
    public void onExperience(PlayerXpEvent.XpChange event) {
        if (event.getAmount() <= 0 || !(event.getEntity() instanceof ServerPlayer player)) return;
        progress(player).ifPresent(progress ->
                progress.setEarnedExperience(progress.getEarnedExperience() + event.getAmount()));
    }

    /** Gives a player a level; false when it comes from somewhere that StoryNPCs cannot change. */
    public boolean set(ServerPlayer player, int level) {
        int wanted = Mth.clamp(level, 1, highest());
        switch (source()) {
            case EARNED_XP -> {
                var progress = progress(player).orElse(null);
                if (progress == null) return false;
                progress.setEarnedExperience(PlayerLevelCurve.needed(wanted,
                        ServerSettings.LEVELS_XP_NEEDED_PERCENT.get().intValue()));
            }
            case XP_LEVEL -> player.setExperienceLevels(wanted);
            case SCOREBOARD -> {
                var objective = player.level().getScoreboard()
                        .getObjective(ServerSettings.LEVELS_SCOREBOARD_OBJECTIVE.get());
                if (objective == null || objective.getCriteria().isReadOnly()) return false;
                player.level().getScoreboard().getOrCreatePlayerScore(player, objective).set(wanted);
            }
            case LIFEPATH -> {
                return false;
            }
        }
        return true;
    }

    /** What is still missing until the next level, when that is experience. */
    public Optional<Long> missing(ServerPlayer player) {
        int level = of(player);
        if (source() != PlayerLevelSource.EARNED_XP || level >= highest()) return Optional.empty();
        int percent = ServerSettings.LEVELS_XP_NEEDED_PERCENT.get().intValue();
        return progress(player).map(progress ->
                Math.max(0, PlayerLevelCurve.needed(level + 1, percent) - progress.getEarnedExperience()));
    }

    // ---- what players see ----

    /** Whether levels mean anything in this world; without that nobody hears of them. */
    public boolean inUse() {
        return ServerSettings.LEVELS_ENABLED.get()
                && (mod.getRegistry().getAllNpcs().stream().anyMatch(npc -> npc.getLevel() != null)
                || ServerSettings.REGIONS_ENABLED.get() && mod.getRegistry().getAllRegions().stream()
                        .anyMatch(region -> region.getEnterLevel() > 0 || region.getLevels().isPresent()));
    }

    public void onServerTick(MinecraftServer server) {
        if (server.getTickCount() % PERIOD_TICKS != 0) return;
        boolean inUse = inUse();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.connection == null || player instanceof FakePlayer) continue;
            int now = inUse ? of(player) : 0;
            Integer before = shown.put(player.getUUID(), now);
            if (before != null && before == now) continue;
            var payload = new ClientboundPlayerLevelPayload(now);
            if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
            if (before != null && before > 0 && now > before && ServerSettings.LEVELS_ANNOUNCE.get()) {
                player.sendSystemMessage(Component.translatable("message.storynpcs.level.reached", now)
                        .withStyle(ChatFormatting.GOLD));
                PlayerSound.play(player, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7F, 1.0F);
            }
        }
    }

    /** The level that a player was told; 0 when the world has none. */
    public int shownTo(ServerPlayer player) {
        return shown.getOrDefault(player.getUUID(), 0);
    }

    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        shown.remove(event.getEntity().getUUID());
    }

    public void clear() {
        shown.clear();
    }
}

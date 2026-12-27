package com.storynpcs.runtime.worldevent;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.worldevent.EventMoment;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.runtime.PlayerSound;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.quest.QuestText;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What players see of an event: the bar with the goal, titles, and lines in the chat. */
final class EventScreen {

    private static final String KEY = "message.storynpcs.event.";
    private static final int SECOND = 20;
    /** The time that is left for the whole event shows only near its end. */
    private static final int HURRY_SECONDS = 120;

    private final StoryNpcs mod;
    private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), Component.empty(),
            BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);

    EventScreen(StoryNpcs mod) {
        this.mod = mod;
    }

    // ---- the bar ----

    void show(WorldEvent event, EventRun run, @Nullable EventStage stage, int goal) {
        if (!ServerSettings.EVENTS_SHOW_BAR.get()) {
            hide();
            return;
        }
        bar.setName(Component.literal(event.getName()).withStyle(ChatFormatting.BOLD)
                .append(Component.literal("  ").append(task(event, run.state, stage, goal))
                        .withStyle(style -> style.withBold(false))));
        bar.setColor(BossEvent.BossBarColor.valueOf(event.getColor().name()));
        bar.setProgress(Mth.clamp(progress(run.state, stage, goal), 0, 1));
        Set<ServerPlayer> now = new HashSet<>(run.present());
        for (ServerPlayer player : List.copyOf(bar.getPlayers())) if (!now.contains(player)) bar.removePlayer(player);
        now.forEach(bar::addPlayer);
    }

    void hide() { bar.removeAllPlayers(); }

    private static float progress(EventState state, @Nullable EventStage stage, int goal) {
        if (stage == null || stage.getGoal() == EventStage.Goal.DEFEAT && state.phase == EventState.Phase.STAGE) {
            return state.total() == 0 ? 1 : (float) state.left() / state.total();
        }
        if (state.phase == EventState.Phase.PAUSE) return 1;
        if (stage.getGoal() == EventStage.Goal.SURVIVE) {
            return 1 - (float) state.phaseTicks / Math.max(1, stage.getSeconds() * SECOND);
        }
        return (float) state.progress / Math.max(1, goal);
    }

    /** What there is to do, and how far it is done. */
    static Component task(WorldEvent event, EventState state, @Nullable EventStage stage, int goal) {
        if (stage == null) {
            String own = event.getOccupation() == null ? "" : event.getOccupation().getText();
            return own.isBlank() ? PlayerText.of(KEY + "task.occupied", state.left())
                    : counted(Component.literal(own), state.left());
        }
        if (state.phase == EventState.Phase.PAUSE) {
            int seconds = Math.max(0, stage.getPauseSeconds() - state.phaseTicks / SECOND);
            return stage.getName().isBlank() ? PlayerText.of(KEY + "task.pause", seconds)
                    : PlayerText.of(KEY + "task.pause_named", stage.getName(), seconds);
        }
        boolean own = !stage.getText().isBlank();
        Component words = Component.literal(stage.getText());
        MutableComponent task = switch (stage.getGoal()) {
            case DEFEAT -> own ? counted(words, state.left()) : PlayerText.of(KEY + "task.defeat", state.left());
            case SURVIVE -> own ? words.copy() : PlayerText.of(KEY + "task.survive");
            case HOLD -> own ? counted(words, state.progress, goal) : PlayerText.of(KEY + "task.hold", state.progress, goal);
            case GATHER -> own ? counted(words, state.progress, goal) : PlayerText.of(KEY + "task.gather",
                    QuestText.item(stage.getItem().itemId().toString()), state.progress, goal);
            case ESCORT -> own ? words.copy() : PlayerText.of(KEY + "task.escort");
        };
        int stageLeft = stage.getSeconds() == 0 ? Integer.MAX_VALUE : stage.getSeconds() - state.phaseTicks / SECOND;
        int allLeft = event.getMinutes() * 60 - state.totalTicks / SECOND;
        if (stageLeft == Integer.MAX_VALUE && allLeft > HURRY_SECONDS) return task;
        int left = Math.max(0, Math.min(stageLeft, allLeft));
        return task.append(Component.literal("  " + left / 60 + ":" + (left % 60 < 10 ? "0" : "") + left % 60)
                .withStyle(left <= 30 ? ChatFormatting.RED : ChatFormatting.YELLOW));
    }

    private static MutableComponent counted(Component words, int left) {
        return Component.empty().append(words).append(" (" + left + ")");
    }

    private static MutableComponent counted(Component words, int done, int of) {
        return Component.empty().append(words).append(" (" + done + "/" + of + ")");
    }

    // ---- moments ----

    void begins(WorldEvent event, EventRun run, MinecraftServer server) {
        EventPoint at = run.state.middle;
        String region = event.getPlace().getRegion() == null || event.getPlace().isNearPlayer() ? nameAt(run, server, at)
                : mod.getRegistry().getRegion(event.getPlace().getRegion()).map(Region::getName).orElse("");
        Component line = !region.isBlank() ? PlayerText.of(KEY + "begins_in", event.getName(), region)
                : PlayerText.of(KEY + "begins_at", event.getName(), (int) Math.floor(at.x()), (int) Math.floor(at.z()));
        announce(event, run, server, event.getStarted(), line, ChatFormatting.GOLD);
    }

    /** A spot in a town that has a name is easier to find by it than by numbers. */
    private String nameAt(EventRun run, MinecraftServer server, EventPoint at) {
        ServerLevel level = run.level(server);
        return level == null ? "" : mod.getRegions().at(level, BlockPos.containing(at.x(), at.y(), at.z())).stream()
                .map(Region::getName).filter(name -> !name.isBlank()).findFirst().orElse("");
    }

    void stageBegins(WorldEvent event, EventRun run, EventStage stage) {
        int stages = event.getStages().size();
        if (stages == 1 && stage.getName().isBlank()) {
            if (run.state.stage == 0) title(run.present(), Component.literal(event.getName()), taskOnly(event, run, stage));
            return;
        }
        title(run.present(), stage.getName().isBlank() ? PlayerText.of(KEY + "stage", run.state.stage + 1, stages)
                : Component.literal(stage.getName()), taskOnly(event, run, stage));
    }

    private static Component taskOnly(WorldEvent event, EventRun run, EventStage stage) {
        return task(event, run.state, stage, run.goalAmount(event));
    }

    void ends(WorldEvent event, EventRun run, boolean won, MinecraftServer server, List<UUID> helpers) {
        announce(event, run, server, won ? event.getWon() : event.getLost(),
                PlayerText.of(KEY + (won ? "won" : "lost"), event.getName()), won ? ChatFormatting.GREEN : ChatFormatting.RED);
        title(run.present(), Component.literal(event.getName()),
                PlayerText.of(KEY + (won ? "title.won" : "title.lost"))
                        .withStyle(won ? ChatFormatting.GREEN : ChatFormatting.RED));
        for (int i = 0; i < helpers.size(); i++) {
            ServerPlayer helper = server.getPlayerList().getPlayer(helpers.get(i));
            if (helper != null && helpers.size() > 1) {
                helper.sendSystemMessage(PlayerText.of(KEY + "place", i + 1, helpers.size()).withStyle(ChatFormatting.GRAY));
            }
        }
    }

    void freed(WorldEvent event, EventRun run, MinecraftServer server) {
        EventMoment moment = event.getOccupation() == null ? new EventMoment() : event.getOccupation().getFreed();
        announce(event, run, server, moment, PlayerText.of(KEY + "freed", event.getName()), ChatFormatting.GREEN);
    }

    private void announce(WorldEvent event, EventRun run, MinecraftServer server, EventMoment moment, Component usual,
                          ChatFormatting color) {
        Component line = moment.getText().isBlank() ? usual.copy().withStyle(color)
                : Component.literal(WorldEvents.atPlace(moment.getText(), run.state.middle));
        Identifier sound = moment.getSound().isBlank() ? null : Identifier.tryParse(moment.getSound());
        for (ServerPlayer player : audience(event, run, server)) {
            player.sendSystemMessage(line);
            if (sound != null) {
                BuiltInRegistries.SOUND_EVENT.getOptional(sound)
                        .ifPresent(known -> PlayerSound.play(player, known, SoundSource.AMBIENT, 1, 1));
            }
        }
    }

    /** Whoever takes part or helped always hears of it. */
    private static Set<ServerPlayer> audience(WorldEvent event, EventRun run, MinecraftServer server) {
        Set<ServerPlayer> audience = new LinkedHashSet<>(run.present());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player instanceof FakePlayer) continue;
            boolean elsewhere = ServerSettings.EVENTS_ANNOUNCE.get() && switch (event.getAnnounceTo()) {
                case EVERYONE -> true;
                case DIMENSION -> player.level().dimension().identifier().toString().equals(run.state.dimension);
                case NEARBY -> false;
            };
            if (elsewhere || run.state.helped.containsKey(player.getUUID()) || run.isInside(event, player)) audience.add(player);
        }
        return audience;
    }

    private static void title(List<ServerPlayer> players, Component title, Component below) {
        if (!ServerSettings.EVENTS_SHOW_TITLES.get()) return;
        for (ServerPlayer player : players) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(8, 50, 12));
            player.connection.send(new ClientboundSetSubtitleTextPacket(below));
            player.connection.send(new ClientboundSetTitleTextPacket(title));
        }
    }
}

package com.storynpcs.dungeon;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.item.Payment;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** What the players in a dungeon see of it: the bar with the goal, the time and the lives, and titles. */
final class RunScreen {

    static final String KEY = "message.storynpcs.dungeon.";
    /** Below this many seconds the time is red. */
    private static final int HURRY_SECONDS = 60;

    private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.PURPLE,
            BossEvent.BossBarOverlay.PROGRESS);

    void show(DungeonRun run) {
        if (!ServerSettings.DUNGEONS_SHOW_BAR.get()) {
            hide();
            return;
        }
        MutableComponent name = Component.literal(run.file.getName()).withStyle(ChatFormatting.BOLD)
                .append(plain("  ")).append(plain("").append(task(run)));
        if (run.isGoing()) {
            int left = run.secondsLeft();
            if (left >= 0) {
                name.append(plain("  " + clock(left)).withStyle(left <= HURRY_SECONDS ? ChatFormatting.RED : ChatFormatting.YELLOW));
            }
            if (run.livesLeft() >= 0) name.append(plain("  \u2764 " + run.livesLeft()).withStyle(ChatFormatting.RED));
        }
        bar.setName(name);
        bar.setColor(BossEvent.BossBarColor.valueOf(run.file.getColor().name()));
        bar.setProgress(Mth.clamp(run.progress(), 0, 1));
        var now = new HashSet<>(run.inside());
        for (ServerPlayer player : List.copyOf(bar.getPlayers())) if (!now.contains(player)) bar.removePlayer(player);
        now.forEach(bar::addPlayer);
    }

    private static MutableComponent plain(String text) {
        return Component.literal(text).withStyle(style -> style.withBold(false));
    }

    static String clock(int seconds) {
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    /** What there is to do now. */
    static Component task(DungeonRun run) {
        if (run.phase() == DungeonRun.Phase.WON) {
            return PlayerText.of(KEY + (run.hasChest() ? "task.won_chest" : "task.won"), run.secondsToLeave());
        }
        if (run.phase() == DungeonRun.Phase.LOST) return PlayerText.of(KEY + "task.lost", run.secondsToLeave());
        DungeonRoom room = run.room();
        if (!run.isRoomOn()) {
            return room.getName().isBlank() ? PlayerText.of(KEY + "task.go_on")
                    : PlayerText.of(KEY + "task.go_to", room.getName());
        }
        boolean own = !room.getText().isBlank();
        Component words = Component.literal(room.getText());
        return switch (room.getGoal()) {
            case DEFEAT -> own ? counted(words, "" + run.enemiesLeft()) : PlayerText.of(KEY + "task.defeat", run.enemiesLeft());
            case REACH -> own ? words : PlayerText.of(KEY + "task.go_on");
            case USE -> own ? words : room.getItem() == null ? PlayerText.of(KEY + "task.use")
                    : PlayerText.of(KEY + "task.use_item", Payment.amount(run.level.registryAccess(), room.getItem(), room.getItemCount()));
            case SURVIVE -> counted(own ? words : PlayerText.of(KEY + "task.survive"), clock(run.roomSecondsLeft()));
            case HOLD -> counted(own ? words : PlayerText.of(KEY + "task.hold"), clock(run.roomSecondsLeft()));
        };
    }

    private static MutableComponent counted(Component words, String count) {
        return Component.empty().append(words).append(" (" + count + ")");
    }

    void hide() { bar.removeAllPlayers(); }

    // ---- moments ----

    void begins(DungeonRun run) {
        Dungeon file = run.file;
        title(run.inside(), Component.literal(file.getName()), file.getDifficulties().size() > 1
                ? Component.literal(run.difficulty.shownName()) : Component.literal(""));
    }

    void roomBegins(DungeonRun run) {
        DungeonRoom room = run.room();
        if (room.getName().isBlank() || run.roomNumber() == 0) return;
        title(run.inside(), Component.literal(room.getName()), task(run));
    }

    void ends(DungeonRun run) {
        boolean won = run.phase() == DungeonRun.Phase.WON;
        title(run.inside(), PlayerText.of(KEY + (won ? "title.won" : "title.lost"))
                        .withStyle(won ? ChatFormatting.GREEN : ChatFormatting.RED),
                PlayerText.of(KEY + "title.time", clock(run.seconds())));
    }

    private static void title(Collection<ServerPlayer> players, Component title, Component below) {
        if (!ServerSettings.DUNGEONS_SHOW_TITLES.get()) return;
        for (ServerPlayer player : players) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(8, 50, 12));
            player.connection.send(new ClientboundSetSubtitleTextPacket(below));
            player.connection.send(new ClientboundSetTitleTextPacket(title));
        }
    }
}

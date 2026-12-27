package com.storynpcs.dungeon;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.runtime.PlayerSound;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Parties on their way into a dungeon: first everybody says whether they come along, then the party
 * waits until a copy is free, and says so once more when that took a while.
 */
final class Lineup {

    private static final int SECOND = 20;
    /** Whoever has waited longer than this may be doing something else by now. */
    private static final int STILL_THERE_TICKS = 20 * SECOND;

    enum Step {
        /** Who comes along? */
        ASKING,
        WAITING,
        /** A copy is kept for them. Are they still there? */
        CALLED
    }

    static final class Group {
        final Dungeon dungeon;
        final String difficulty;
        final boolean random;
        final UUID starter;
        final Set<UUID> people;
        final Set<UUID> ready = new LinkedHashSet<>();
        Step step = Step.ASKING;
        int until;
        int waitingSince;

        private Group(Dungeon dungeon, String difficulty, boolean random, UUID starter, Collection<UUID> people) {
            this.dungeon = dungeon;
            this.difficulty = difficulty;
            this.random = random;
            this.starter = starter;
            this.people = new LinkedHashSet<>(people);
        }

        NamespacedId id() { return dungeon.getId(); }
    }

    private final StoryNpcs mod;
    private final Dungeons dungeons;
    /** In the order in which they came. */
    private final List<Group> groups = new ArrayList<>();

    Lineup(StoryNpcs mod, Dungeons dungeons) {
        this.mod = mod;
        this.dungeons = dungeons;
    }

    void clear() { groups.clear(); }

    Optional<Group> of(UUID player) { return groups.stream().filter(group -> group.people.contains(player)).findFirst(); }

    List<Group> all() { return List.copyOf(groups); }

    /** Copies that are kept for parties who were called. */
    int called(@Nullable NamespacedId dungeon) {
        return (int) groups.stream().filter(group -> group.step == Step.CALLED
                && (dungeon == null || group.id().equals(dungeon))).count();
    }

    /** Counted from 1 among those who wait; 0 when the party does not wait. */
    int placeOf(Group group) {
        int place = 0;
        for (Group one : groups) {
            if (one.step == Step.WAITING) place++;
            if (one == group) return one.step == Step.WAITING ? place : 0;
        }
        return 0;
    }

    // ---- who comes along ----

    /** @param others members of the party who could come along */
    void ask(ServerPlayer starter, Dungeon dungeon, String difficulty, boolean random, List<ServerPlayer> others) {
        List<UUID> people = new ArrayList<>(List.of(starter.getUUID()));
        others.forEach(one -> people.add(one.getUUID()));
        Group group = new Group(dungeon, difficulty, random, starter.getUUID(), people);
        group.ready.add(starter.getUUID());
        groups.add(group);
        if (others.isEmpty()) {
            settle(starter.level().getServer(), group);
            return;
        }
        group.until = starter.level().getServer().getTickCount() + readyTicks();
        for (ServerPlayer one : others) {
            invite(one, PlayerText.of(RunScreen.KEY + "come_along", starter.getDisplayName(), shown(group)));
        }
        starter.sendSystemMessage(PlayerText.of(RunScreen.KEY + "asked", others.size()).withStyle(ChatFormatting.GRAY));
    }

    private static int readyTicks() { return ServerSettings.DUNGEONS_READY_SECONDS.get().intValue() * SECOND; }

    static String shown(Group group) {
        return group.dungeon.getName() + (group.dungeon.getDifficulties().size() < 2 ? ""
                : " (" + group.dungeon.difficulty(group.difficulty).map(one -> one.shownName()).orElse(group.difficulty) + ")");
    }

    private static void invite(ServerPlayer player, MutableComponent text) {
        player.sendSystemMessage(text.withStyle(ChatFormatting.GOLD).append(" ")
                .append(button("yes", "/storynpcs dungeon come", ChatFormatting.GREEN)).append(" ")
                .append(button("no", "/storynpcs dungeon stay", ChatFormatting.RED)));
        PlayerSound.play(player, SoundEvents.NOTE_BLOCK_CHIME.value(), player.getSoundSource(), 1, 1.4F);
    }

    private static Component button(String key, String command, ChatFormatting color) {
        return Component.literal("[").append(PlayerText.of(RunScreen.KEY + key)).append("]").withStyle(style -> style.withColor(color)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(command))));
    }

    /** @return false when nobody asked */
    boolean answer(ServerPlayer player, boolean comes) {
        Group group = of(player.getUUID()).orElse(null);
        if (group == null) return false;
        if (!comes) {
            leave(player.level().getServer(), group, player.getUUID());
            tell(player.level().getServer(), group, PlayerText.of(RunScreen.KEY + "stays", player.getDisplayName()));
            player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "you_stay", shown(group)).withStyle(ChatFormatting.GRAY));
        } else if (group.step != Step.WAITING && group.ready.add(player.getUUID())) {
            tell(player.level().getServer(), group, PlayerText.of(RunScreen.KEY + "comes", player.getDisplayName()));
        }
        check(player.level().getServer(), group);
        return true;
    }

    private void leave(MinecraftServer server, Group group, UUID player) {
        group.people.remove(player);
        group.ready.remove(player);
        // Who began it is no longer interested; before the others have said yes there is nothing left of it.
        if (group.step == Step.ASKING && player.equals(group.starter)) {
            groups.remove(group);
            tell(server, group, PlayerText.of(RunScreen.KEY + "called_off", shown(group)));
        }
    }

    /** Whether everybody has said something. */
    private void check(MinecraftServer server, Group group) {
        if (!groups.contains(group)) return;
        if (group.people.isEmpty()) groups.remove(group);
        else if (group.step != Step.WAITING && (group.ready.size() >= group.people.size()
                || group.ready.size() >= group.dungeon.getMaxPlayers())) settle(server, group);
    }

    /** With those who said yes. */
    private void settle(MinecraftServer server, Group group) {
        for (UUID silent : List.copyOf(group.people)) {
            if (group.ready.contains(silent)) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(silent);
            if (player != null) say(player, PlayerText.of(RunScreen.KEY + "without_you", shown(group)));
        }
        group.people.retainAll(group.ready);
        if (group.people.size() < group.dungeon.getMinPlayers()) {
            groups.remove(group);
            tell(server, group, PlayerText.of(RunScreen.KEY + "too_few", shown(group), group.dungeon.getMinPlayers()));
            return;
        }
        if (group.step == Step.CALLED) {
            groups.remove(group);
            begin(server, group);
            return;
        }
        if (isTurnOf(group)) {
            groups.remove(group);
            begin(server, group);
            return;
        }
        group.step = Step.WAITING;
        group.waitingSince = server.getTickCount();
        tell(server, group, PlayerText.of(RunScreen.KEY + "in_line", shown(group), placeOf(group)));
    }

    /** Whether there is room, and nobody who came earlier waits for the same. */
    private boolean isTurnOf(Group group) {
        if (!dungeons.hasRoomFor(group.dungeon)) return false;
        for (Group one : groups) {
            if (one == group) return true;
            if (one.step == Step.WAITING && dungeons.hasRoomFor(one.dungeon)) return false;
        }
        return true;
    }

    private void begin(MinecraftServer server, Group group) {
        List<UUID> people = new ArrayList<>();
        for (UUID one : group.people) {
            ServerPlayer player = server.getPlayerList().getPlayer(one);
            if (player == null) continue;
            var problem = dungeons.entrance().problem(player, group.dungeon, group.dungeon.numberOf(group.difficulty), true);
            if (problem.isEmpty()) people.add(one);
            else say(player, problem.get());
        }
        if (people.size() < group.dungeon.getMinPlayers()) {
            tell(server, group, PlayerText.of(RunScreen.KEY + "too_few", shown(group), group.dungeon.getMinPlayers()));
            return;
        }
        tell(server, group, PlayerText.of(RunScreen.KEY + "building", shown(group)));
        dungeons.begin(server, group.dungeon, group.difficulty, people, group.random, true);
    }

    // ---- time goes on ----

    /** Once a second. */
    void tick(MinecraftServer server) {
        int now = server.getTickCount();
        for (Group group : List.copyOf(groups)) {
            if (!groups.contains(group)) continue;
            Set<UUID> gone = new HashSet<>(group.people);
            gone.removeIf(one -> server.getPlayerList().getPlayer(one) != null);
            gone.forEach(one -> leave(server, group, one));
            if (!gone.isEmpty()) check(server, group);
            if (!groups.contains(group)) continue;
            if (!dungeons.entrance().isOpen(group.dungeon)) {
                groups.remove(group);
                tell(server, group, PlayerText.of(RunScreen.KEY + "closed", group.dungeon.getName()));
            } else if (group.step != Step.WAITING) {
                if (now >= group.until) settle(server, group);
            } else if (isTurnOf(group)) {
                call(server, group, now);
            }
        }
    }

    private void call(MinecraftServer server, Group group, int now) {
        group.step = Step.CALLED;
        if (now - group.waitingSince < STILL_THERE_TICKS) {
            settle(server, group);
            return;
        }
        group.ready.clear();
        group.until = now + readyTicks();
        for (UUID one : group.people) {
            ServerPlayer player = server.getPlayerList().getPlayer(one);
            if (player != null) invite(player, PlayerText.of(RunScreen.KEY + "your_turn", shown(group)));
        }
    }

    // ---- words ----

    private static void say(ServerPlayer player, Component text) {
        player.sendSystemMessage(text.copy().withStyle(ChatFormatting.RED));
    }

    private static void tell(MinecraftServer server, Group group, MutableComponent text) {
        text.withStyle(ChatFormatting.YELLOW);
        for (UUID one : group.people) {
            ServerPlayer player = server.getPlayerList().getPlayer(one);
            if (player != null) player.sendSystemMessage(text);
        }
    }
}

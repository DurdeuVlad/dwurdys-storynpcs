package com.storynpcs.lite.window;

import com.storynpcs.client.check.CheckText;
import com.storynpcs.client.check.RollTimeline;
import com.storynpcs.network.ClientboundDialogueOpenPayload;
import com.storynpcs.service.CheckRoll;
import com.storynpcs.service.CheckTag;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.SoundCategory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The dice of a skill check. They roll in the window of the conversation, whose next line waits until everybody could
 * read how it went. That stays in the chat as well.
 */
final class Rolls {
    interface LineAfter {
        void show(ServerPlayer player, ClientboundDialogueOpenPayload line, CheckRoll roll);
    }

    private static final class Rolling {
        final CheckRoll roll;
        final RollTimeline time;
        /** The line that the roll decided on, or null while it has not come yet. */
        ClientboundDialogueOpenPayload next;
        int shownTurn = -1;
        boolean isTold;

        Rolling(CheckRoll roll) {
            this.roll = roll;
            this.time = new RollTimeline(roll, now(), !roll.faces().isEmpty());
        }
    }

    private final Map<UUID, Rolling> rolling = new HashMap<>();
    private final LineAfter lineAfter;

    Rolls(LineAfter lineAfter) { this.lineAfter = lineAfter; }

    private static long now() { return System.currentTimeMillis(); }

    void start(ServerPlayer player, CheckRoll roll) {
        finish(player);
        rolling.put(player.getUUID(), new Rolling(roll));
    }

    /** @return false if no dice decided on this line */
    boolean holdBack(ServerPlayer player, ClientboundDialogueOpenPayload line) {
        Rolling now = rolling.get(player.getUUID());
        if (now == null || now.next != null) return false;
        now.next = line;
        tick(player);
        return true;
    }

    void tick(ServerPlayer player) {
        Rolling now = rolling.get(player.getUUID());
        if (now == null) return;
        // The next line comes at once, if there is one. Without a window nobody waits for dice.
        if (now.next == null || !now.time.isCovering(now())) {
            finish(player);
            return;
        }
        boolean hasLanded = now.time.hasLanded(now());
        int turn = now.time.turn(now());
        if (turn == now.shownTurn && hasLanded == now.isTold) return;
        now.shownTurn = turn;
        if (hasLanded) tell(player, now);
        else sound(player, "minecraft:block.bamboo_wood_button.click_on", 0.4F, 1 + turn * 0.05F);
        draw(player, now, hasLanded);
    }

    /** Tells the result and shows what comes after it. */
    private void finish(ServerPlayer player) {
        Rolling now = rolling.remove(player.getUUID());
        if (now == null) return;
        tell(player, now);
        if (now.next != null) lineAfter.show(player, now.next, now.roll);
    }

    /** The conversation is over: only the result is still said. */
    void breakOff(ServerPlayer player) {
        Rolling now = rolling.remove(player.getUUID());
        if (now != null) tell(player, now);
    }

    void forget(ServerPlayer player) { rolling.remove(player.getUUID()); }

    private static void tell(ServerPlayer player, Rolling now) {
        if (now.isTold) return;
        now.isTold = true;
        player.displayClientMessage(CheckText.result(now.roll), false);
        if (now.roll.passed()) sound(player, "minecraft:entity.player.levelup", 0.5F, 1.4F);
        else sound(player, "minecraft:block.note_block.bass", 0.5F, 0.6F);
    }

    private static void sound(ServerPlayer player, String sound, float volume, float pitch) {
        player.getBukkitEntity().playSound(player.getBukkitEntity(), sound, SoundCategory.PLAYERS, volume, pitch);
    }

    private void draw(ServerPlayer player, Rolling now, boolean hasLanded) {
        CheckRoll roll = now.roll;
        String name = now.next.npcName();
        new Window(player, name.isBlank() ? Component.translatable("gui.storynpcs.dialogue.dialogue") : Component.literal(name))
                .say(roll.name().copy().withColor(roll.color()))
                .say(dice(now.time.faces(now())))
                // As many lines as before, so that nothing jumps when they land.
                .say(hasLanded ? CheckText.sum(roll) : needed(roll))
                .say(hasLanded ? CheckText.verdict(roll) : Component.literal(" "))
                .exit(Component.translatable("gui.storynpcs.lite.dice." + (hasLanded ? "go_on" : "land")), () -> {
                    if (rolling.get(player.getUUID()) != now) return;
                    now.time.skip(now());
                    tick(player);
                }).open();
    }

    /** Such as "[ 14 ]", or two of them for two dice. */
    private static Component dice(List<Integer> faces) {
        return Component.literal(faces.stream().map(face -> "[ " + face + " ]").collect(Collectors.joining("  ")))
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
    }

    /** What is added, and what it has to be at least. */
    private static Component needed(CheckRoll roll) {
        MutableComponent bonus = Component.literal((roll.bonus() < 0 ? "- " : "+ ") + Math.abs(roll.bonus()));
        return (roll.difficulty() == CheckTag.HIDDEN ? bonus : Component.translatable("gui.storynpcs.check.of", bonus, roll.difficulty()))
                .withStyle(ChatFormatting.GRAY);
    }
}

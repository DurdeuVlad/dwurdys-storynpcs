package com.storynpcs.client.check;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.domain.check.Dice;
import com.storynpcs.service.CheckRoll;
import com.storynpcs.service.CheckTag;
import com.storynpcs.service.CheckTag.State;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** What players read about skill checks. */
public final class CheckText {

    private static final String KEY = "gui.storynpcs.check.";

    private CheckText() {}

    /** In front of an answer, such as "[Persuasion 65%]". */
    public static MutableComponent tag(CheckTag check, int waitSeconds) {
        MutableComponent inside = switch (check.state()) {
            case OPEN -> open(check);
            case PASSED -> text("tag.passed", check.name());
            // Once the time is over, the player can choose it while they still look at it.
            case WAITING -> waitSeconds > 0 ? text("tag.waiting", check.name(), time(waitSeconds)) : open(check);
            case NEEDS_BETTER -> text("tag.needs_better", check.name());
            case LOST -> text("tag.lost", check.name());
        };
        return isLocked(check, waitSeconds) ? inside.withStyle(ChatFormatting.DARK_GRAY) : inside.withStyle(UiCompat.color(check.color()));
    }

    private static MutableComponent open(CheckTag check) {
        return check.showsChance() ? text("tag.chance", check.name(), check.chance())
                : check.showsDifficulty() ? text("tag.difficulty", check.name(), check.difficulty()) : text("tag.name", check.name());
    }

    public static boolean isLocked(CheckTag check, int waitSeconds) {
        return check.state() == State.WAITING ? waitSeconds > 0 : check.state().isLocked();
    }

    private static Component time(int seconds) {
        if (seconds < 60) return text("seconds", seconds);
        int minutes = (seconds + 59) / 60;
        if (minutes < 60) return text("minutes", minutes);
        int hours = (minutes + 59) / 60;
        return hours < 48 ? text("hours", hours) : text("days", (hours + 23) / 24);
    }

    /** Everything about the check, for whoever points at the answer. */
    public static Component details(CheckTag check, int waitSeconds) {
        // Nothing around it, so that the lines below keep their own colors.
        MutableComponent all = Component.empty().append(check.name().copy().withStyle(UiCompat.color(check.color())));
        if (!check.about().getString().isBlank()) all = line(all, check.about().copy().withStyle(ChatFormatting.GRAY));
        switch (check.state()) {
            case PASSED -> all = line(all, text("passed_before").withStyle(ChatFormatting.GREEN));
            case WAITING -> {
                if (waitSeconds > 0) all = line(all, text("waiting", time(waitSeconds)).withStyle(ChatFormatting.RED));
            }
            case NEEDS_BETTER -> all = line(all, text("needs_better").withStyle(ChatFormatting.RED));
            case LOST -> all = line(all, text("lost").withStyle(ChatFormatting.RED));
            case OPEN -> { }
        }
        if (check.showsDifficulty() && check.state() != State.PASSED) {
            all = line(all, check.dice().equals(Dice.NONE_WORD) ? text("needs_bonus", check.difficulty(), signed(check.bonus()))
                    : text("needs_roll", check.dice(), signed(check.bonus()), check.difficulty()));
            for (CheckTag.Part part : check.parts()) all = line(all, part(part));
            if (check.showsChance()) all = line(all, text("chance", check.chance()));
        }
        return all;
    }

    private static Component part(CheckTag.Part part) {
        return Component.literal("  " + signed(part.amount()) + " ").withStyle(part.amount() < 0 ? ChatFormatting.RED : ChatFormatting.GREEN)
                .append(part.name().copy().withStyle(ChatFormatting.GRAY));
    }

    private static MutableComponent line(MutableComponent all, Component line) { return all.append("\n").append(line); }

    private static String signed(int number) { return number < 0 ? String.valueOf(number) : "+" + number; }

    // ---- after the roll ----

    /** Such as "14 + 3 = 17 of 15". */
    public static Component sum(CheckRoll roll) {
        String sum = roll.faces().isEmpty() ? String.valueOf(roll.bonus()) : roll.bonus() == 0 ? String.valueOf(roll.rolled())
                : roll.rolled() + (roll.bonus() < 0 ? " - " : " + ") + Math.abs(roll.bonus()) + " = " + roll.total();
        return roll.difficulty() == CheckTag.HIDDEN ? Component.literal(sum) : text("of", sum, roll.difficulty());
    }

    public static MutableComponent verdict(CheckRoll roll) {
        return text((roll.decided() ? "critical_" : "") + (roll.passed() ? "success" : "failure"))
                .withStyle(roll.passed() ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    /** All of it in one line. */
    public static Component result(CheckRoll roll) {
        return text("result", roll.name().copy().withStyle(UiCompat.color(roll.color())), sum(roll), verdict(roll));
    }

    private static MutableComponent text(String key, Object... args) { return Component.translatable(KEY + key, args); }
}

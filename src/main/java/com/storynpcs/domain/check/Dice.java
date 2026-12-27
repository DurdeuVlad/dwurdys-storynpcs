package com.storynpcs.domain.check;

import java.util.Optional;
import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a skill check rolls, such as {@code 1d20} or {@code 2d6}. {@link #NONE} rolls nothing: then the
 * bonus of the player alone has to reach the difficulty.
 */
public record Dice(int count, int sides) {

    public static final int MAX_COUNT = 10;
    public static final int MAX_SIDES = 100;
    public static final Dice NONE = new Dice(0, 0);
    public static final Dice D20 = new Dice(1, 20);
    /** How {@link #NONE} is written in files. */
    public static final String NONE_WORD = "none";
    public static final String ALLOWED = "none, or dice such as 1d20, 2d6 or 1d100";

    private static final Pattern FORM = Pattern.compile("([0-9]{1,2})?d([0-9]{1,3})");

    public Dice {
        boolean none = count == 0 && sides == 0;
        if (!none && (count < 1 || count > MAX_COUNT || sides < 2 || sides > MAX_SIDES)) {
            throw new IllegalArgumentException("dice are 1 to " + MAX_COUNT + " with 2 to " + MAX_SIDES + " sides");
        }
    }

    public static Optional<Dice> parse(String text) {
        String word = text == null ? "" : text.trim().toLowerCase(java.util.Locale.ROOT);
        if (word.equals(NONE_WORD)) return Optional.of(NONE);
        Matcher form = FORM.matcher(word);
        // NONE has a word of its own
        if (!form.matches() || form.group(2).matches("0+")) return Optional.empty();
        try {
            return Optional.of(new Dice(form.group(1) == null ? 1 : Integer.parseInt(form.group(1)),
                    Integer.parseInt(form.group(2))));
        } catch (IllegalArgumentException outOfRange) {
            return Optional.empty();
        }
    }

    public boolean isNone() { return count == 0; }

    /** @param below gives a random number from 0 up to, but not including, what it is asked for */
    public int[] roll(IntUnaryOperator below) {
        int[] faces = new int[count];
        for (int i = 0; i < count; i++) faces[i] = 1 + below.applyAsInt(sides);
        return faces;
    }

    /** Whether every die shows its highest side. */
    public boolean isBest(int[] faces) { return !isNone() && sum(faces) == count * sides; }

    /** Whether every die shows a one. */
    public boolean isWorst(int[] faces) { return !isNone() && sum(faces) == count; }

    public static int sum(int[] faces) { return java.util.Arrays.stream(faces).sum(); }

    /**
     * Whether a roll reaches the difficulty.
     *
     * @param extremesDecide whether the best roll always succeeds and the worst one always fails
     */
    public boolean passes(int[] faces, int bonus, int difficulty, boolean extremesDecide) {
        if (extremesDecide && isBest(faces)) return true;
        if (extremesDecide && isWorst(faces)) return false;
        return (long) sum(faces) + bonus >= difficulty;
    }

    /** How likely a roll succeeds, from 0 to 1. */
    public double chance(int bonus, int difficulty, boolean extremesDecide) {
        if (isNone()) return bonus >= difficulty ? 1 : 0;
        double[] sums = {1}; // the chance of each sum so far, from the lowest one on
        for (int die = 0; die < count; die++) {
            double[] next = new double[sums.length + sides - 1];
            for (int i = 0; i < sums.length; i++) {
                for (int face = 0; face < sides; face++) next[i + face] += sums[i] / sides;
            }
            sums = next;
        }
        double chance = 0;
        for (int i = 0; i < sums.length; i++) {
            boolean decided = extremesDecide && (i == 0 || i == sums.length - 1);
            if (decided ? i > 0 : (long) count + i + bonus >= difficulty) chance += sums[i];
        }
        return Math.min(1, chance);
    }

    /** The chance as players read it. Only what is certain is called 0 or 100. */
    public int percent(int bonus, int difficulty, boolean extremesDecide) {
        if (isNone()) return bonus >= difficulty ? 100 : 0;
        if (!extremesDecide && (long) count * sides + bonus < difficulty) return 0;
        if (!extremesDecide && (long) count + bonus >= difficulty) return 100;
        return (int) Math.max(1, Math.min(99, Math.round(chance(bonus, difficulty, extremesDecide) * 100)));
    }

    @Override
    public String toString() { return isNone() ? NONE_WORD : count + "d" + sides; }
}

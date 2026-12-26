package com.storynpcs.creator.recipe;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import com.storynpcs.domain.common.NamespacedId;

/**
 * Pure carpentry-bench matching engine (P8-4). Given a 3x3 or 4x4 input grid of
 * namespaced item ids, finds the recipe in a group that produces it.
 * Shaped recipes match the grid slot-for-slot; shapeless recipes match as a
 * multiset of non-empty slots. Deterministic: the first recipe in the
 * registry's sorted order wins, and overlapping matches are reported, never
 * resolved arbitrarily by iteration order.
 */
public final class CarpentryBenchMatcher {

    private CarpentryBenchMatcher() {}

    public record Match(CarpentryRecipe recipe, String outputItemId, int outputCount) {}

    public record Result(Match match, List<NamespacedId> allMatches) {
        public boolean ambiguous() {
            return allMatches.size() > 1;
        }
    }

    /**
     * Match {@code input} ({@link CarpentryRecipe#GRID} or {@link CarpentryRecipe#LARGE_GRID} slots,
     * null/blank = empty) against every recipe in {@code groupId}.
     * The deterministic winner is the first match in sorted-id order;
     * {@link Result#allMatches} lists every matching recipe so callers can
     * surface ambiguity instead of silently picking one.
     */
    public static Result match(DefinitionRegistryView registry, NamespacedId groupId, List<String> input) {
        if (input == null || input.size() != CarpentryRecipe.GRID && input.size() != CarpentryRecipe.LARGE_GRID) {
            throw new IllegalArgumentException("input grid must have " + CarpentryRecipe.GRID + " or "
                    + CarpentryRecipe.LARGE_GRID + " slots");
        }
        List<String> normalized = normalize(input);
        List<NamespacedId> matches = new ArrayList<>();
        CarpentryRecipe winner = null;
        for (var recipe : registry.getRecipesInGroup(groupId)) {
            boolean hit = recipe.isShapeless()
                    ? matchesShapeless(recipe.getGrid(), normalized)
                    : matchesShaped(recipe.getGrid(), normalized);
            if (hit) {
                matches.add(recipe.getId());
                if (winner == null) {
                    winner = recipe;
                }
            }
        }
        Match first = winner == null ? null
                : new Match(winner, winner.getOutputItemId(), winner.getOutputCount());
        return new Result(first, List.copyOf(matches));
    }

    /** Shaped: exact slot-for-slot equality after normalization. */
    static boolean matchesShaped(List<String> recipeGrid, List<String> input) {
        return normalize(recipeGrid).equals(input);
    }

    /** Shapeless: same multiset of non-empty slots, order irrelevant. */
    static boolean matchesShapeless(List<String> recipeGrid, List<String> input) {
        List<String> need = nonEmpty(recipeGrid);
        List<String> have = new ArrayList<>(nonEmpty(input));
        for (String item : need) {
            if (!have.remove(item)) {
                return false;
            }
        }
        return have.isEmpty();
    }

    /**
     * Whether what lies on the table is this recipe. The table hands over only the
     * rows and columns in use, so where on the table it lies makes no difference;
     * mirrored works as well, as for Minecraft's own recipes.
     *
     * @param empty   whether there is nothing in a place of the table
     * @param accepts whether an item fits a place of the recipe's grid
     */
    static <T> boolean matchesTable(CarpentryRecipe recipe, int width, int height, List<T> items,
                                    Predicate<T> empty, BiPredicate<Integer, T> accepts) {
        int columns = recipe.width();
        List<Integer> filled = new ArrayList<>();
        for (int slot = 0; slot < recipe.getGrid().size(); slot++) {
            String id = recipe.getGrid().get(slot);
            if (id != null && !id.isBlank()) filled.add(slot);
        }
        if (filled.isEmpty()) return false;
        if (recipe.isShapeless()) return assign(filled, items.stream().filter(empty.negate()).toList(), accepts);
        int left = filled.stream().mapToInt(slot -> slot % columns).min().orElseThrow();
        int right = filled.stream().mapToInt(slot -> slot % columns).max().orElseThrow();
        int top = filled.get(0) / columns;
        int bottom = filled.get(filled.size() - 1) / columns;
        if (right - left + 1 != width || bottom - top + 1 != height) return false;
        for (boolean mirrored : new boolean[] {false, true}) {
            boolean fits = true;
            for (int i = 0; i < items.size() && fits; i++) {
                int column = i % width;
                int slot = (top + i / width) * columns + left + (mirrored ? width - 1 - column : column);
                fits = filled.contains(slot) ? accepts.test(slot, items.get(i)) : empty.test(items.get(i));
            }
            if (fits) return true;
        }
        return false;
    }

    /** Each item needs a place of its own; tries again when an earlier choice blocks a later item. */
    private static <T> boolean assign(List<Integer> places, List<T> items, BiPredicate<Integer, T> accepts) {
        if (places.size() != items.size()) return false;
        if (items.isEmpty()) return true;
        for (Integer place : places) {
            if (!accepts.test(place, items.get(0))) continue;
            List<Integer> rest = new ArrayList<>(places);
            rest.remove(place);
            if (assign(rest, items.subList(1, items.size()), accepts)) return true;
        }
        return false;
    }

    private static List<String> normalize(List<String> grid) {
        List<String> out = new ArrayList<>(grid.size());
        for (String s : grid) out.add(s == null ? "" : s.trim());
        return out;
    }

    private static List<String> nonEmpty(List<String> grid) {
        List<String> out = new ArrayList<>();
        for (String s : grid) {
            if (s != null && !s.isBlank()) {
                out.add(s.trim());
            }
        }
        return out;
    }

    /** Narrow seam so the matcher can run against a registry snapshot in tests. */
    @FunctionalInterface
    public interface DefinitionRegistryView {
        List<CarpentryRecipe> getRecipesInGroup(NamespacedId groupId);
    }
}

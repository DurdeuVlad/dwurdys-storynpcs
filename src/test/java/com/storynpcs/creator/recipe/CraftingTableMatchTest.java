package com.storynpcs.creator.recipe;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CraftingTableMatchTest {

    private static final String S = "minecraft:stick";
    private static final String I = "minecraft:iron_ingot";

    private static CarpentryRecipe recipe(boolean shapeless, String... grid) {
        CarpentryRecipe recipe = new CarpentryRecipe();
        recipe.setGrid(List.of(grid));
        recipe.setShapeless(shapeless);
        return recipe;
    }

    private static boolean crafts(CarpentryRecipe recipe, int width, int height, String... items) {
        return CarpentryBenchMatcher.matchesTable(recipe, width, height, List.of(items), String::isEmpty,
                (slot, item) -> recipe.getGrid().get(slot).equals(item));
    }

    @Test
    void shapeWorksAnywhereOnTheTable() {
        // The hook: an ingot with a stick under it, drawn in the right column.
        CarpentryRecipe hook = recipe(false, "", "", I, "", "", S, "", "", "");
        assertThat(crafts(hook, 1, 2, I, S)).isTrue();
        assertThat(crafts(hook, 1, 2, S, I)).isFalse();
        assertThat(crafts(hook, 2, 1, I, S)).isFalse();
    }

    @Test
    void mirroredShapeWorksToo() {
        CarpentryRecipe axe = recipe(false, I, I, "", I, S, "", "", S, "");
        assertThat(crafts(axe, 2, 3, I, I, I, S, "", S)).isTrue();
        assertThat(crafts(axe, 2, 3, I, I, S, I, S, "")).isTrue();
        assertThat(crafts(axe, 2, 3, I, I, I, S, S, S)).as("one stick too many").isFalse();
    }

    @Test
    void shapelessNeedsEachItemOnce() {
        CarpentryRecipe mix = recipe(true, I, S, "", "", "", "", "", "", "");
        assertThat(crafts(mix, 2, 1, S, I)).isTrue();
        assertThat(crafts(mix, 2, 2, S, I, "", S)).isFalse();
        assertThat(crafts(mix, 2, 1, S, S)).isFalse();
    }

    @Test
    void aPlaceTakenTooEarlyDoesNotSpoilTheRest() {
        // Any sword and a named sword: whichever lies first, the named one must end up in its own place.
        CarpentryRecipe forge = recipe(true, "sword", "named sword", "", "", "", "", "", "", "");
        List<String> onTable = List.of("named sword", "sword");
        assertThat(CarpentryBenchMatcher.matchesTable(forge, 2, 1, onTable, String::isEmpty,
                (slot, item) -> slot == 0 || item.equals("named sword"))).isTrue();
    }

    @Test
    void largeRecipesStayOnTheCarpentryBench() {
        CarpentryRecipe door = recipe(false, I, I, "", "", I, I, "", "", I, I, "", "", I, I, "", "");
        door.setId(com.storynpcs.domain.common.NamespacedId.of("test:door"));
        door.setOutputItemId("minecraft:iron_door");
        assertThat(door.validate().getErrors()).isEmpty();
        door.setCraftingTable(true);
        assertThat(door.validate().getErrors()).extracting(error -> error.code()).containsExactly("RECIPE_TOO_LARGE");
    }
}

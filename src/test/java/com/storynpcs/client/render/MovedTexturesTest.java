package com.storynpcs.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Names of Minecraft 1.21.1 and where the same pictures are in 26.1.2. */
class MovedTexturesTest {
    @ParameterizedTest
    @CsvSource({"fox/snow_fox, fox/fox_snow", "fox/snow_fox_sleep, fox/fox_snow_sleep", "witch, witch/witch",
            "cow/cow, cow/cow_temperate", "chicken, chicken/chicken_temperate", "pig/pig, pig/pig_temperate",
            "cat/all_black, cat/cat_all_black", "rabbit/white_splotched, rabbit/rabbit_white_splotched",
            "llama/creamy, llama/llama_creamy", "panda/lazy_panda, panda/panda_lazy",
            "frog/cold_frog, frog/frog_cold", "cow/brown_mooshroom, cow/mooshroom_brown",
            "guardian_elder, guardian/guardian_elder", "turtle/big_sea_turtle, turtle/turtle",
            "wandering_trader, wandering_trader/wandering_trader", "snow_golem, snow_golem/snow_golem",
            "zombie/husk, zombie/husk", "nothing/like_this, nothing/like_this"})
    void aPictureThatMovedIsFound(String old, String now) {
        assertEquals(picture(now), MovedTextures.find(picture(old), picture(now)::equals));
    }

    private static Identifier picture(String name) {
        return Identifier.withDefaultNamespace("textures/entity/" + name + ".png");
    }
}

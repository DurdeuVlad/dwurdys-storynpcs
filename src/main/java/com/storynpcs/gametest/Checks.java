package com.storynpcs.gametest;

import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;

import java.util.Objects;

/** Checks that the test helper of later Minecraft versions brings along. */
final class Checks {

    private Checks() {}

    static <T> void assertValueEqual(GameTestHelper helper, T actual, T expected, String what) {
        if (!Objects.equals(actual, expected)) {
            throw new GameTestAssertException("Expected " + what + " to be " + expected + ", but was " + actual);
        }
    }
}

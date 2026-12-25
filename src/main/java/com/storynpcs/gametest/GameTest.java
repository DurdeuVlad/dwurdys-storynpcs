package com.storynpcs.gametest;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a static in-game test; {@link GameTestRegistration} hands it to Minecraft. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@interface GameTest {

    /** Structure the test runs in, without the mod id. */
    String template();

    int timeoutTicks() default 100;

    /** Tests of one batch run together; other batches wait for them. */
    String batch() default "default";
}

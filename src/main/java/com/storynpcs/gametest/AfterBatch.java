package com.storynpcs.gametest;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a static method with the level as its parameter that puts things back after a batch, also when a
 * test failed. It runs after each test of the batch, so give a test that changes the server a batch of its own.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@interface AfterBatch {

    String batch();
}

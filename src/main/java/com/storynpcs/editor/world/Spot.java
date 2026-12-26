package com.storynpcs.editor.world;

/** A place in the world and the direction somebody looks in. */
public record Spot(String dimension, double x, double y, double z, float yaw) {}

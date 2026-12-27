package com.storynpcs.integration;

import java.util.List;

/** What Farmer's Delight tells about a player. */
public final class FarmersDelightKinds {

    /** Counts each portion that a player takes out of a cooking pot. The target is the meal, or {@link #ANY}. */
    public static final OutsideKind COOK = OutsideKind.step("farmersdelight:cook");

    /** The target for a step that any meal counts for. */
    public static final String ANY = "*";

    public static final List<OutsideKind> ALL = List.of(COOK);

    private FarmersDelightKinds() {}
}

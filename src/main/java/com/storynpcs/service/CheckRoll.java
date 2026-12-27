package com.storynpcs.service;

import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * How a skill check went, for the player who rolled it.
 *
 * @param faces      what each die showed; empty for a check without dice
 * @param difficulty {@link CheckTag#HIDDEN} when the server keeps it to itself
 * @param decided    whether the dice alone decided, because they showed the best or the worst
 */
public record CheckRoll(Component name, int color, int sides, List<Integer> faces, int bonus, List<CheckTag.Part> parts,
                        int difficulty, boolean passed, boolean decided) {

    public CheckRoll {
        faces = List.copyOf(faces);
        parts = List.copyOf(parts);
    }

    public int rolled() { return faces.stream().mapToInt(Integer::intValue).sum(); }

    public int total() { return rolled() + bonus; }
}

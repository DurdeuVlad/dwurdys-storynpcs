package com.storynpcs.integration;

import net.minecraft.network.chat.Component;

import java.util.Optional;

/** Names of what other mods know, for texts. The server asks the mods, an editor its catalog. */
@FunctionalInterface
public interface OutsideNames {

    /** The name players know; empty when the mod is not there to ask. */
    Optional<Component> name(OutsideKind kind, String target);
}

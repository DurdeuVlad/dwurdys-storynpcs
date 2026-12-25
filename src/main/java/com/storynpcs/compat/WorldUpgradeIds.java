package com.storynpcs.compat;

import java.util.List;

/**
 * Entities that Minecraft's world upgrade has to know, see {@code WorldUpgradeSchemaMixin}.
 *
 * <p>Plain text on purpose: the upgrade code is set up before any mod registers
 * its content. A game test compares the list with the registry.
 */
public final class WorldUpgradeIds {

    public static final List<String> ENTITIES = List.of(
            "storynpcs:npc",
            "storynpcs:npc_chair_mount",
            "storynpcs:npc_fake_living",
            "storynpcs:npc_projectile");

    private WorldUpgradeIds() {}
}

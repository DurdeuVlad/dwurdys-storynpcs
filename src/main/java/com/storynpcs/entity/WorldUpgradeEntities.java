package com.storynpcs.entity;

import java.util.List;

/**
 * The entities Minecraft's world upgrade has to know, see {@code WorldUpgradeSchemaMixin}.
 *
 * <p>Plain text on purpose: the upgrade code is set up before any mod registers its
 * content. A game test compares the list with the registry, so a new entity cannot
 * be forgotten here.
 */
public final class WorldUpgradeEntities {
    public static final List<String> IDS = List.of(
            "storynpcs:npc", "storynpcs:npc_projectile",
            "storynpcs:npc_chair_mount", "storynpcs:npc_fake_living");

    private WorldUpgradeEntities() {}
}

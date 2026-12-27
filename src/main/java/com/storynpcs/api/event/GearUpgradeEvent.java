package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;

import java.util.UUID;

/**
 * A blacksmith tried to upgrade an item of a player.
 *
 * @param itemId such as {@code minecraft:diamond_sword}
 * @param before the level of the item before the try
 * @param after  its level now; 0 when it broke
 */
public record GearUpgradeEvent(UUID playerUuid, NamespacedId smithId, String itemId, int before, int after,
                               Outcome outcome) implements StoryNpcsEvent {

    /** FAILED and PROTECTED leave the item as it was. */
    public enum Outcome { SUCCESS, FAILED, PROTECTED, LEVEL_LOST, BROKEN }
}

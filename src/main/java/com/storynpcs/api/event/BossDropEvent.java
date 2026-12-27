package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;

import java.util.UUID;

/**
 * A player picked up something that a boss dropped.
 *
 * @param item     its id, directly followed by its data if it has any
 * @param first    whether this item is new in the player's log of the boss
 * @param complete whether the player now has every item of the log
 */
public record BossDropEvent(UUID playerUuid, NamespacedId npcId, String item, int amount, boolean first,
                            boolean complete) implements StoryNpcsEvent {}

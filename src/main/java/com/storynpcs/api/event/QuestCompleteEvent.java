package com.storynpcs.api.event;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestReward;

import java.util.List;
import java.util.UUID;

/**
 * @param received what the player got, without rewards that luck kept from them
 * @param choices  what they can still pick one of
 */
public record QuestCompleteEvent(UUID playerUuid, NamespacedId questId, List<QuestReward> received,
                                 List<QuestReward> choices) implements StoryNpcsEvent {
    public QuestCompleteEvent {
        received = List.copyOf(received);
        choices = List.copyOf(choices);
    }
}

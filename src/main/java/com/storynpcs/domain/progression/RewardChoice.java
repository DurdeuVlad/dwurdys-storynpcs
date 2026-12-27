package com.storynpcs.domain.progression;

import com.storynpcs.domain.quest.QuestReward;

import java.util.List;
import java.util.UUID;

/**
 * Rewards of which a player still has to pick one. It keeps copies, so that nothing is lost when
 * the quest they come from changes or goes.
 *
 * @param source the quest, or whatever else gave them
 * @param title  what players call that
 */
public record RewardChoice(UUID id, String source, String title, List<QuestReward> rewards) {
    public RewardChoice {
        if (id == null || rewards == null || rewards.isEmpty()) {
            throw new IllegalArgumentException("a choice needs an id and rewards");
        }
        source = source == null ? "" : source;
        title = title == null ? "" : title;
        rewards = List.copyOf(rewards);
    }
}

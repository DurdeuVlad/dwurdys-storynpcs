package com.storynpcs.lite;

import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;

import java.util.OptionalInt;
import java.util.UUID;

/** What the quest rules need from a player. Paper answers it in the game, a plain object in the tests. */
public interface QuestPlayer {
    UUID id();

    /** How many items the player carries that count for this COLLECT_ITEM objective. */
    int held(QuestObjective objective);

    /** Takes that many counting items, all or none. */
    boolean take(QuestObjective objective, int amount);

    int carried(String itemId);

    boolean isAt(String target);

    int level();

    boolean isNight();

    boolean hasPermission(String node);

    /** Empty when the scoreboard objective does not exist. */
    OptionalInt score(String objective);

    void giveItem(String itemId, int amount);

    void giveExperience(int amount);

    /** Runs a server command, with %player% as the player's name. */
    void runCommand(String command);

    void questStarted(Quest quest);

    void questProgress(Quest quest, QuestObjective objective, int count);

    void questCompleted(Quest quest);
}

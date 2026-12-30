---
title: Write a quest
keywords: [quest editor, quest objectives, repeatable, quest rewards]
---
1. Run `/storynpcs quest gui`. Give the quest an ID of its own and a title.
2. Add the objectives and a reward.
3. Use the [Dialogue Wand](talk.md) on the NPC who gives the quest. Add an answer with the action `START_QUEST` and the quest's ID.
4. Give that answer a status condition, so that it disappears once the quest is accepted.

{{ picture("author", "A player brings firewood to Old Barnaby.", "A red-hooded player holds out a log to the merchant in purple beside a woodpile.") }}

## Objectives

{{ values("domain/quest/QuestObjective","Type") }}

`consume: true` takes the items on delivery. An escort can wait for a player who falls behind, see [escort settings](settings.md#escort).

## Rewards and repeats

**Rewards:** {{ values("domain/quest/QuestReward","Type") }}

**Repeats:** {{ values("domain/quest/Quest","RepeatType") }}. `NORMAL` can be done once, `REPEATABLE` any number of times. The hour and time zone of a new day are under [days](settings.md#days).

## The file of a delivery quest

Quests are saved in the world, in `storynpcs/definitions/quests/`. This one comes with the mod. Change the ID in a copy.

{{ example("quests/firewood") }}

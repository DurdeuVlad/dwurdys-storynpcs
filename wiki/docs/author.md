---
title: Write a quest
keywords: [quest editor, quest objectives, repeatable, quest rewards]
---
Run `/storynpcs quest gui`. Give the quest a unique ID and a title. Start with a delivery. Add a collection step and a conversation with the recipient. Choose an item reward.

{{ picture("author", "A player brings firewood to Old Barnaby.", "A red-hooded player holds out a log to the merchant in purple beside a woodpile.") }}

## Offer it

Use the [Dialogue Wand](talk.md) on the giver. Add an answer with `START_QUEST` targeting the quest ID. Set a status condition so the offer disappears after acceptance. Test with too few items, then enough, then speak to the recipient again.

## Objectives

{{ values("domain/quest/QuestObjective","Type") }}

For a delivery set `consume: true`. For a visit use a location the player can reach. An escort can wait for a player who gets too far ahead. Check [escort settings](settings.md#escort) before designing a long route.

## Rewards and repeats

Reward types include {{ values("domain/quest/QuestReward","Type") }}.

Repeat types include {{ values("domain/quest/Quest","RepeatType") }}. Use `NORMAL` for a one-time story and `REPEATABLE` for an errand. Check [days](settings.md#days) for the reset hour and time zone.

## A working delivery

Save quest definitions in `storynpcs/definitions/quests/` inside the world. This example already ships with the mod. Change its ID if you make a copy.

{{ example("quests/firewood") }}

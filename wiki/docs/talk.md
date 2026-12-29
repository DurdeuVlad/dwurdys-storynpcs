---
title: Conversations
keywords: [dialogue wand, branching dialogue, answers, conversation map]
---
![A captain offers a quest to defeat a ghost](shots/07.jpg)

1. Use the **Dialogue Wand** on an NPC. Choose the greeting and write the opening line.
2. Add an answer. Give it a destination line or an action. Use **+** for a new line.
3. Choose **Try it** before saving. Open **Map** to check where answers lead. Check both the first visit and a visit after accepting the quest.

![Conversation map with linked answers](shots/17.jpg)

## Conditions and actions

A condition controls whether an answer appears. An action runs when the player chooses it. For Valerie, the offer checks `QUEST_STATUS` for `NOT_STARTED`. Once the quest is active, the reminder takes its place.

**Conditions**
{{ values("domain/dialogue/DialogueCondition","Type") }}

**Actions**
{{ values("domain/dialogue/DialogueAction","Type") }}

## Valerie's conversation file

Follow `entryNodeId` to the first node. Each `targetNodeId` points to another line in the same file. The quest ID must match the [quest definition](author.md).

{{ example("dialogues/captain_dialogue") }}

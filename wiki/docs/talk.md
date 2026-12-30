---
title: Conversations
keywords: [dialogue wand, branching dialogue, answers, conversation map]
---
![A captain offers a quest to defeat a ghost](shots/07.jpg)

1. Use the **Dialogue Wand** on an NPC. Choose the greeting and write the first line.
2. Add an answer. It leads to another line or does something. **+** makes a new line.
3. **Try it** plays the conversation before you save. **Map** shows where each answer leads.

![Conversation map with linked answers](shots/17.jpg)

## Conditions and actions

A condition decides whether an answer appears. An action runs when the player picks it. Valerie's offer has the condition `QUEST_STATUS` with `NOT_STARTED`, so it goes away once the quest is active.

**Conditions:** {{ values("domain/dialogue/DialogueCondition","Type") }}

**Actions:** {{ values("domain/dialogue/DialogueAction","Type") }}

## Valerie's conversation file

It starts at `entryNodeId`. Each `targetNodeId` is another line in the same file. The quest ID is the one in the [quest's file](author.md).

{{ example("dialogues/captain_dialogue") }}

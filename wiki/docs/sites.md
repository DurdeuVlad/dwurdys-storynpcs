---
title: Places that change
keywords: [phasing, world remembers, looks, rebuilt village, changing place, per player]
---
A burned house can stand rebuilt for the player who finished the quest, while a new player beside them still sees the ruin. Both see each other. The walls and floors are real for whoever sees them.

{{ shot("seasons", "Sorrelwick at the same moment, for a player before and after its story.", "Two views of the same village, above in deep snow, below in spring with pink trees", 1448) }}

## Make one

1. Run `/storynpcs region wand` and click two opposite corners around the building. Click **[Changing place]** in the chat.
2. Name it. Click **Add a look**, name it "Rebuilt" and add the condition **Quest**, your quest, **completed**.
3. Save and click **[Build]** in the chat. You are now in a copy of the place.
4. Rebuild the house in creative mode and click **[Save and close]**.

The box can have up to 1,048,576 blocks, such as 128 x 64 x 128.

## What should stand in the world?

One version stands in the real world. The others are looks. In a look, **chests, furnaces, beds, buttons and redstone do nothing for players**, and nobody can break or place blocks.

So let the version with working chests stand in the world. For a village that ends up rebuilt, make the ruin the look, for everybody whose quest is not completed.

## Who sees what

A player sees the first look whose conditions they meet. A look without conditions has to be given:

- in a conversation, with the action `SHOW_LOOK`,
- with `/storynpcs site show <players> <place> <look>`. `auto` lets the conditions decide again.

**Parties see the same** shows the whole party what its leader sees.

## People for one look

Under **Who sees it** in the [NPC editor](npc.md), add the condition **Sees a place as** with the place and the look. The NPC then comes and goes with the walls. For two versions of a village, make two sets of NPCs.

Animals, monsters and NPCs without this condition walk in the real world. To players with another look they seem to go through walls. Keep monsters away with a [region](zones.md#protect-a-region).

## Commands

| Command | What it does |
|---|---|
| `/storynpcs site list` | Lists all places |
| `/storynpcs site here` | Says where you are and what you see |
| `/storynpcs site see <place> <look>` | Shows a look only to you. `auto` ends it |
| `/storynpcs site build <place> <look>` | Goes back to the copy |
| `/storynpcs site look take <place> <look>` | Saves what stands in the world now as a look |

They need the permission `storynpcs.sites`. All settings: [sites](settings.md#sites). To show the change as a film, add a [cutscene](scripts.md#make-a-cutscene).

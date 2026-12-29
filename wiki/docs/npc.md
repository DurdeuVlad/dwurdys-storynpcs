---
title: Make an NPC
keywords: [NPC wand, create NPC, change skin, paint skin, animations]
---
Right-click a block with the **NPC Wand**. Choose a starting role, name the character and save. Right-click the character with the wand to edit it again. Switch to **All** if a field is missing.

![The NPC creation menu](shots/15.jpg)

## Create by command

`/storynpcs npc create storynpcs:innkeeper Mina`

Use `/storynpcs npc edit storynpcs:innkeeper` to reopen Mina. Keep the ID stable when changing the display name. [Give Mina a conversation](talk.md) and try it with an empty hand.

## Skin and model

![Appearance controls in the NPC editor](shots/16.jpg)

Under **Look**, choose a body and skin. Use **Paint the skin** to draw directly on the figure. Drag with the right mouse button to turn it. Save, then verify the result from a second player's view. For an NPC that should appear only after a quest, set **Who sees it** and test without a creator tool.

## Animation library

Run `/storynpcs animation`. Choose **New**, pose the figure, add another pose with **+** and press **Play**. Assign the result under **Look > Animations**. A world animation with the same ID takes priority over a built-in animation.

{{ moves() }}

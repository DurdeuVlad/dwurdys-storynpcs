---
title: Make an NPC
keywords: [NPC wand, create NPC, change skin, paint skin, animations]
---
Right-click a block with the **NPC Wand**. Choose a role, type a name, save. Right-click the NPC with the wand to edit it. **All** shows every field.

![The NPC creation menu](shots/15.jpg)

## Create by command

`/storynpcs npc create storynpcs:innkeeper Mina`

`/storynpcs npc edit storynpcs:innkeeper` opens Mina again. You can change the name, but keep the ID. Next: [a conversation](talk.md).

## Skin and model

![Appearance controls in the NPC editor](shots/16.jpg)

Choose body and skin under **Look**. **Paint the skin** lets you draw on the figure. Hold the right mouse button to turn it. **Who sees it** can hide an NPC until a quest is done. Put the creator tool away to see what players see.

## Animations

Run `/storynpcs animation` and choose **New**. Pose the figure, add the next pose with **+**, press **Play**. Give it to an NPC under **Look > Animations**. An animation in the world replaces a built-in one with the same ID.

{{ moves() }}

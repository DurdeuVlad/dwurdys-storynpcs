---
title: Questions and problems
keywords: [missing NPC, no room, goblins missing, reload error, invisible NPC]
---
## Where are the goblins?

Look behind you: quickstart uses a goblin that is already near. If Barnaby or Kestrel is missing, there was no room. Go to open ground and try again. [Removing the demo](start.md) also removes the demos of others.

## Why is the NPC invisible?

Look at **Who sees it** in the editor, and at the player's quest and faction. With a creator tool in hand you see NPCs that others don't. If only the skin is missing on [Lite](lite.md), the player has not taken the resource pack.

## Why is there no quest arrow?

- `showArrows` is off in the [client settings](client.md).
- `guide.enabled` or `guide.arrows` is off on the [server](settings.md).
- The step has no fixed place, such as collecting logs.

## Why did my change disappear?

Run `/storynpcs reload` and read its messages. Check the world folder and the ID inside the file, and compare with the [history](packs.md).

## Why is a command missing?

You don't have the [permission](rights.md).

## How do I report a problem?

`/storynpcs report`, if the server allows it. Add the loader, the Minecraft version, the command and the exact error. Take private things out before you send it.

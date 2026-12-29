---
title: Questions and problems
keywords: [missing NPC, no room, goblins missing, reload error, invisible NPC]
---
## Where are the goblins?

Quickstart can reuse a nearby goblin even if it is behind you. Look around before running the command again. If Barnaby or Kestrel is missing, find open ground and check the messages about space. [Demo cleanup](start.md) can affect other players' demos.

## Why is the NPC invisible?

Check **Who sees it** and test with and without a creator tool. Check the player's quest and faction status. A missing skin is a separate issue. On [Lite](lite.md), check the resource pack.

## Why is there no quest arrow?

Check `showArrows` on the [client](client.md) and `guide.enabled` and `guide.arrows` on the [server](settings.md). Check that the next step has a destination. A player can collect logs in many places.

## Why did my change disappear?

Check the world path, the ID inside the file and the messages from `/storynpcs reload`. Compare the file with its [history](packs.md). If a command is missing, check [permissions](rights.md).

## How do I report a problem?

Try `/storynpcs report` if the server allows it. Record the loader, Minecraft version, command and exact error. Review the report for private information before sharing it with the server owner.

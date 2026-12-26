# Getting started with Dwurdy's StoryNPCs

From a fresh install to your own NPC in about five minutes. Content authors can continue with [docs/creator](creator/).

## Requirements

- Minecraft **1.20.1**, Forge **47.1.10 or newer** (built against 47.1.33; NeoForge 47.1 for 1.20.1 works too), Java 17
- The StoryNPCs jar from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/storynpcs) or [GitHub Releases](https://github.com/DurdeuVlad/dwurdys-storynpcs/releases)

Put the jar in `mods/` on the server **and** on every client.

## 1. Play the demo

As an operator, stand on dry open ground and run:

```
/storynpcs quickstart
```

- **Captain Valerie** has a goblin bounty. The mark over her head shows she has a quest for you.
- **Old Barnaby** runs a shop, and pays two emeralds for eight logs.
- **Kestrel** fights beside you for two emeralds a day.
- **Goblin raiders** stand straight ahead. Take a weapon.

You also get the wands. `/storynpcs quickstart remove` removes the demo NPCs.

## 2. Change it

- **NPC Wand, right-click an NPC**: opens its editor, with the sections on the left and a preview on the right. **Simple** shows the common settings, **All** shows every one. `/storynpcs npc edit <id>` does the same without the wand.
- **Dialogue Wand on an NPC**: its conversation. All lines are on the left. Pick one to write what the NPC says, the answers a player can give, and what comes after each. **+** writes the next line, **Try it** plays the conversation without saving, and **Map** shows it as a graph.
- `/storynpcs animation`: all animations, playing. **New** opens the animator: drag an arm, a leg or the head, add the next pose with **+**, press **Play**. In the NPC editor, **Look > Animations** sets what an NPC plays while it stands, walks or talks.
- `/storynpcs hub`: every editor in one place.

## 3. Make your own

Right-click the ground with the **NPC Wand** and choose what the NPC should be: villager, shopkeeper, quest giver, guard, enemy, companion or blank. Its editor opens next, and everything can still be changed there. Left-click an NPC with the wand to remove it.

- **Talk**: what it says when clicked and now and then, or a full conversation with answers to choose from.
- **Look > Paint the skin**: paint on the figure itself. Drag with the right mouse button to turn it, scroll to zoom. **Start from...** takes another skin to go on from, and you can drop a skin file from your computer onto the window. Players see the result when you save.
- **Who sees it**: conditions a player must meet. Everyone else does not see the NPC, or is turned away. While you hold a creator tool you always see it, so you can still edit it.

By command:

```
/storynpcs npc create storynpcs:my_npc Optional Name
```

This writes the NPC's file and spawns it two blocks in front of you. `/storynpcs help` lists the commands, and `/sn` is the short alias.

Everything is stored as YAML you can read, copy and put in version control:

```
world/storynpcs/
  definitions/     npcs/, dialogues/, quests/, factions/, skins/ and more: edit freely
  history/         the last 20 versions of each of those files: managed by the mod
  progression/     what each player has done: managed by the mod
  support/         problem reports and feedback
```

Edit a file while the server runs, then `/storynpcs reload`. A broken file is reported by name with what to fix. Skins in `skins/` are normal PNG skin files (64x64, 64x32 or 128x128). `Old Guard.png` can be chosen for any NPC under **Skin from > Painted**, or in its file with `skinSource: PAINTED` and `skinPainted: storynpcs:old_guard`. To ship content with a modpack, copy the `definitions` folder into the world you ship.

## Start with a village

`/storynpcs zone find starter_village` looks for flat land and offers to build Larkhill, a village with 14 villagers and 8 quests for new players. Look at how it is made, change it, or save a village of your own as one file: see [zones](creator/ZONES.md).

## Undo a change

Every save keeps the version before it, 20 for each file. That also counts for files you edit by hand: they are looked at when the server starts and on `/storynpcs reload`.

1. Open `/storynpcs hub` and choose **Earlier versions**. The last thing that was changed or deleted is on top.
2. Open it and pick a version. Red lines go away, green lines come back.
3. Press **Restore this**. NPCs in the world change at once. The version you replaced stays in the list, so you can go back again.

If nobody can join, use the server console:

```
storynpcs history                                   what was changed, the newest first
storynpcs history npcs/miller.yaml                  the versions of one file
storynpcs history restore 3 npcs/miller.yaml        bring version 3 back
```

To keep more or fewer than 20 versions, use `/storynpcs config set history.versions 50` (0 to 500; 0 keeps none). A lower number removes the oldest versions of a file the next time it is saved, and of all files on the next reload or restart.

A version is refused when it does not fit the world any more, for example because its faction was deleted. The message names what is missing: bring that back first.

This does not replace a backup of your world. What players have done, such as quest progress, is not part of it.

## For players (no operator needed)

- `/storynpcs me`: your quests and faction standing
- `/storynpcs panel quests` (or `factions`, `mail`, `companions`, `transport`): your own screens
- **O**, or sneak and right-click a player: do quests together in a [party](creator/PARTIES.md)
- `/storynpcs report <what happened>`: save a problem report

The quest tracker's side, height, size and pop-ups are in **Mods > StoryNPCs > Config**. The same screen can turn off skins linked from the web.

## Settings for a server or a modpack

The rules of the server are in `serverconfig/storynpcs-server.toml` in the folder of the world. `/storynpcs config` lists them, and changes them while the server runs. See [settings](CONFIGURATION.md).

## If something goes wrong

- A definition will not load: `/storynpcs reload` prints the exact problem. `/storynpcs history` brings back the version that worked.
- Something behaves oddly: see [reporting-problems.md](reporting-problems.md).
- Known limits are listed in the [release notes](RELEASE-NOTES.md).

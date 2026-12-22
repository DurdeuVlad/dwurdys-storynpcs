# Getting started with Dwurdy's StoryNPCs

From a fresh install to your own NPC in about five minutes. Content authors can continue with [docs/creator](creator/).

## Requirements

- Minecraft **1.21.1**, NeoForge **21.1.x** (built against 21.1.248), Java 21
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

- **NPC Wand, sneak and right-click an NPC**: name, skin, stats, movement, stance, equipment, dialogue and behaviour rules.
- **Dialogue Wand on an NPC**: its conversation, as a graph.
- `/storynpcs hub`: every editor in one place.

## 3. Make your own

```
/storynpcs npc create storynpcs:my_npc Optional Name
```

This writes the NPC's file and spawns it two blocks in front of you. `/storynpcs help` lists the commands, and `/sn` is the short alias.

Everything is stored as YAML you can read, copy and put in version control:

```
world/storynpcs/
  definitions/     npcs/, dialogues/, quests/, factions/ and more: edit freely
  progression/     what each player has done: managed by the mod
  support/         problem reports and feedback
```

Edit a file while the server runs, then `/storynpcs reload`. A broken file is reported by name with what to fix. To ship content with a modpack, copy the `definitions` folder into the world you ship.

## For players (no operator needed)

- `/storynpcs me`: your quests and faction standing
- `/storynpcs panel quests` (or `factions`, `mail`, `companions`, `transport`): your own screens
- `/storynpcs team`: share quest progress with friends
- `/storynpcs report <what happened>`: save a problem report

The quest tracker's side, height, size and pop-ups are in **Mods > StoryNPCs > Config**. The same screen can turn off skins linked from the web.

## If something goes wrong

- A definition will not load: `/storynpcs reload` prints the exact problem.
- Something behaves oddly: see [reporting-problems.md](reporting-problems.md).
- Known limits are listed in the [release notes](RELEASE-NOTES.md).

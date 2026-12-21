![StoryNPCs](https://media.forgecdn.net/attachments/2450/485/banner-png.png)

**StoryNPCs lets you put real characters in your world: NPCs with a name, a title, a skin, branching conversations, quests, factions and jobs.** You build them in game with editors and creator tools, or write them as plain YAML files that live in the world folder. Either way the result is the same files, so a whole town of characters can ship with your modpack or server.

Villagers trade and stand around. StoryNPCs is for the guard captain who hands out bounties, the farmer who needs wheat for the garrison and the banker who keeps your valuables. Players walk up, talk, pick an answer, get a quest, and the world remembers what they did.

## Talk to them

- **Named NPCs:** every NPC shows its own skin, name and title above its head, plus a quest mark when it has something for you.
- **Branching dialogue:** each option leads to another node. Options can be hidden behind conditions and can run actions when picked, such as starting a quest.
- **Graph editor:** open any dialogue in game to see every node and link. Add nodes, link options, validate, undo and save back to the file.

## Give players something to do

| | |
|---|---|
| **Quests** | Kill, collect, visit or talk-to objectives. Rewards in XP, items, faction points or commands. One-time, daily or weekly. Started from dialogue or by command. |
| **Factions** | Each player has a standing with every faction. Set the starting points, the hostile line and the friendly line. Below the hostile line, that faction's NPCs attack on sight. |
| **Traders** | Listings cost one or two items. Limited listings count down as players buy. |
| **Bankers** | A private vault for each player at the banker NPC, with extra tabs they buy for a price you set. |
| **Mail** | Quests and NPCs can send players letters, and players can write their own. |

## Give NPCs a job

Bards buff nearby players, healers heal allies, transporters carry players to travel points they have unlocked, and 11 job types (guard, farmer, builder, follower, spawner, item giver and more) are set in the NPC's YAML. **Behaviour rules** react to triggers such as being damaged, being talked to, low health or a timer, with a condition and an action, no code needed.

## Built for modpack and server makers

- **Everything is a file.** `world/storynpcs/definitions` holds every NPC, dialogue, quest and faction as YAML you can read, diff, version and copy into another world.
- **Change it live.** Edit files while the server runs, then `/storynpcs reload`. Every file is checked first and only content that passes is swapped in. Problems name the file they came from.
- **In-game authoring.** Sneak and right-click an NPC with the NPC Wand to edit it. The Authoring Hub lists 17 panels with the command for each, and nine creator tools have their own creative tab.
- **Import from CustomNPCs.** `/storynpcs import` reads CustomNPCs clone exports. It runs as a dry run first, then applies with rollback if anything fails.
- **Hooks for other mods.** NeoForge events for quests, dialogue and NPCs, a typed Java API and bounded scripts.

## Getting started

1. Install StoryNPCs on the server **and** on every client (NeoForge 1.21.1, Java 21). It needs nothing else.
2. As an operator, run `/storynpcs quickstart`. It spawns a demo NPC and gives you the authoring tools.
3. `/storynpcs npc create <id> [name]` writes a new NPC file and spawns it. `/storynpcs hub` opens the Authoring Hub.
4. Players use `/storynpcs me` to see their quests and faction standing.

## Status: public beta

StoryNPCs is in **public beta** (0.11.0-beta.4, on the Beta channel). It covers most of what CustomNPCs does, but it is **not a verified drop-in replacement**: behaviour has not been checked side by side against CustomNPCs, and some performance targets are still being tuned on real servers. Some editor screens are still rough. Back up your world before updating, and please report what you find.

Source, changelog and issues: [https://github.com/DurdeuVlad/dwurdys-storynpcs](https://github.com/DurdeuVlad/dwurdys-storynpcs)

***

Found a bug, or have an idea for this mod? Tell us in the [Dwurdy Workshop Discord](https://discord.gg/JEEffxDDMW), where we maintain it. Developers, testers, 3D modellers and 2D artists are welcome, and any help is appreciated.

We also maintain: [Create: Contour](https://www.curseforge.com/minecraft/mc-mods/create-contour), [Dawnmine](https://www.curseforge.com/minecraft/mc-mods/dawnmine), [Dungeon World](https://www.curseforge.com/minecraft/mc-mods/dungeon-world), [Dwurdy Sharks](https://www.curseforge.com/minecraft/mc-mods/dwurdy-sharks), [Gatehouse](https://www.curseforge.com/minecraft/mc-mods/gatehousemc), [HeapHammer](https://www.curseforge.com/minecraft/mc-mods/heaphammer), [ItemGraph](https://www.curseforge.com/minecraft/mc-mods/itemgraph), [Lifepath](https://www.curseforge.com/minecraft/mc-mods/lifepath), [Straja](https://www.curseforge.com/minecraft/mc-mods/straja).

![StoryNPCs](https://media.forgecdn.net/attachments/2500/279/storynpcs-banner-versions-png.png)

**StoryNPCs lets you put real characters in your world: NPCs with a name, a title, a skin, branching conversations, quests, factions and jobs.** You build them in game with editors and creator tools, or write them as plain YAML files that live in the world folder. Either way the result is the same files, so a whole town of characters can ship with your modpack or server.

Villagers trade and stand around. StoryNPCs is for the guard captain who hands out bounties, the farmer who needs wheat for the garrison and the banker who keeps your valuables. Players walk up, talk, pick an answer, get a quest, and the world remembers what they did.

## Talk to them

- **Named NPCs:** every NPC shows its own skin, name and title above its head, plus a mark that shows each player their own next step: `!` for a quest they can take, `?` where a running quest leads.
- **Branching dialogue:** each option leads to another node. Options can be hidden behind conditions and can run actions when picked, such as starting a quest or opening the shop.
- **Conversation editor:** write what the NPC says and what players can answer, like a script. Try it before you save, see the whole talk on a map, and undo anything.

## Give players something to do

| | |
|---|---|
| **Quests** | Kill, gather, deliver, visit or talk-to objectives. Rewards in XP, items, faction points or commands. One-time, repeatable, daily or weekly. A tracker on the screen follows progress. |
| **Companions** | Players hire an NPC for a daily wage. It follows, guards and fights beside them. |
| **Factions** | Each player has a standing with every faction. Set the starting points, the hostile line and the friendly line. Below the hostile line, that faction's NPCs attack on sight. |
| **Traders** | Listings cost one or two items. Limited listings count down as players buy. |
| **Bankers** | A private vault for each player at the banker NPC, with extra tabs they buy for a price you set. |
| **Mail** | Quests and NPCs can send players letters, and players can write their own. |

## Give NPCs a job

Bards buff nearby players, healers heal allies, travel desks sell trips to the places you choose, and 11 job types (guard, farmer, builder, follower, spawner, item giver and more) are set in the NPC editor or its YAML. **Behaviour rules** react to triggers such as being damaged, being talked to, low health or a timer, with a condition and an action, no code needed.

## Built for modpack and server makers

- **Everything is a file.** `world/storynpcs/definitions` holds every NPC, dialogue, quest and faction as YAML you can read, diff, version and copy into another world.
- **Change it live.** Edit files while the server runs, then `/storynpcs reload`. Every file is checked first and only content that passes is swapped in. Problems name the file they came from.
- **In-game authoring.** Right-click an NPC with the NPC Wand to edit its look, lines, fighting, movement, shop, job, items and rules on one screen with a live preview. The Authoring Hub lists 17 panels with the command for each, and nine creator tools have their own creative tab.
- **Import from CustomNPCs** (for worlds from 1.21.1 and 1.20.1, also after you move them to 26.1.2). `/storynpcs import customnpcs` brings over the NPCs standing in your world and your clones, with their looks, stats, items, roles, shops and scripts, and your dialogs, quests, factions, travel places, recipes and scenes. Players keep their progress and what is in their banks. It first shows what will come over and lists what will not. Your CustomNPCs files are never changed.
- **Scripts.** Write JavaScript that makes an NPC talk, walk somewhere, attack, wave, run commands and remember things. Every script says what it is allowed to do, and one that takes too long is stopped before it slows the server down.
- **Hooks for other mods.** NeoForge events for quests, dialogue and NPCs, and a typed Java API.

## Getting started

1. Install StoryNPCs on the server **and** on every client (NeoForge on Minecraft 26.1.2 or 1.21.1, or Forge on Minecraft 1.20.1). It needs nothing else.
2. As an operator, run `/storynpcs quickstart`. It builds a small scene to play (a bounty, a shop, a delivery, a companion for hire) and gives you the authoring tools. `/storynpcs quickstart remove` cleans it up.
3. `/storynpcs npc create <id> [name]` writes a new NPC file and spawns it. `/storynpcs hub` opens the Authoring Hub.
4. Players use `/storynpcs me` to see their quests and faction standing, and `/storynpcs report <what happened>` to save a problem report for the server owner.

## Good to know

- **Tested** on a dedicated server with several players, and in a pack with 190 other mods, including a memory test.
- **Crowds:** hundreds of NPCs are fine. Thousands in one place will slow a server down. Measured numbers are in the release notes on GitHub.
- **Updating Minecraft?** NPCs with their gear, bank items, quests, faction points and shops come along from 1.20.1 to 1.21.1 and from 1.21.1 to 26.1.2, checked on real servers. Make a copy of the world first.
- **Coming from CustomNPCs?** StoryNPCs covers most of what it does and imports your content. Your NPCs stand where they stood, and their scripts run as they are. The skins that ship with CustomNPCs only show while that mod is installed, and scripts for blocks, items and players do not come over. The import tells you about each NPC that loses something.
- **Translations:** in-game text is in one language file. A few technical editor messages are English only.

Source, changelog and issues: [https://github.com/DurdeuVlad/dwurdys-storynpcs](https://github.com/DurdeuVlad/dwurdys-storynpcs)

License: MIT. Free to use in any modpack, public or private, no permission needed. The bundled building schematics ported from CustomNPCs stay CC BY-NC (credit Noppes, non-commercial).

***

Found a bug, or have an idea for this mod? Tell us in the [Dwurdy Workshop Discord](https://discord.gg/JEEffxDDMW), where we maintain it. Developers, testers, 3D modellers and 2D artists are welcome, and any help is appreciated.

We also maintain: [Create: Contour](https://www.curseforge.com/minecraft/mc-mods/create-contour), [Dawnmine](https://www.curseforge.com/minecraft/mc-mods/dawnmine), [Dungeon World](https://www.curseforge.com/minecraft/mc-mods/dungeon-world), [Dwurdy Sharks](https://www.curseforge.com/minecraft/mc-mods/dwurdy-sharks), [Gatehouse](https://www.curseforge.com/minecraft/mc-mods/gatehousemc), [HeapHammer](https://www.curseforge.com/minecraft/mc-mods/heaphammer), [ItemGraph](https://www.curseforge.com/minecraft/mc-mods/itemgraph), [Lifepath](https://www.curseforge.com/minecraft/mc-mods/lifepath), [Straja](https://www.curseforge.com/minecraft/mc-mods/straja).

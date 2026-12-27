**StoryNPCs Lite puts characters with a story on your Paper server, and players need nothing installed.** A guard captain hands out bounties, a merchant sells bread and has an errand, a sword for hire fights beside you for a daily wage. You make them in the game, with windows and a wand.

It is the plugin version of the [StoryNPCs mod](https://www.curseforge.com/minecraft/mc-mods/storynpcs). It runs the same code for quests, conversations and fights, and leaves out only what needs the mod in the player's game.

## What players get

- **Conversations**: Click an NPC, read, pick an answer, in Minecraft's own windows. Answers can depend on quests, items and reputation.
- **Quests**: Kill, gather, deliver, craft, fish, escort, defend and more, some against the clock. The side of the screen shows progress, with an arrow and the distance to the next step. `/journal` lists every quest, boss and place.
- **Parties**: Do quests together and see each other's health. Everybody who fought a boss gets their own loot.
- **Boss fights**: Marks on the ground show where the next attack lands. Phases, helpers and shields, with loot for everybody who fought.
- **Party dungeons**: Rooms, a boss and a chest for each player. Every party gets its own copy, and a beaten player starts again at the last checkpoint.
- **Coins and auctions**: Coins go into a wallet. Players put things up for sale at an auctioneer and are paid when they sell.
- **Blacksmiths**: Raise a sword from +1 to +9. The better it gets, the bigger the risk.
- **Quest boards**: New tasks for each player every day, and a chest for those who finish them.
- **World events**: A gang raids the town, a caravan needs guards. Everybody near takes part, and everybody who helped is paid.
- **Titles and rankings**: Earn a title and wear it above your name. Boards in town show who is first.
- **Services**: Shops with stock, banks, travel, mail, healers and companions for hire.
- **Factions**: Each player has a standing. Anger the goblins and they attack on sight.

## Three places to start with

**Larkhill** is a farming village below a goblin camp, with 14 villagers and 8 quests from level 1 to level 10. `/storynpcs zone find starter_village` looks for flat land and offers a button to build it there. It takes about 15 seconds. `/storynpcs zone remove starter_village` takes it away and brings the old land back.

**Merrowhaven** is a harbour town behind walls, for levels 10 to 16: 28 people, 8 quests, two quest boards, three events and the Toll King. `/storynpcs zone find market_town` looks for a place. It needs 176 by 104 blocks.

**Karrowmoor** is a mining town for levels 16 to 20, with two dungeons below it, two blacksmiths, an auction hall and 8 quests. `/storynpcs zone find mining_town` looks for a place.

You can save a village of your own as one file and place it on another server, or in the mod.

## What you make, without code

- **NPCs**: right-click with the NPC Wand to set the look, talk, fighting, movement, shop, job and items. Any skin, any mob of the game, any size.
- **Quests and conversations** with their own editors. New ones work at once.
- **Jobs**: guards, farmers, bards, healers, and builders who put up one of 28 buildings block by block.
- **Scenes** in which several NPCs talk, walk and fight on cue, **spawners**, and **rules** such as "shout when hurt".
- **Bosses, levels and regions**: attacks and phases in an editor, NPCs with a level and rank, areas with a name, music and rules such as no building.
- **Dungeons**: `/storynpcs dungeon create NAME` gives you a first room to build on. Set the rooms, enemies and rewards in an editor, then try it alone.
- **Quest boards, events and titles**, each with an editor of its own.
- **Scripts** in JavaScript, if you want more.
- **Undo**: the last 20 versions of everything are kept. Bring one back with a click.

Everything is a YAML file as well, the same as in the mod.

## Set it up

1. Put the jar in `plugins/` and restart the server.
2. As an operator, on dry open ground, run `/storynpcs quickstart`. You get a small scene to play, and the tools to edit it.
3. For a whole village, run `/storynpcs zone find starter_village`. Larkhill needs 152 by 96 blocks.
4. `/storynpcs hub` opens every editor. `/storynpcs config` lists every setting.

Permissions such as `storynpcs.quests` let builders work on one thing only, for example with LuckPerms.

## What is left out

These need the [mod](https://www.curseforge.com/minecraft/mc-mods/storynpcs) in the player's game:

- the animator (NPCs can sit, lie, wave, point, bow, dance and more, but you can't make movements of your own)
- painting skins in the game
- most of the mod's own blocks, such as the border and the player detector
- body proportions, such as dwarfs and elves
- mobs and items of other mods

## Good to know

- **Paper 1.21.11** with Java 21, not Spigot. Not tried on Folia or on forks of Paper.
- **Skins** reach players as a small resource pack that the server hands out itself. There is nothing to host. Who says no sees the NPCs without their skins. Behind a proxy such as Velocity, one setting is needed: see the guide.
- **Players on other versions** can join with ViaVersion and ViaBackwards. Tested with 26.1.2 and 1.21.4. Before 1.21.9, NPCs show one of Minecraft's default skins, without the line under their name.
- **This is a beta.** It was tested with 20 bot players and about 140 NPCs at once, at 14 ms per tick on 4 cores, and not yet by a group of real people. Try it on a copy of your server first, and tell us what you find.

***

Guide, with everything that works in another way than in the mod: [plugin guide](https://github.com/DurdeuVlad/dwurdys-storynpcs/blob/ver/26.1.2/lite/README.md). Source: [GitHub](https://github.com/DurdeuVlad/dwurdys-storynpcs). License: MIT.

Found a bug, or have an idea? Tell us in the [Dwurdy Workshop Discord](https://discord.gg/JEEffxDDMW), where we maintain it.

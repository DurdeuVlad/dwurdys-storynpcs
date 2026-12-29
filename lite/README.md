# StoryNPCs Lite

[StoryNPCs](../README.md) as a plugin for Paper servers. NPCs with conversations, quests, shops, jobs
and fights, made in the game with windows. **Players need no mod.**

It is a smaller product beside the mod. It runs the mod's own server code, so NPCs, quests and
conversations follow the same rules, and both read the same files. What needs the mod in the player's
game is left out, and the lists below say what that is.

**State: 0.8.0, a beta.** For Paper 1.21.11 with Java 21.

Download: [CurseForge](https://www.curseforge.com/minecraft/bukkit-plugins/storynpcs-lite). The newest file there is
0.7.0, with [its own guide](https://github.com/DurdeuVlad/dwurdys-storynpcs/blob/c8ff7cdd/lite/README.md). This page describes 0.8.0, which is not released yet: it adds places that look
different for each player, cutscenes, rolling dice, daily routines and the village Sorrelwick.

## Start

1. Put the jar in `plugins/` and restart the server.
2. As an operator, on dry open ground: `/storynpcs quickstart`. You get a guard captain with a goblin
   bounty, a merchant with a shop and an errand, a sword for hire, the goblins, and the wands to edit them.
   For a whole village with 14 villagers and 8 quests: `/storynpcs zone find starter_village`. For a town with
   28 people, quest boards and a raid at the gate: `/storynpcs zone find market_town`. For a mining town with
   two dungeons, blacksmiths and an auction hall: `/storynpcs zone find mining_town`.
3. `/storynpcs hub` opens every editor. `/storynpcs tool` gives the wands and other tools.

## What works as in the mod

- **Conversations** with branches, conditions, and answers that start quests, open the shop, give items or run commands.
- **[Skill checks](../docs/creator/CHECKS.md)**: answers that roll dice, with a bonus from what the player has done and wears.
- **[Quests](../docs/creator/QUESTS.md)**: kill, gather, deliver, visit, talk, make, fish, use a block, escort and defend,
  with item, experience, faction, title, command and mail rewards, by chance or for the player to pick; one-time,
  repeatable, daily or weekly, with a time limit if you like.
- **[Quest boards](../docs/creator/BOARDS.md)** with new tasks for each player every day, and **ranking boards**.
- **[World events](../docs/creator/EVENTS.md)**: raids, caravans and holidays that everybody near takes part in.
- **[Titles](../docs/creator/TITLES.md)** that players earn and wear, and a list of what each boss drops.
- **[Party dungeons](../docs/creator/DUNGEONS.md)** with rooms, difficulties, checkpoints and a chest for each player.
  Every party gets its own copy. Build your own in the game: `/storynpcs dungeon create NAME`.
- **[Coins](../docs/creator/COINS.md)** in a wallet, as a price or a reward, and **[auctioneers](../docs/creator/AUCTIONS.md)**
  where players sell to each other.
- **[Blacksmiths](../docs/creator/BLACKSMITH.md)** who raise gear up to +9, with a chance, a price and a risk that you set.
- **Shops** with stock and restocking, **banks** with fees, **travel places**, **mail**, gifts and healers.
- **Companions** for hire, who follow and fight for their player.
- **Factions** with standing for each player.
- **[Daily routines](../docs/creator/ROUTINES.md)**: NPCs work by day, sit in the tavern in the evening and sleep in a bed at night.
- **Jobs**: guard, farmer, builder with the mod's 28 buildings, bard, healer and more.
- **Fights**: respawning, and fair loot for everybody who fought.
- **[Boss fights](../docs/creator/BOSSES.md)**: attacks with a warning mark, phases, helpers, shields and a health bar.
- **[Levels](../docs/creator/LEVELS.md)** of NPCs and players, and **[regions](../docs/creator/REGIONS.md)** with levels, music and rules.
- **Parties** with shared quests and the members' health on the screen.
- **NPCs for some players only**, by quest, level, faction and more.
- **Scenes** in which several NPCs talk and act on cue, **behaviour rules**, **spawners**, **wild NPCs**.
- **Scripts** in JavaScript, and windows of your own that scripts open.
- **Zones**: a [whole village as one file](../docs/creator/ZONES.md), the starter village Larkhill, the harbour town
  Merrowhaven, the mining town Karrowmoor, or your own.
- **Undo**: the last 20 versions of every file, with what changed.
- **Any mob of the game** as the body of an NPC, and any size.

## What works in another way

| In the mod | In Lite |
| --- | --- |
| Screens of the mod | Minecraft's own dialog windows; chests for shops, banks, auctions, smiths and the doors of dungeons |
| Coin and coin pouch, two items | Items of Minecraft with a mark, that look like a gold nugget and a bundle. No recipe and no villager takes them |
| Bonus of upgraded gear, worked out when it is needed | Written on the item, so that every player sees the right numbers. It follows your settings within a second. Without the plugin the numbers stay on the item |
| Quest tracker and party frames at the edge | The sidebar. `/storynpcs tracker` hides it |
| Journal key | `/journal` |
| Arrow to the next step | An arrow and the distance in the sidebar |
| Speech bubbles and quest marks | Floating text that each player sees for themselves |
| Quest Board and Ranking Board, two blocks | Boards of wood that stand in the world without a block. Place them with `/storynpcs tool quest_board` and `ranking_board`, change them or take them down with the NPC Wand. Those of a zone from the mod come along, and go along when you save it again |
| Title above the name of a player | Floating text with the title, the name and the score that your server shows there. Hidden when the name is hidden, such as by sneaking. With a plugin that hides the names to draw its own, turn on `titles.inChat` instead |
| Title in chat and in the player list | Behind the name, as your other plugins write it |
| Dice that roll on the screen | They roll as numbers in the window of the conversation. A click lets them land. The result stays above the next line and in the chat |
| Places that look different for each player | The same, with walls, doors, ladders, water and light of their own. See [what follows the world](#places-that-look-different-for-each-player) |
| Cutscenes with camera, black bars, words and fades | The same. Players hold the jump key or sneak to skip. The bars are made for a field of view of about 60 to 100. Boss bars and the sidebars of other plugins stay on the screen |
| Answer that cannot be chosen after a failed check | A gray answer. It says how long to wait, and does nothing when clicked |
| Conversation map | An outline of the conversation |
| Skins | A small resource pack that the server offers when players join, see below |
| Marks of boss attacks | An edge of colored dust. Inside it, sparks run from the middle to the edge and reach it when the blow lands |
| Outlines of regions | Lines of colored dust |
| Name of a region | A title |
| Music of regions and bosses | Music discs start again when they end. Every other sound plays once |
| Level beside the name, in a color for each player | Beside the name, in one color |
| 10 emotes and 29 ready animations | Sitting, lying, crawling, sneaking, bowing, nodding, waving, pointing, raising an arm and dancing with what Minecraft can move. `think`, `cry` and `somersault` are not shown |
| Quest Location block | Coordinates in the quest, or a travel place. Places of a zone from the mod work, and stay in it when you save it again |
| Carpentry bench | Your recipes work in every crafting table |
| Tools from the creative tab | `/storynpcs tool` |
| `storynpcs-server.toml` | `plugins/StoryNPCsLite/config.yml` |

## What is left out

These need the mod in the player's game:

- the animator, and animations made with it
- painting skins in the game (skins painted with the mod are shown)
- the mod's own blocks, except the two boards
- body proportions such as dwarf and elf, single body parts, tint, glow
- your own level on the screen (`/storynpcs level` tells it), and the bubble around a boss with a shield
- the NPC's portrait in conversations, and the live preview in the editor
- mobs and items of other mods, and links to mods such as FTB Teams

## Places that look different for each player

`/storynpcs site` works as in the mod, with the building place and the editor in `/storynpcs hub`. See the
[guide](../docs/creator/SITES.md), and try it with the village that comes along: `/storynpcs zone find frozen_village`.

What a player sees there stops them, carries them and burns them, and their own arrows stick in it.
NPCs that belong to a look walk, sit and sleep in it.
These follow the world and not what a player sees:

- monsters, animals and other things that are not NPCs
- dropped items, boats and minecarts, and thrown snowballs and potions
- blocks that other plugins read, such as for a claim or for a check on cheats. A strict check on flying may
  need an exception for the area

Everything else that stands in a look is decoration, as in the mod: chests do not open and beds are for NPCs.

## Which players can join

Minecraft 1.21.11. With [ViaVersion](https://viaversion.com) and ViaBackwards also others:

| Player's game | Windows | Skins |
| --- | --- | --- |
| 1.21.9 and newer (looked at: 1.21.11, 26.1.2) | dialogs | yes |
| before 1.21.9 (looked at: 1.21.4) | ViaBackwards makes chest windows of them | NPCs look like one of Minecraft's default players, without the line under their name; mob bodies are not affected |

Players with a game before 1.21.9 are not asked for the skins, because it could not show them.

## Skins

- `skinTexture` in an NPC's file, the skin field in the editor, or the name of a Minecraft player.
- Your own pictures: `plugins/StoryNPCsLite/skins/guard.png` is the skin
  `storynpcs:textures/entity/guard.png`.
- A web address. The server downloads the picture, not the players.

The server puts them in a small resource pack and hands it out itself, on the port that players join
by. Nothing has to be hosted or opened. After a change, `/storynpcs skins` sends the new ones.
The skins of a new zone go to everybody at once.

Behind a proxy such as Velocity this port is not reachable. Put `plugins/StoryNPCsLite/skins.zip` on a
web server and write its address in `skins.packUrl`.

A player who says no still sees every NPC, only without its skin.

## Settings, texts and permissions

- `plugins/StoryNPCsLite/config.yml` has every setting with a comment. Changes count when you save
  the file. `/storynpcs config` lists, explains and changes them in the game or from the console. What
  they do: [settings of the mod](../docs/CONFIGURATION.md#all-settings), and these:

| Setting | Default | What it does |
| --- | --- | --- |
| `skins.sendPack` | `true` | Whether players are offered the skins |
| `skins.required` | `false` | Whether a player who refuses them has to leave |
| `skins.packUrl` | empty | Where players download them, when that is not this server |

- Every text can be changed or translated: `plugins/StoryNPCsLite/lang/en_us.json` or another
  language, with only the lines that differ.
- [The mod's permissions](../docs/CONFIGURATION.md#permissions), such as `storynpcs.quests`, work with
  LuckPerms. Operators have all of them.
- NPCs, quests and the rest are files in `world/storynpcs/definitions/`, the same as in the mod. See the
  [quickstart for files](../docs/creator/QUICKSTART.md).

## Load

20 bot players who fight, read the journal and do quests among about 140 NPCs: 14 ms per tick on average,
of the 50 ms a server has, on 4 cores. 20 bot players against one boss: 7 ms. 20 bot players with titles in a
raid on Merrowhaven: 12 ms.

## Dungeons and their two worlds

Dungeons stand in two worlds of their own, `storynpcs:dungeons` and `storynpcs:dungeons_day`. The plugin brings
them along; on the first start with it the server makes a folder for each beside your world.

You can take the plugin away again. Let everybody leave the dungeons first: a player who logged off inside one
wakes up at the same coordinates of the normal world. The two folders can then be deleted.

## Not tried yet

More than two real game clients at once, many parties in dungeons at once, Folia, forks of Paper, and the
import from CustomNPCs.

## Building

```bash
./gradlew -p lite build                                            # the plugin, in lite/build/libs
.github/scripts/lite-boot.sh 1.21.11 lite/build/libs/storynpcs-lite-0.8.0.jar   # on a real server
```

The code of the mod in `../src/main/java` is compiled against Paper, which has the same Minecraft
inside. `mod-sources.gradle` replaces the few words that differ and says why; a replacement that finds
nothing fails the build. What the mod asks of NeoForge is in `src/main/java/net/neoforged`. Files with
the same path here as in the mod take their place.

Each Minecraft version needs a build of its own.

---
title: StoryNPCs Lite for Paper
description: "The same NPCs, quests and conversations as a plugin. Players join without installing anything."
keywords: [Lite, Paper plugin, bukkit, spigot, vanilla clients, install, resource pack, Velocity, ViaVersion, dungeon, coins, auction, blacksmith, remove]
---
{{ lite() }} Players need no mods. Quests, conversations and fights work as in the mod.

[Download StoryNPCs Lite on CurseForge](https://www.curseforge.com/minecraft/bukkit-plugins/storynpcs-lite)

**This is a beta.** It was tested with 20 bot players and about 140 NPCs at once, not yet by a large group of people. Try it on a copy of your server first.

{{ lite_shot("conversation", "A conversation in StoryNPCs Lite. The window is Minecraft's own.", "A dialog window with three answers for Captain Valerie") }}

## Set it up

1. Put the jar in `plugins/` and restart the server. It needs Paper. Spigot does not work, Folia was not tried.
2. Stand on dry, open ground as an operator and run `/storynpcs quickstart`. You get Captain Valerie with a goblin bounty, a merchant and a sword for hire.
3. `/storynpcs hub` opens every editor, `/storynpcs tool` gives you the wands.
4. Join with a normal account and open [the journal](paper.md).

These commands look for flat land and offer a button to build there:

| Command | What you get |
|---|---|
| `/storynpcs zone find starter_village` | Larkhill, a farming village with 14 villagers and 8 quests |
| `/storynpcs zone find market_town` | Merrowhaven, a harbour town with 28 people, quest boards and raids |
| `/storynpcs zone find mining_town` | Karrowmoor, a mining town with two dungeons, two blacksmiths and an auction hall |

## Dungeons, coins and blacksmiths

These guides are on GitHub, for Lite {{ lite_version() }}:

- **[Dungeons](https://github.com/DurdeuVlad/dwurdys-storynpcs/blob/{{ lite_ref() }}/docs/creator/DUNGEONS.md):** every party gets its own copy, with a boss and a chest for each player. Make one with `/storynpcs dungeon create NAME`.
- **[Coins](https://github.com/DurdeuVlad/dwurdys-storynpcs/blob/{{ lite_ref() }}/docs/creator/COINS.md):** a wallet for prices and rewards.
- **[Auctions](https://github.com/DurdeuVlad/dwurdys-storynpcs/blob/{{ lite_ref() }}/docs/creator/AUCTIONS.md):** players sell to each other.
- **[Blacksmiths](https://github.com/DurdeuVlad/dwurdys-storynpcs/blob/{{ lite_ref() }}/docs/creator/BLACKSMITH.md):** gear from +1 to +9. You set the chance, the price and the risk.

{{ lite_shot("dungeon", "The last fight of the Ember Vault, one of the two dungeons below Karrowmoor.", "A player stands inside a red ring on the floor of a dungeon while the boss Orrin Karrow raises an arm") }}

## What is different from the mod

| In the mod | In Lite |
|---|---|
| Screens of the mod | Minecraft's own windows, and chests for shops, banks, auctions and smiths |
| Journal key | `/journal` |
| Quest tracker at the edge of the screen | The sidebar. `/storynpcs tracker` hides it |
| Quest board and ranking board as blocks | Boards of wood. Place them with `/storynpcs tool quest_board` or `ranking_board` |
| Quest Location block | Coordinates in the quest, or a travel place |
| Carpentry bench | Its recipes work in every crafting table |
| Tools in the creative tab | `/storynpcs tool` |
| `storynpcs-server.toml` | `plugins/StoryNPCsLite/config.yml` |

**Not in Lite:** the animator, painting skins in the game, body shapes such as dwarf and elf, the mod's other blocks, and anything from other mods. Lite {{ lite_version() }} also has no [daily routines](routines.md), [skill checks](checks.md), [places that change](sites.md) or cutscenes.

Zones and NPC files work in both. They are in `world/storynpcs/definitions/`.

## Which players can join

Minecraft 1.21.11 needs nothing. Others can join if the server has [ViaVersion](https://viaversion.com) and ViaBackwards, tried with 26.1.2 and 1.21.4. Players below 1.21.9 see Minecraft's default skins on NPCs, without the line under the name.

## Skins

The server sends the skins as a small resource pack, on the port players join by. Whoever says no sees the NPCs without their skins.

- **Your own picture:** put `guard.png` in `plugins/StoryNPCsLite/skins/` and use `storynpcs:textures/entity/guard.png` as the skin.
- **After a change:** `/storynpcs skins` sends the new ones.
- **Behind a proxy such as Velocity:** players can't reach that port. Put `plugins/StoryNPCsLite/skins.zip` on a web server and write its address in `skins.packUrl`.

{{ skins() }}

## Settings and permissions

`plugins/StoryNPCsLite/config.yml` explains every setting, and [so does this wiki](settings.md). A change counts when you save the file. `/storynpcs config` works in the game and in the console.

[The permissions of the mod](rights.md) work with LuckPerms, such as `storynpcs.quests` for a builder who only makes quests. Operators have all of them.

To change or translate a text, write that line in `plugins/StoryNPCsLite/lang/en_us.json`.

## Remove it

1. Let everybody leave the dungeons. Who logged off inside one wakes up at the same coordinates of the normal world.
2. Stop the server and take the jar out of `plugins/`.
3. You can delete the two dungeon worlds beside your world.

The +1 to +9 on gear stays.

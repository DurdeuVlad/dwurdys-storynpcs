---
title: Modpacks and backups
keywords: [YAML, definitions folder, reload, history, progression]
---
Everything you make is in the world, in `storynpcs/definitions/`. Ship that folder with a clean world, without the `progression/` of your test player.

## Move a character

1. Close the world and make a copy of it.
2. Copy the NPC's file from `npcs/`, and what it uses from `dialogues/`, `quests/`, `factions/`, skins and scripts.
3. Make sure that no other file has the same ID. The ID is inside the file, a new file name does not change it.
4. Run `/storynpcs reload` as an admin and read its messages.

## Recover an earlier file

`/storynpcs history` shows the changes and brings a version back. `history.versions` sets how many are kept. This does not change player progress or terrain. Don't edit `history/` and `progression/` by hand.

## Import

1. Back up the world.
2. Type `/storynpcs import ` as an admin and press Tab to see the packages.
3. `/storynpcs import <package>` only shows what would happen.
4. `/storynpcs import <package> apply` does it. IDs that exist already are left out.

## Ship settings

Put your [server settings](settings.md) in `config/storynpcs-server.toml`. On 1.20.1 [they are elsewhere](settings.md#on-minecraft-1201). A file in the world wins over it. Leave the [client settings](client.md) to the players.

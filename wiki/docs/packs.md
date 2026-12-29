---
title: Modpacks and backups
keywords: [YAML, definitions folder, reload, history, progression]
---
Make a copy of the closed world before changing a map. Use the world's `storynpcs/definitions/` folder for authored content. Ship that folder with a clean world. Leave your test character's progression behind.

## Move a character

1. Copy the file from `npcs/`. Keep its namespaced ID. Copy its referenced files from `dialogues/`, `quests/` and `factions/`, plus any skins and scripts it needs.
2. Check for an existing definition with the same ID. Renaming a file alone does not change its ID.
3. Run `/storynpcs reload` as an admin. Check the reported paths. Spawn the NPC by ID in a test world and follow each dialogue branch as a new player.

## Recover an earlier file

Use `/storynpcs history` to inspect changes before restoring. The server limits retained versions with `history.versions`. Treat `history/` and `progression/` as managed data. Restoring a definition does not undo player progress or rebuild terrain.

**Minecraft 1.20.1 exception**
Edit `<world>/serverconfig/storynpcs-server.toml` for that world. To seed new worlds put `storynpcs-server.toml` in `defaultconfigs/`. The shared `config/` server path applies to the newer mod lines.

## Preview an import

As an admin, type `/storynpcs import ` and press Tab for available packages. Run `/storynpcs import <package>` for a dry run. Check conflicts before using `/storynpcs import <package> apply`. This form skips conflicts. Back up the world first.

## Ship settings

Put your shared [server settings](settings.md) in `config/storynpcs-server.toml`. Check for a world override before debugging a difference. Leave display choices to the [client](client.md).

---
title: Install and other mods
keywords: [Forge, NeoForge, Minecraft versions, Lifepath, Farmer’s Delight, Iron’s Spells]
---
Pick the [release](https://github.com/DurdeuVlad/dwurdys-storynpcs/releases) for your exact Minecraft version. Put its jar in `mods/` on the server and every client. In single player install it in your game instance. Restart and try [quickstart](start.md). For players without a mod use [StoryNPCs Lite](lite.md).

## Minecraft versions

{{ versions() }}

The 1.20.1 build targets the shared Forge and NeoForge line. Avoid Forge 47.1.7 and 47.1.8. The declared Forge range starts at 47.1.10. The mod guides here use the 1.21.1 line.

**Minecraft 1.20.1 exception**
Edit `<world>/serverconfig/storynpcs-server.toml` for that world. To seed new worlds put `storynpcs-server.toml` in `defaultconfigs/`. The shared `config/` server path applies to the newer mod lines.

## Optional integrations

Use `/storynpcs integrations` with a creator right to check connections. Lifepath supplies skill information. Iron's Spells 'n Spellbooks supplies spells for NPCs. Farmer's Delight provides cooking pots for the Cook job.

{{ mods() }}

On 26.1.2 these three connections are inactive. Their data types remain known so authors can keep the entries when saving. Do not make a required quest depend on one of them there.

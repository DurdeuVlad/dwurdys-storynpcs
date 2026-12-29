---
title: StoryNPCs Lite for Paper
keywords: [Paper plugin, vanilla clients, Lite install, resource pack, Velocity]
---
{{ lite() }} Players can join without installing the mod. This plugin lives in the 26.1.2 source line. Use its own Paper target.

## Install on the server

1. Put the Lite jar in `plugins/` and restart Paper.
2. Join as an operator. On open ground run `/storynpcs quickstart`. Talk to Captain Valerie to check the conversation window.
3. Open `/storynpcs hub`. Use `/storynpcs tool` to choose a wand. A regular stick does not carry the wand's tool marker.
4. Join with a regular player account. Check [the journal and tracker](paper.md).

## Settings and permissions

Use `plugins/StoryNPCsLite/config.yml`. A broken file at startup leaves defaults in effect. A broken edit while running leaves the previous values in effect. Check the console. The plugin checks Bukkit permissions. `storynpcs.admin` defaults to operators. Tool selection checks operator level separately.

## Source and release

The plugin version comes from [Lite's build](https://github.com/DurdeuVlad/dwurdys-storynpcs/blob/v1.8.0-mc26.1.2/lite/build.gradle). The [plugin descriptor](https://github.com/DurdeuVlad/dwurdys-storynpcs/blob/v1.8.0-mc26.1.2/lite/src/main/resources/plugin.yml) names the Paper API it targets.

## NPC skins

{{ skins() }}

Run `/storynpcs skins` with NPC access to offer the current pack to eligible online players. If a player already received the same offer during this connection, the command skips them even if they declined. With ViaVersion, known clients older than 1.21.9 are skipped. If the skin is missing, check the player's resource pack choice and whether the pack URL is reachable.

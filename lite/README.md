# StoryNPCs Lite

The conversations and quests of [StoryNPCs](../README.md) as a plugin for Paper servers. Players need
no mod. It is a smaller product beside the mod, not the whole mod.

**State: test build (0.1.0), not released.** Made for Paper 1.21.11 and Java 21.

## What works

- NPCs that stand still, with a name, a title and things in their hands. NPCs with
  `attackOnSight: true` get the body of a zombie and fight like one.
- Conversations with answers and conditions, in Minecraft's own dialog window.
- Quests: defeat, collect, bring, visit, talk. Rewards: items, experience, faction points, commands.
- Shops, with a stock that all players share, restocking, and offers for friends of a faction.
- NPCs that die come back where they were placed, after `respawnTimeSeconds`.
- Quests in progress on the sidebar. Progress is saved for each player and survives a restart.
- The same YAML files as the mod, from `plugins/StoryNPCsLite/definitions`. The mod's starter pack is
  written there at the first start. For what the files can contain, see the
  [quickstart](../docs/creator/QUICKSTART.md).

## What it does not do

- Never, because it needs the mod on the player's computer: the in-game editors, the animator, the
  skin editor, custom blocks.
- Not yet: banks, hiring and other roles, jobs, NPCs that walk, scripts, items with
  certain data, structures and biome groups as quest places.

When the files ask for something Lite does not do, the server log names it at the start.

## Commands

`/storynpcs list`, `/storynpcs spawn <id> [x y z] [yaw]`, `/storynpcs remove` (look at the NPC),
`/storynpcs reload`. Permission: `storynpcs.admin`.

## Skins

Set `resource-pack-skins: true` in `config.yml` and give players a resource pack with the textures
that `skinTexture` names, for example `assets/storynpcs/textures/entity/captain.png`.

## Building

`./gradlew -p lite build`, the plugin is `lite/build/libs/storynpcs-lite-<version>.jar`.

The build takes the mod's own classes for definitions, dialogues and player progress from
`../src/main/java`, only those it uses. If one of them starts to need Minecraft or NeoForge, this
build fails. `LiteQuests` and `LiteDialogues` follow the rules that the mod has in
`StoryNpcsApplicationService`, which can't be shared yet because it calls Minecraft directly.
A change to those rules has to be made in both places until that class is split.

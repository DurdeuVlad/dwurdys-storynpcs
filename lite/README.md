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
`/storynpcs reload`, `/storynpcs config`. Permission: `storynpcs.admin`. All but `remove` work from the
console too.

## Settings

All in `plugins/StoryNPCsLite/config.yml`, with a comment for each. After editing the file run
`/storynpcs reload`. In the game or from the console: `/storynpcs config` lists them and marks the
changed ones, `config get <key>`, `config set <key> <value>`, `config reset <key>`. A change applies
immediately and is saved.

| Key | Default | What it does |
|---|---|---|
| `conversations.reachBlocks` | 8 | How far away a player may be when picking an answer (2 to 64) |
| `conversations.windowWidth` | 300 | Width of the conversation window (100 to 1000) |
| `conversations.turnToPlayer` | true | NPCs turn to the player who clicks them |
| `sidebar.enabled` | true | Quests in progress on the right side of the screen |
| `sidebar.quests` | 3 | How many quests it shows (1 to 10) |
| `sidebar.objectives` | 5 | How many objectives for each quest (1 to 10) |
| `quests.titles` | true | Big text when a quest starts and ends |
| `quests.sounds` | true | Sounds when a quest starts and ends |
| `quests.progressAboveHotbar` | true | Progress above the hotbar |
| `quests.rewardsInChat` | true | List the rewards in chat when a quest ends |
| `shops.enabled` | true | NPCs sell things |
| `respawning.enabled` | true | NPCs that die come back |
| `npcs.resourcePackSkins` | false | Use the skins of a resource pack, see below |

What players read (quest signs, objectives, rewards, shop notices) is in `messages.yml`, to reword,
color or translate. What NPCs say is in the dialogue files.

`Settings.java` lists the keys. A test fails when it and `config.yml` differ.

## Skins

Set `npcs.resourcePackSkins` to `true` and give players a resource pack with the textures
that `skinTexture` names, for example `assets/storynpcs/textures/entity/captain.png`.

## Building

`./gradlew -p lite build`, the plugin is `lite/build/libs/storynpcs-lite-<version>.jar`.

The build takes the mod's own classes for definitions, dialogues and player progress from
`../src/main/java`, only those it uses. If one of them starts to need Minecraft or NeoForge, this
build fails. `LiteQuests` and `LiteDialogues` follow the rules that the mod has in
`StoryNpcsApplicationService`, which can't be shared yet because it calls Minecraft directly.
A change to those rules has to be made in both places until that class is split.

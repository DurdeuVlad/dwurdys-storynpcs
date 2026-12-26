# Migration guide: from CustomNPCs to StoryNPCs

Status: `CURRENT`: states only what is verified by the test suite.

## Moving from CustomNPCs

You need operator rights (level 2) and StoryNPCs 1.3.1 or newer.

CustomNPCs does not exist for Minecraft 26.1.2. Its files stay in the world when you move
the world from Minecraft 1.21.1 or 1.20.1, and that is what the import reads.

1. **In the old Minecraft version, save the NPCs you want as clones in CustomNPCs**, with
   its cloner tool. Only clones are files the import can read; an NPC that merely stands in
   the world is not brought over, and is gone once the world is moved. Already moved? Open
   your copy of the old world, save the clones there and copy its `customnpcs` folder into
   the new world.
2. Make a copy of the world, then open it in Minecraft 26.1.2 with StoryNPCs and without
   CustomNPCs. Items that belong to CustomNPCs itself (its coins and tools) cannot be read
   there. If your shops use them, import in the old Minecraft version first, with StoryNPCs
   for that version, and move the world afterwards.
3. Run `/storynpcs import customnpcs`. Nothing is changed yet. It shows how much can
   come over and what cannot.
4. Run `/storynpcs import customnpcs apply`.
5. Go and look. Every NPC that stood in the world stands there again, in all dimensions; it
   appears when somebody comes near. NPCs that only existed as clones wait for you:
   `/storynpcs npc spawn cnpc:<name>` puts one where you stand. All names: `/storynpcs npc list`.
6. Remove CustomNPCs. Until then its own NPCs stand beside the new ones.
7. Start the world without it and run `/storynpcs import customnpcs apply` once more. Now the
   placed blocks come over: mailboxes, benches, borders and all others stand where they stood.
   If CustomNPCs was gone from the start, step 4 has done that already.

**CustomNPCs is gone already?** Minecraft throws away NPCs and blocks of a missing mod as soon as somebody
comes near them. StoryNPCs saves them first when the world starts, and tells operators when they
join. So install StoryNPCs before anybody plays in the world without CustomNPCs. What was
thrown away before that can only come from a backup of the world.

The files of CustomNPCs are only read, never changed. The full list of what did and did
not come over is in `world/storynpcs/import-reports/customnpcs.txt`.

To import from another world or a download, put its `customnpcs` folder at
`world/storynpcs/import/<any name>/` and use that name in the command. For the NPCs that stand in
that world, put a copy of its folder `entities` in there too, and for its blocks the folder `region`.
They take the same places in your world.

| From CustomNPCs | Becomes |
|---|---|
| NPCs in the world and clones | NPCs `cnpc:<name>`: looks, size, stats, melee and ranged fighting, movement and paths, items, drops, lines, visibility rules |
| Roles and jobs | Shop (also linked markets), companion for hire and bank with their prices in any item, mail, healer with all effects, guard with its list of mobs, item giver with all items and conditions, spawner, farmer, chunk loader. The report names what differs |
| Dialogs | Conversations `cnpc:dialog_<number>`, with their conditions, commands, quests and faction points. Dialogs that only follow another one become lines of the same conversation |
| Quests | `cnpc:quest_<number>`, with tasks, rewards, follow-up quest and who to hand it in to |
| Factions | `cnpc:faction_<number>`, with starting points, limits and enemies |
| Transport locations | Places `cnpc:place_<number>`, with who may use them |
| Recipes | Recipes of the carpentry bench or the normal crafting table, with named and enchanted items |
| Scenes | `cnpc:scene_<name>`. Start one with `/storynpcs scene start cnpc:scene_<name>`; `/noppes scene start` in conversations and scripts is changed to that |
| Scripts of NPCs | `cnpc:script_<name>_<letters>`, unchanged. See [Scripting](SCRIPTING.md#7-coming-from-customnpcs) for what they can do here |
| Mailboxes, carpentry benches | [Mailbox and Carpentry Bench](BLOCKS.md), facing the same way. The three mailboxes become one kind |
| Borders, redstone blocks | Border and Player Detector, with height, message, distances and conditions |
| Location blocks | Quest Location with the same name and range. Quests to find a place use them |
| Schematic copier, builder block, files in `schematics/` | Building Copier, Building Site and buildings in `config/storynpcs/schematics/`. A builder block that waited for a player still does |
| Scripted blocks and doors | Scripted Block and Story Door with their looks and scripts |
| Players | Finished and running quests, faction points, dialogs they have read, places they have found, letters |
| Banks and items in letters | The items lie in the StoryNPCs bank of the player |
| What scripts have saved | Kept, for NPCs in the world, players and the world |

Some things stay behind, and the import names each of them with the NPC it belongs to:

- Skins that ship with CustomNPCs belong to that mod: without it those NPCs wear the default skin
  until you pick another. Skins from links, player names and resource packs come over.
- Scripts for players, items and the whole world, and scripts that use Java classes.
- Texts, sizes and turns of scripted blocks, those that look like an item, and climbing on them.
- In scenes: throwing things, crying and falling dead.

**Keeping the skins of CustomNPCs.** Make a resource pack from your own copy of the mod:

1. Open the CustomNPCs `.jar` with a program for zip files and copy the folder
   `assets/customnpcs/textures` into a new folder, so that it holds
   `assets/customnpcs/textures/entity/...`.
2. Put a text file `pack.mcmeta` next to `assets`:
   `{"pack": {"description": "CustomNPCs skins", "min_format": 84, "max_format": 84}}`
3. Move the folder into `resourcepacks` and switch it on under Options, Resource Packs.
   Every player needs the pack. The pictures are licensed CC BY-NC: name CustomNPCs as the
   source if you share it, and do not sell it.

**Commands.** Dialogs and quests of CustomNPCs can run commands. They are copied as they are,
and Minecraft has changed some since 1.21.1: game rules have new names
(`doDaylightCycle` is `advance_time`) and `minecraft:chain` is `minecraft:iron_chain`. The
import names each command that no longer works, so that you can change it in the editor.

Running the import again leaves everything that is already here alone: no NPC or block stands there twice
and no bank is filled twice. Where somebody has built since, no block is placed. To overwrite definitions,
use `/storynpcs import customnpcs replace apply`.

## Accepted inputs

| Input | Accepted? | Notes |
|---|---|---|
| StoryNPCs YAML definitions (schemaVersion 1) | yes | primary authoring format |
| AI patch plans (`storynpcs/patches/*.yaml`) | yes | `/storynpcs author validate|apply <name>` — canonical apply with rollback; see `examples/guard_patchplan.yaml` |
| `scripts:` hook lists on NPC definitions | yes | JavaScript, see [SCRIPTING.md](SCRIPTING.md), which also names the CustomNPCs calls and what replaces them |
| Legacy string-array `inventory:` | yes | migrates onto visible drop slots at 100% chance |
| `repeatType: ONCE` | yes | loads as `NORMAL` |
| CustomNPCs world folder: `clones/`, `dialogs/`, `quests/`, `markets/`, `playerdata/`, `scripts/`, `factions.dat`, `bank.dat`, `transport.dat`, `recipes.dat` | yes | see above; read by `com.storynpcs.migration.cnpc` |
| CustomNPCs NPCs in the `entities` folders of the world, blocks in the `region` folders | yes | see above |
| CustomNPCs `schematics/` | yes | `.schem` and `.schematic` files are copied, none is overwritten |
| CustomNPCs linked NPCs | no | left alone |

## Package import — `/storynpcs import`

Drop a package under `<world>/storynpcs/import/<name>/` with family-keyed
subdirectories (`npcs/`, `dialogues/`, `quests/`, `factions/`, `templates/`, `transports/`,
`recipes/`, `scenes/`, `scripts/`),
then run `/storynpcs import <name> [policy] [apply]` (op level 2).

- **Dry-run by default**: `import <name>` and `import <name> <policy>` plan
  and report without a single write; appending `apply` executes for real.
  The rest of this section is about StoryNPCs' own YAML packages.
- **Conflict policy is explicit**: `skip` (default) keeps existing
  definitions; `fail` aborts before any write; `replace` overwrites with a
  rollback snapshot; `rename` assigns a free `__importN` id.
- **Field-level report**: every document lists per-field outcomes
  (`DIRECT`/`MIGRATED`/`UNSUPPORTED`/`ENVELOPE`) linked to a `P0-1` evidence
  ref — `UNKNOWN` fields quarantine the whole document rather than dropping
  data silently.
- **Scripts/assets**: referenced `scripts`, textures, skin URLs, and model
  presets surface as `res[...]` rows per document, including quarantined ones.
- **Rollback**: a mid-apply failure deletes what this run added and restores
  pre-replace snapshots; the report prints `rollback=RESTORED` or
  `ROLLBACK_INCOMPLETE`.
- All writes route through the canonical service saves — the same validation,
  revisioning, and atomic persistence as in-game authoring.

## Unsupported / explicit gaps

- LinkedData class — no equivalent; transform rules cover the use case.
- Patch-plan apply scope is npc/dialogue/quest/faction; other families reject `PATCH_APPLY_SCOPE` (use their canonical commands).

## Repeat modes

Target modes `normal, repeatable, daily, weekly, reset, instant` all supported.
DAILY/WEEKLY use the explicit `RepeatSchedule` policy (UTC, day-start 00:00, Monday week start)
unless the server config overrides.

## Errors you will see

`DIALOGUE_UNREACHABLE_NODE`, `DIALOGUE_DANGLING_EDGE`, `QUEST_MISSING_PREREQUISITE`,
`QUEST_DEPENDENCY_CYCLE`, `RECIPE_BAD_SLOT`, `SCENE_OVER_BUDGET`,
`TEMPLATE_UNKNOWN_FIELD`, `PATCH_STALE_BASE` — each names the file/field it came from.

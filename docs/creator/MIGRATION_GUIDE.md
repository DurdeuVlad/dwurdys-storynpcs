# Migration guide: from CustomNPCs to StoryNPCs

Status: `CURRENT`: states only what is verified by the test suite.

## Moving from CustomNPCs

You need operator rights (level 2) and StoryNPCs 1.3.0 or newer.

1. **Save the NPCs you want as clones in CustomNPCs**, with its cloner tool. Only
   clones are files the import can read; an NPC that merely stands in the world is not
   brought over.
2. Install StoryNPCs in the same world. CustomNPCs can stay installed or be gone
   already. If you still have it, import first and remove it afterwards: items that
   belong to CustomNPCs can only be read while it is there.
3. Run `/storynpcs import customnpcs`. Nothing is changed yet. It shows how much can
   come over and what cannot.
4. Run `/storynpcs import customnpcs apply`.
5. Place the NPCs: `/storynpcs npc spawn cnpc:<name>` puts one where you stand. All names: `/storynpcs npc list`.

The files of CustomNPCs are only read, never changed. The full list of what did and did
not come over is in `world/storynpcs/import-reports/customnpcs.txt`.

To import from another world or a download, put its `customnpcs` folder at
`world/storynpcs/import/<any name>/` and use that name in the command.

| From CustomNPCs | Becomes |
|---|---|
| Clones | NPCs `cnpc:<name>`: looks, size, stats, melee and ranged fighting, movement and paths, items, drops, lines, visibility rules |
| Roles and jobs | Shop (also linked markets), companion for hire, bank, mail, healer, bard, guard and more; the report says what an own job of CustomNPCs loses |
| Dialogs | Conversations `cnpc:dialog_<number>`, with their conditions, commands, quests and faction points. Dialogs that only follow another one become lines of the same conversation |
| Quests | `cnpc:quest_<number>`, with tasks, rewards, follow-up quest and who to hand it in to |
| Factions | `cnpc:faction_<number>`, with starting points, limits and enemies |

What stays behind: scripts, scenes, transport locations, recipes, what players already
did (quests, faction points) and what they keep in banks. Skins that ship with
CustomNPCs belong to that mod: without it those NPCs wear the default skin until you
pick another. Skins from links, player names and resource packs come over.

**Commands.** Dialogs and quests of CustomNPCs can run commands. They are copied as they
are. Minecraft 1.20.5 changed how a command names item data (`iron_axe{Damage:3}` is
`iron_axe[damage=3]`) and gave some items new names (`scute` is `turtle_scute`). The import
names each command that no longer works, also those of a mod that is missing, so that you
can change it in the editor.

Running the import again leaves everything that is already here alone. To overwrite it,
use `/storynpcs import customnpcs replace apply`.

## Accepted inputs

| Input | Accepted? | Notes |
|---|---|---|
| StoryNPCs YAML definitions (schemaVersion 1) | yes | primary authoring format |
| AI patch plans (`storynpcs/patches/*.yaml`) | yes | `/storynpcs author validate|apply <name>` — canonical apply with rollback; see `examples/guard_patchplan.yaml` |
| `scripts:` hook lists on NPC definitions | yes | JavaScript, see [SCRIPTING.md](SCRIPTING.md), which also names the CustomNPCs calls and what replaces them |
| Legacy string-array `inventory:` | yes | migrates onto visible drop slots at 100% chance |
| `repeatType: ONCE` | yes | loads as `NORMAL` |
| CustomNPCs world folder: `clones/`, `dialogs/`, `quests/`, `markets/`, `factions.dat`, `bank.dat` | yes | see above; read by `com.storynpcs.migration.cnpc` |
| CustomNPCs player data, `transport.dat`, `recipes.dat`, linked NPCs, scripts | no | left alone |

## Package import — `/storynpcs import`

Drop a package under `<world>/storynpcs/import/<name>/` with family-keyed
subdirectories (`npcs/`, `dialogues/`, `quests/`, `factions/`, `templates/`),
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

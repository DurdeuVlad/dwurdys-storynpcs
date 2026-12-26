# Quickstart — author a multi-role NPC in 5 minutes

Status: `CURRENT` — every snippet below matches a file in `examples/` that CI
parses through the production YAML loader (`CreatorDocsExamplesTest`).

## 1. The definition files

Authoring is YAML-first. Each definition is one YAML document with a
`schemaVersion: 1` envelope and a namespaced `id`. Drop files into the world's
`storynpcs/definitions/<family>/` folder:

| Family folder | Document |
|---|---|
| `npcs/` | `NpcDefinition` — display, stats, ai, inventory, roles |
| `dialogues/` | `DialogueGraph` — nodes + option edges |
| `quests/` | `Quest` — objectives, rewards, repeat policy |
| `factions/` | `Faction` — standings and relationships |

## 2. A multi-role NPC

`examples/merchant_guard.yaml` is a complete working definition: a gate guard
who also runs a trader market. It wires together:

- `display` — name, title, model, skin source.
- `stats` — health, attack damage, melee timing, XP reward.
- `ai` — `tacticalStance: GUARD`, `defendAllies`, movement policy.
- `inventory` — equipped weapon plus a drop table (`lootMode: NORMAL`).
- `trader` — `marketName`, `restockIntervalTicks`, and `listings` with up to
  two price items (`priceItemId` + `secondaryPriceItemId`), `maxUses`, `page`.
- `factionId` + `dialogueId` — cross-references into the other families.

One NPC = one file. No Java required.

## 3. Its dialogue

`examples/guard_dialogue.yaml` shows the directed-graph format:

- `entryNodeId` picks the first node; `nodes:` is a map keyed by node id.
- Each node's `options:` are edges with `text` + `targetNodeId`.
- Edges may carry `conditions` (e.g. `FACTION_POINTS >= 100` gates a branch)
  and `actions` (`START_QUEST`, `ADJUST_FACTION`, `CLOSE_DIALOGUE`, ...).
- Cycles are legal (loops produce validation warnings, not errors); dangling
  `targetNodeId` and unreachable nodes are hard errors.

## 4. Its quest

`examples/shopkeeper_quest.yaml` is a `repeatType: DAILY` quest with a
`COLLECT_ITEM` + `KILL_ENTITY` objective mix and `EXPERIENCE` / `ITEM` /
`FACTION_POINTS` rewards. Repeat modes: `normal`, `repeatable`, `daily`,
`weekly`, `reset`, `instant` (`ONCE` loads as `NORMAL`).

To take the gathered items from the player on hand-in, put `consume: true` on
the `COLLECT_ITEM` objective and end with a `TALK_TO_NPC` objective. A target
that starts with `#` is an item tag, such as `#minecraft:logs`. The starter file
`definitions/quests/firewood.yaml` is a complete delivery quest.

## 5. Marks, services and companions

The starter files in your world's `definitions/` folder show each of these in a
working NPC.

**A quest mark that follows the player** (`npcs/guard_captain.yaml`):

```yaml
mark:
  type: 1
  color: 16776960
  text: "!"
  quest: "storynpcs:bounty_goblins"
```

With `quest` set, a player sees the mark only while they can start that quest.
An NPC that a player's running quest sends them to shows a yellow `?` to that
player instead. In game:
`/storynpcs npc set marks <npc> <color> [quest_id]`.

**A shop, bank or travel desk inside a conversation**
(`dialogues/merchant_dialogue.yaml`): a dialogue option with this action opens
the service of the NPC the player is talking to.

```yaml
actions:
  - type: "OPEN_ROLE"
    target: "TRADER" # BANKER, TRANSPORTER, COMPANION, ITEM_GIVER, POSTMAN or AUTO
```

**Lines and sounds** (`voice`). One line per moment is picked at random and
shown in a bubble over the head. `@player` and `@npc` become the names. Moments:
`interact`, `idle`, `attack`, `kill`, `death`. Sounds: `idle`, `attack`, `hurt`,
`death`, `step`.

```yaml
voice:
  lines:
    interact:
      - "Hello @player, I am @npc."
    idle:
      - "Lovely weather today."
  sounds:
    hurt: "minecraft:entity.villager.hurt"
  idleSeconds: 30   # about this long between two idle lines, 5 to 3600
  range: 16         # how far the lines are heard, in blocks, up to 64
  showInChat: false # true also writes the lines to chat
  pitch: 1.0
```

**An NPC for some players only** (`availability`). All conditions must hold.
`HIDE` makes the NPC not exist for everyone else. `REFUSE` shows it, but it
only answers with `refusal`.

```yaml
availability:
  otherwise: "HIDE"
  conditions:
    - type: "QUEST_STATUS"
      target: "storynpcs:firewood"
      operator: "=="
      value: "COMPLETED"
```

**A companion for hire** (`npcs/mercenary.yaml`): `wageAmount` emeralds are due
on hiring and then every `wageIntervalTicks` (24000 is one day).

**Skins** in `display`: set one of `skinTexture` (a texture from the mod or a
resource pack), `skinPlayer` (a Minecraft player's name) or `skinUrl` (an image
on the web). Players can turn off web skins in their own config.

**Mobs** in `display`: `modelId` makes the NPC look like any living mob, also one of a mod.
`mobData` is what `/summon` takes for that mob, `mobTexture` paints it with another texture.
Without `modelId` the NPC is a human, and `bodyScale` gives head, body, arms and legs a
`[width, length, depth]` of their own, from 0.1 to 4.

```yaml
display:                       # a red sheep
  name: "Dolly"
  modelId: "minecraft:sheep"
  mobData: "{Color:14}"
```

```yaml
display:                       # a dwarf
  name: "Borin"
  bodyScale:
    head: [1.3, 1.2, 1.3]
    body: [1.3, 0.8, 1.3]
    legs: [1.1, 0.5, 1.1]
```

## 6. Load & verify

Reload picks up changed files; invalid files are rejected with
file/line/field diagnostics (e.g. `YAML_MAPPING_ERROR`,
`SCHEMA_FAMILY_UNSUPPORTED`, `DIALOGUE_DANGLING_EDGE`) and never partially
applied. Legacy `inventory:` string arrays still load — see
`MIGRATION_GUIDE.md` for accepted inputs and known gaps.

## 7. The authoring hub & AI patch plans

- `/storynpcs hub` (op level 2) opens the unified authoring hub — a
  searchable, paginated panel list that routes to every domain's editor
  surface or its documented YAML/command path. Identity, display, AI, combat
  scalars, equipment, drops, dialogue, quest, and faction are fully
  GUI/command-driven; jobs, scripts, and templates name their YAML families.
- AI patch plans live at `storynpcs/patches/*.yaml` —
  `/storynpcs author validate <name>` dry-runs without writing;
  `/storynpcs author apply <name>` applies through the canonical boundary
  and rolls back on failure. See `examples/guard_patchplan.yaml`.

## Evidence & traceability

Parity status per issue lives in `docs/parity/` (`*-PROGRESS.md`,
`*-CLOSEOUT.md`) — cite those, not this page, for claim verification.

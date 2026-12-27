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
| `regions/` | `Region`: named areas with levels, music and rules, see [regions](REGIONS.md) |
| `boards/` | `QuestBoard`: new tasks for each player every day, see [quest boards](BOARDS.md) |
| `dungeons/` | `Dungeon`: a copy for every party, see [party dungeons](DUNGEONS.md) |
| `checks/` | `SkillCheck`: what players can be good at in a conversation, see [skill checks](CHECKS.md) |
| `events/` | `WorldEvent`: raids, caravans and holidays, see [world events](EVENTS.md) |
| `animations/` | `NpcAnimation`: poses an NPC moves through |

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
`weekly`, `reset`, `instant` (`ONCE` loads as `NORMAL`). All steps and rewards are
in the [quest guide](QUESTS.md).

To take the gathered items from the player on hand-in, put `consume: true` on
the `COLLECT_ITEM` objective and end with a `TALK_TO_NPC` objective. A target
that starts with `#` is an item tag, such as `#minecraft:logs`. The starter file
`definitions/quests/firewood.yaml` is a complete delivery quest.

### Showing players the way

Under each open step, the quest tracker shows an arrow and a distance. You do nothing for it:

| Step | The arrow leads to |
| --- | --- |
| `TALK_TO_NPC`, or `KILL_ENTITY` with an NPC | the nearest of these NPCs, or their spawner |
| `VISIT_LOCATION` with a travel place, `x,y,z` or `place:<name>` | that place |
| Gathering items, killing mobs, finding a biome or structure | nowhere, unless you set `guide` |

A step after a `TALK_TO_NPC` step gets its arrow once that talk is done, so the arrow never sends
players to the end of the story first.

`guide` on an objective sends the arrow where you want:

```yaml
objectives:
  - id: "iron"
    type: "COLLECT_ITEM"
    target: "minecraft:raw_iron"
    requiredCount: 3
    guide: "place:Old Mine"
```

It takes a travel place id, `x,y,z`, `place:` with the name of a Quest Location block, `npc:` with an
NPC id such as `npc:storynpcs:merchant`, or `none` when players should search on their own. In the
quest editor it is the field "Arrow leads to" of a step; turn on **All** to see it.

The journal (K) lists every quest that a player can start now, every boss and every travel place:

- A quest is listed when an NPC in the world would give it to this player now, in a conversation or
  with a quest mark. The conditions of the conversation count.
- A boss is an NPC with a boss bar (`bossBarMode` 1 or 2 in `display`).
- To keep a surprise, set `secret: true` in the quest, or `secretBoss: true` in the `display` of the NPC.

Server owners choose how much help players get, with the settings that start with `guide.`. For example,
`/storynpcs config set guide.arrows false` turns the arrows off at once. All of them are listed in
[settings](../CONFIGURATION.md#all-settings).

The mod learns where an NPC or a Quest Location block is when its part of the world is loaded for the
first time. In a world from an older version, that is when somebody goes there again.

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
    target: "TRADER" # BANKER, TRANSPORTER, COMPANION, ITEM_GIVER, POSTMAN, TRAINER, BLACKSMITH, AUCTIONEER or AUTO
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

**A companion for hire** (`npcs/mercenary.yaml`): the wage is due on hiring and
then every `wageIntervalTicks` (24000 is one day).

**Prices in any item.** Emeralds are the default. An item is written as one text:
its id, followed by its data in `{ }` when only the item with exactly that name,
enchantment and so on should count. In the editor, the button **Held** takes the
item from your hand and writes this text for you.

```yaml
companion:
  wageAmount: 5
  wageItem: "minecraft:gold_ingot"
transporter:
  feeOverride: 4                  # -1 uses the fee and feeItem of each place
  feeItem: "minecraft:copper_ingot"
banker:
  tabUpgradeCost: 3
  tabUpgradeItem: 'minecraft:paper{display:{Name:"{\"text\":\"Guild token\"}"}}'
postman:
  feePerMessage: 2                # per letter that a player sends here
  feeItem: "minecraft:gold_nugget"
```

A place in `transports/` can have its own `feeItem` beside its `fee`.

**One shop for several NPCs.** All of them sell the same offers from one stock:

```yaml
trader:
  sameShopAs: "storynpcs:merchant"
```

**An NPC that gives items.** `giftMode` is `ALL`, `RANDOM` (one of them) or
`MISSING` (only what the player does not carry, such as a lost starter tool).
`giftRepeat` is `TIMER` (again after `interactionCooldownTicks`), `ONCE` or
`DAILY`. Once and daily are saved with the player and go by the NPC's id, so a
second copy of the NPC does not give twice. `/storynpcs npc gift reset <npc_id>
[player]` lets a player have it again.

```yaml
job:
  type: "ITEM_GIVER"
  gifts:
    - itemId: "minecraft:bread"
      count: 3
    - itemId: "minecraft:iron_sword"
      count: 1
  giftMode: "ALL"
  giftRepeat: "DAILY"
  giftConditions:                 # the same conditions as in availability
    - type: "QUEST_STATUS"
      target: "storynpcs:firewood"
      operator: "=="
      value: "COMPLETED"
```

**A healer that also gives effects.** `healWho` is `PLAYERS`, `FRIENDS`,
`ENEMIES` or `EVERYONE`. Friends and enemies follow from the NPC's faction, and
monsters are always enemies. Enemies are never healed, so give them a harmful
effect. `amplifier: 0` is level I.

```yaml
job:
  type: "HEALER"
  healWho: "FRIENDS"
  healAmount: 2.0
  healEffects:
    - effect: "minecraft:regeneration"
      amplifier: 0
  healEffectTicks: 200
```

**A guard that picks its fights.** `guardAgainst` is `MONSTERS`,
`MONSTERS_AND_ANIMALS` or `LISTED` (only `guardAlso`). `guardSpares` always wins.
Tamed animals and monsters called by the guard's own faction are left alone.

```yaml
job:
  type: "GUARD"
  guardAlso: ["minecraft:wolf"]
  guardSpares: ["minecraft:creeper"]
```

**A boss that calls for help.** It calls NPCs and mobs in turn (`IN_TURN`) or by
chance (`RANDOM`), only while it fights, and they go for its enemy. With
`spawnsLeave` they disappear 5 seconds after the fight or when the boss falls.

```yaml
job:
  type: "SPAWNER"
  spawns: ["storynpcs:goblin_raider"]
  spawnMobs: ["minecraft:skeleton", "minecraft:wolf"]
  spawnOrder: "IN_TURN"
  spawnWhen: "FIGHTING"           # or ALWAYS
  spawnsLeave: true
  maxSpawnedAlive: 6
```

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

## 6. Animations

Make them in the game: `/storynpcs animation` opens the gallery, and **New** opens the
animator. An animation is a row of poses, and the game fills in the movement between
them. One made there is saved as a file like this one, `animations/hail_a_cart.yaml`:

```yaml
schemaVersion: 1
id: "storynpcs:hail_a_cart"
name: "Hail a cart"
playback: "repeat"      # repeat, once, or stay in the last pose
poses:
  - ticks: 10           # time to get into this pose, 20 are one second
    hold: 5             # and to stay in it
    pace: "smooth"      # smooth, steady, speed_up, slow_down or jump
    parts:              # head, body, right_arm, left_arm, right_leg, left_leg, whole
      right_arm: [-170, 0, -12]   # degrees: forward and back, around, to the side
  - ticks: 10
    parts:
      right_arm: [-150, 0, 20]
    move: [0, 1, 0]     # pixels the figure moves: to its left, up, forward
```

- For an arm or a leg a negative first number lifts it forward. For the head and the body
  a positive one leans forward.
- A part that no pose names moves as usual, so an NPC can wave while its legs walk.

An NPC plays animations by itself when its `display` names them:

```yaml
display:
  animations:
    standing: "storynpcs:hail_a_cart"
    talking: "storynpcs:think"    # also walking, attacking and working
```

These come with the mod: `wave`, `bow`, `yes`, `no`, `point`, `cheer`, `clap`, `hug`,
`dance`, `hammer`, `sweep`, `stir`, `drink`, `look_around`, `think`, `cry`, `aim`,
`sit_on_ground`, `lie_down`, `crawl`, `somersault`, and for bosses `slam_ready`, `slam`, `roar_ready`, `roar`,
`charge_ready`, `charge`, `call_down` and `guard_up`, all with `storynpcs:` in front.
A file with the same id replaces one of them.

- In a conversation, an answer can have the action `PLAY_ANIMATION` with the id as `target`.
- The job `PUPPET` plays the animation in `scriptId` again and again.
- `/storynpcs animation play <npc_id> <animation>` and `/storynpcs animation stop <npc_id>`
  work from the console and from command blocks. What a command started ends when the
  server restarts or the NPC is unloaded. For something lasting, use `standing`.
- Animations need the human body. Mobs move in their own way and ignore them.

## 7. Load & verify

Reload picks up changed files; invalid files are rejected with
file/line/field diagnostics (e.g. `YAML_MAPPING_ERROR`,
`SCHEMA_FAMILY_UNSUPPORTED`, `DIALOGUE_DANGLING_EDGE`) and never partially
applied. Legacy `inventory:` string arrays still load — see
`MIGRATION_GUIDE.md` for accepted inputs and known gaps.

## 8. The authoring hub & AI patch plans

- `/storynpcs hub` (op level 2 or a [permission](../CONFIGURATION.md#permissions)) opens the unified authoring hub — a
  searchable, paginated panel list that routes to every domain's editor
  surface or its documented YAML/command path. Identity, display, AI, combat
  scalars, equipment, drops, dialogue, quest, and faction are fully
  GUI/command-driven; jobs, scripts, and templates name their YAML families.
- AI patch plans live at `storynpcs/patches/*.yaml` —
  `/storynpcs author validate <name>` dry-runs without writing;
  `/storynpcs author apply <name>` applies through the canonical boundary
  and rolls back on failure. See `examples/guard_patchplan.yaml`.

## 8. Scripts

A script makes an NPC talk, walk, fight and run commands. Read `SCRIPTING.md`, and start
from `examples/guide_script.yaml` with `examples/guide_npc.yaml`.

## Evidence & traceability

Parity status per issue lives in `docs/parity/` (`*-PROGRESS.md`,
`*-CLOSEOUT.md`) — cite those, not this page, for claim verification.

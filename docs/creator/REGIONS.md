# Regions: named parts of the world

A region has a name that players see when they come in. It can also have levels for its NPCs, music, a reward for finding it, a level that players need to enter, and rules, such as no building and no fights between players.

A region is not a [zone](ZONES.md): a zone is a village saved as a file.

- [Make a region](#make-a-region)
- [Regions inside regions](#regions-inside-regions)
- [Rules](#rules)
- [Who may enter](#who-may-enter)
- [Use regions elsewhere](#use-regions-elsewhere)
- [The file](#the-file)
- [Commands](#commands)
- [Good to know](#good-to-know)

You need operator level 2, or the permission `storynpcs.regions`.

## Make a region

1. Type `/storynpcs region wand`, or take the Region Wand from the creative tab of StoryNPCs.
2. Click one corner of the area and then the opposite one. White lines show what you marked.
3. Click **New region** in the chat, write a name and save.

The area reaches from the bottom to the top of the world. For one floor of a tower or a cave, click **Only between the corners** first. For a region that is not a rectangle, mark another area that touches it and click **Add to ...**.

While you hold the wand, you see the lines of all regions around you. Regions are also in `/storynpcs hub`, under **Regions**.

## Regions inside regions

Regions can overlap. Where they do, the smaller one decides: a village inside a forest shows its own name and has its own levels and rules. What the village does not mention, it takes from the forest around it. When a larger region should decide, give it a higher **Priority** (turn on **All** in the editor).

## Rules

Each rule can be forbidden, allowed, or as elsewhere.

| Rule | What it is about |
|---|---|
| `BUILD` | placing and breaking blocks, buckets, item frames, paintings, armor stands, signs, trampling fields |
| `CONTAINERS` | chests, barrels, furnaces, and everything else that holds items, also from other mods and on carts and boats |
| `USE` | doors, gates, buttons, levers, beds, and other blocks that react to a click. Blocks of StoryNPCs always work |
| `PVP` | players who hurt players, also with pets, companions, arrows and potions. It is forbidden when either of the two stands in the region |
| `EXPLOSIONS` | explosions that break blocks |
| `MOB_GRIEFING` | mobs that change blocks, such as endermen. NPCs with a job still work |
| `MONSTERS` | monsters that appear by themselves. NPCs and spawners still work |

"Allowed" is for a region inside another one that forbids it. It never allows more than the server does elsewhere.

Rules do not count for players with the permission `storynpcs.regions`, which operators have. Only `PVP` counts for everybody, because it protects the others. To try your rules out yourself, type `/storynpcs region bypass off`.

Not covered: pistons, dispensers, flowing water and fire from outside the region, and machines of other mods. A server that needs protection against griefers in every detail should use a protection mod as well; both work side by side.

## Who may enter

**Have level** and conditions decide who may come in: a level, a finished quest, an item, a faction. Others are sent back to where they were and read why. Someone who is already inside, joins inside or respawns inside may stay.

## Use regions elsewhere

- **Levels of NPCs.** Set **Level from** to **Its region**, see [Levels](LEVELS.md).
- **Wild NPCs** can appear only in one region.
- **Quests.** A step that asks for a place takes `region:storynpcs:dark_wood`. The arrow of the quest leads to the nearest area.
- **Conditions.** `REGION` asks whether the player is there now, `REGION_FOUND` whether they have ever been there:

```yaml
conditions:
  - {type: REGION_FOUND, target: "storynpcs:dark_wood", operator: "=="}
```

- **Zones.** Regions that lie completely inside a village that you save as a zone go with it.
- **Other mods** can listen to `RegionEvent` in the API.

## The file

Regions are files in `world/storynpcs/definitions/regions/`. Only `id`, `name` and a place are needed.

```yaml
id: storynpcs:dark_wood
schemaVersion: 1
name: Dark Wood
subtitle: Do not leave the path
color: 8900346
dimension: minecraft:overworld
areas:
  - {x1: 100, y1: -2032, z1: 100, x2: 300, y2: 2031, z2: 260}   # from bottom to top
  - {x1: 300, y1: 60, z1: 100, x2: 340, y2: 90, z2: 140}
minLevel: 10
maxLevel: 15
music: minecraft:music.overworld.deep_dark
foundXp: 50
enterLevel: 5
rules:
  BUILD: DENY
  EXPLOSIONS: DENY
```

| Field | Default | |
|---|---|---|
| `areas` | | boxes with two opposite corners, up to 64. The height from -2032 to 2031 is from bottom to top in every world |
| `wholeDimension` | `false` | the whole dimension, such as levels 40 to 60 for all of the Nether. Then no areas are needed |
| `priority` | `0` | the higher one decides where regions overlap |
| `minLevel`, `maxLevel` | `0` | the levels of NPCs. 0 is none |
| `showName` | `true` | whether the name appears on the screen |
| `enterMessage`, `leaveMessage` | | text in the chat |
| `enterSound`, `music` | | ids of sounds, also from a resource pack |
| `discoverable`, `foundXp` | `true`, `0` | whether players find it, and the experience for it |
| `enterLevel`, `enterConditions`, `closedMessage` | | who may enter, and what the others read |
| `enabled` | `true` | |

## Commands

| Command | What it does |
|---|---|
| `/storynpcs region list` | all regions |
| `/storynpcs region here` | the regions where you stand, and what they forbid |
| `/storynpcs region info <region>` | one region |
| `/storynpcs region wand` | gives you the wand |
| `/storynpcs region new` | opens the editor for a new region with what you marked |
| `/storynpcs region create <corner> <corner> <name>` | makes one without the editor, also from the console |
| `/storynpcs region edit <region>` | opens the editor |
| `/storynpcs region tp <region>` | takes you there |
| `/storynpcs region delete <region>` | deletes it |
| `/storynpcs region area <region> add [<corner> <corner>]` | adds an area, without corners the one you marked |
| `/storynpcs region area <region> remove <number>` | takes one away; `info` shows the numbers |
| `/storynpcs region set <region> <field> [<value>]` | changes a field of the file, or empties it |
| `/storynpcs region rule <region> <rule> allow\|deny\|default` | changes a rule |
| `/storynpcs region forget <player> [<region>]` | lets a player find regions again |
| `/storynpcs region bypass on\|off` | whether limits and rules do not count for you |

## Good to know

- A player who walks in and out sees the name again after 60 seconds. `regions.announceAgainSeconds` changes that.
- The section `regions` of the [settings](../CONFIGURATION.md) turns names, music, finding, limits and rules on and off for the whole server.
- Each player can turn off the names and the music for themselves, in the settings of the mod.

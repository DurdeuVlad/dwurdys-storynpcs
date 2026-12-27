# Levels: how strong NPCs are, and for whom

An NPC can have a level and a rank. Its health, damage and experience grow with the level, players see the level beside its name, and loot can depend on it. An NPC without a level stays exactly as its file says, so nothing in an existing world changes until you give one a level.

- [Give an NPC a level](#give-an-npc-a-level)
- [Where the level comes from](#where-the-level-comes-from)
- [How much stronger a level makes it](#how-much-stronger-a-level-makes-it)
- [Loot by level](#loot-by-level)
- [The level of a player](#the-level-of-a-player)
- [Ask for a level](#ask-for-a-level)
- [Commands](#commands)

## Give an NPC a level

Click the NPC with the NPC Wand, open **Fight** and turn on **Has a level**. Or type `/storynpcs level npc storynpcs:wolf 3 5 elite`. Or write it into the file:

```yaml
level:
  from: RANGE        # RANGE, REGION, PLAYERS or CALLER
  min: 3
  max: 5
  rank: ELITE        # NORMAL, ELITE or BOSS
  statsFor: 1        # the level that the health and damage in this file are meant for
```

Each NPC of this kind gets one level from 3 to 5 and keeps it. One that is defeated and comes back gets a new one.

`statsFor` is 1 when you leave it out: write the health and damage of a level 1 NPC, and the level does the rest. If you have a finished level 20 bandit, write `statsFor: 20`, and level 20 has exactly your numbers. With `statsFor: 0` the numbers count at every level, and the level only shows how strong you say it is.

## Where the level comes from

| `from` | The level is |
|---|---|
| `RANGE` | one from `min` to `max` |
| `REGION` | one from the levels of the [region](REGIONS.md) where the NPC lives. Where no region has levels, one from `min` to `max` |
| `PLAYERS` | that of the nearest player within 64 blocks together with their party nearby, plus `abovePlayers`, but always from `min` to `max` |
| `CALLER` | that of the NPC that called it, for the helpers of a summoner |

An NPC does not change its level in the middle of a fight.

## How much stronger a level makes it

One table in `config/storynpcs-server.toml` counts for all NPCs. With the defaults, compared with level 1:

| | each level adds | elite | boss |
|---|---|---|---|
| Health | 10 percent | x 2 | x 4 |
| Damage | 5 percent | x 1.3 | x 1.5 |
| Experience | 10 percent | x 2 | x 5 |

So an elite with 20 health has 20 x 1.9 x 2 = 76 at level 10. `/storynpcs level table storynpcs:wolf` lists health, damage and experience of an NPC at its levels, to check your balance before players do. All numbers are in the section `levels` of the [settings](../CONFIGURATION.md) and can be changed while the server runs, such as with `/storynpcs config set levels.healthPerLevelPercent 15`.

`levels.fullXpLevelsBelow` stops strong players from hunting weak NPCs for experience. It is off by default.

## Loot by level

A drop can say at which levels of the NPC it falls. In the editor these rows are in **Items**, once the NPC has a level.

```yaml
inventory:
  drops:
    - item: {itemId: "minecraft:iron_ingot"}
      chancePercent: 50
      maxLevel: 9
    - item: {itemId: "minecraft:diamond"}
      chancePercent: 20
      minLevel: 10
```

## The level of a player

StoryNPCs has no classes and skills. It reads the level from where you say, in `levels.playerLevelFrom`:

| Setting | The level of a player is |
|---|---|
| `EARNED_XP` (default) | counted from all experience they ever got. Enchanting and dying cost no level. `levels.xpNeededPercent` makes it slower or faster |
| `XP_LEVEL` | the green number above the hotbar |
| `LIFEPATH` | their highest skill in [Lifepath](LIFEPATH.md), of all skills or of those in `levels.lifepathSkills`. Without Lifepath it is `EARNED_XP`, and Lifepath has no version for Minecraft 26.1.2 yet |
| `SCOREBOARD` | their score in the objective `levels.scoreboardObjective`, which commands and other mods can set |

As soon as one NPC or region has a level, players see the levels of NPCs in a color: red is far above them, orange above, yellow about the same, green below and gray far below. They get a message when they reach a new level, and the frames of their party show the level of each member.

## Ask for a level

Conversations, quests, travel places, regions and everything else with conditions can ask for the level: pick **Level** in the editor, or write

```yaml
conditions:
  - {type: LEVEL, target: PLAYER, operator: ">=", value: "10"}
```

`PLAYER_LEVEL` is still the green number above the hotbar.

## Commands

| Command | What it does | Permission |
|---|---|---|
| `/storynpcs level` | your level and what is missing until the next one | everybody |
| `/storynpcs level get <player>` | the level of another player | `storynpcs.players` |
| `/storynpcs level set <player> <level>` | gives a player a level. Not with `LIFEPATH`, whose levels belong to that mod | `storynpcs.players` |
| `/storynpcs level npc <npc> <min> [<max>] [normal\|elite\|boss]` | gives an NPC a level | `storynpcs.npcs` |
| `/storynpcs level npc <npc> region` | takes the level from the region where it lives | `storynpcs.npcs` |
| `/storynpcs level npc <npc> none` | takes the level away | `storynpcs.npcs` |
| `/storynpcs level table <npc>` | its health, damage and experience at its levels | `storynpcs.npcs` |

`levels.enabled` turns all of this off at once.

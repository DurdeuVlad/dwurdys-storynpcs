# Quests: every step and reward

A quest is a list of steps and a list of rewards. Make one in `/storynpcs quest gui`, or as a file in
`definitions/quests/`. The [quickstart](QUICKSTART.md#4-its-quest) shows how an NPC gives it.

- [Steps](#steps)
- [Only in one region](#only-in-one-region)
- [Against the clock](#against-the-clock)
- [Rewards](#rewards)
- [A chance, or a choice](#a-chance-or-a-choice)
- [Commands](#commands)
- [Good to know](#good-to-know)

You need operator level 2, or the permission `storynpcs.quests`. Rewards that run a command need `storynpcs.admin`.

## Steps

In the editor, click **+ add objective** and choose what the player must do.

| In the editor | `type` | `target` |
| --- | --- | --- |
| Defeat | `KILL_ENTITY` | an NPC, a mob, a tag such as `#minecraft:skeletons`, or `faction:<id>` |
| Collect items | `COLLECT_ITEM` | an item or a tag. With `consume: true` the items are taken |
| Make items | `CRAFT_ITEM` | an item, a tag, or `*` for any |
| Fish | `FISH_ITEM` | an item, a tag such as `#minecraft:fishes`, or `*` for any catch |
| Use a block | `USE_BLOCK` | a block, a tag such as `#minecraft:beds`, one block as `x,y,z`, or `*` |
| Visit a place | `VISIT_LOCATION` | a travel place, `region:<id>`, `x,y,z`, `biome:`, `structure:`, `dimension:` or `place:<name>` |
| Talk to an NPC | `TALK_TO_NPC` | an NPC |
| Counted by a dialogue | `CUSTOM` | any name. A conversation or script counts it |

- **Make items** counts everything that is crafted, smelted, or made at a workbench of another mod
  that tells the game about it. Buying from a villager does not count.
- **Use a block** counts right clicks. Of a kind of block, each block counts once, so "ring 3 bells" needs three bells.
  One block that you name by its place counts every time.
- With **This** beside a block, or **Here** beside a place, the editor takes what you look at or where you stand.

Steps that other mods bring are in the list too: [Lifepath](LIFEPATH.md), [Iron's Spells](IRONS_SPELLS.md) and
[Farmer's Delight](FARMERS_DELIGHT.md).

## Only in one region

Steps to defeat, make, fish and use can count in one [region](REGIONS.md) only:

```yaml
objectives:
  - id: "bandits"
    type: "KILL_ENTITY"
    target: "faction:storynpcs:bandits"
    requiredCount: 8
    region: "storynpcs:old_forest"
```

The player reads "Defeat bandits in Old Forest", and the arrow leads to the region until they are inside.

## Against the clock

Write a **Time limit** in the editor, such as `5:00` for five minutes, or `timeLimitSeconds: 300` in the file. The time
runs while the player is on the server and stops while they are away. The tracker shows what is left. When it is up, the
quest fails: the player gets nothing and can start it again from the beginning.

In a party, everyone has their own clock.

## Rewards

| In the editor | `type` | `target` | `amount` |
| --- | --- | --- | --- |
| Item | `ITEM` | an item | how many |
| Experience | `EXPERIENCE` | `xp` | points |
| Standing with a faction | `FACTION_POINTS` | a faction | points, also below 0 |
| Title | `TITLE` | a [title](TITLES.md) | |
| A command is run | `COMMAND` | the command without the slash; `%player%` is the player's name | |

Players are not told about commands. Give the command an **Own wording** (`description`), and they read that.

## A chance, or a choice

`chance` is in percent. Players read it before they start the quest.

Mark two or more rewards with `pick: true`, and the player gets one of them: the one they choose in a window.

```yaml
rewards:
  - type: "EXPERIENCE"      # everyone gets this
    target: "xp"
    amount: 50
  - type: "ITEM"            # one in four players gets this too
    target: "minecraft:diamond"
    amount: 1
    chance: 25
  - type: "ITEM"            # and one of these two, their choice
    target: "minecraft:iron_sword"
    amount: 1
    pick: true
  - type: "ITEM"
    target: "minecraft:bow"
    amount: 1
    pick: true
```

Both together work as well: luck decides first what is there to pick from. When it leaves only one, the player gets that
one without a window.

A player who closes the window loses nothing. The choice waits, also over a restart, and a message at the next login
reminds them. `/storynpcs rewards` opens it again.

## Commands

| Command | What it does |
| --- | --- |
| `/storynpcs quest gui` | opens the editor |
| `/storynpcs quest info <quest>` | shows all steps, rewards, chances and the time limit |
| `/storynpcs quest objective add <quest> <type> <target> <count>` | adds a step |
| `/storynpcs quest reward add <quest> <type> <target> <amount>` | adds a reward |
| `/storynpcs quest set <quest> timeLimit <time>` | such as `5:00`; `0` is no limit |
| `/storynpcs rewards` | for every player: pick a reward that waits |

## Good to know

- Changing a quest does not change what already waits for a player to pick.
- When a region is deleted, or regions are switched off, a step that names it counts anywhere, so nobody is stuck.
- Scripts hear of a failed quest in the hook `quest`; see [scripting](SCRIPTING.md).

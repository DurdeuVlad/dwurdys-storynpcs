# Skill checks: answers that need a roll of the dice

An answer in a conversation can need a skill check: the player rolls dice, what they are good at helps them, and the NPC says one thing when it works and another when it fails. You decide what the skills are called and what makes a player good at them: levels, the standing with a faction, a finished quest, or the skills of another mod such as [Lifepath](LIFEPATH.md).

The village [Sorrelwick](ZONES.md#sorrelwick-a-frozen-village-for-level-20-and-up) has three skills and nine such answers to try and to copy from.

- [Put a check on an answer](#put-a-check-on-an-answer)
- [How the roll works](#how-the-roll-works)
- [Make a skill](#make-a-skill)
- [What players see](#what-players-see)
- [Trying again](#trying-again)
- [Use skills elsewhere](#use-skills-elsewhere)
- [The files](#the-files)
- [Commands](#commands)
- [Settings](#settings)

You need operator level 2, or the permission `storynpcs.checks` for the skills and `storynpcs.dialogues` for the answers.

## Put a check on an answer

1. Open the conversation in the editor and click the answer.
2. Under **Skill check**, choose a skill, such as Persuasion.
3. Set the difficulty. The row below says how often that works.
4. At **If it fails**, click **+** and write what the NPC says to those who fail.

What you set under **When it works** happens only then: a failed answer starts no quest and gives nothing. The map of the conversation shows the way after a failure in red, and **Try it** offers the answer twice, once for each way it can go.

New worlds have four skills to begin with: Persuasion, Intimidation, Deception and Knowledge. Captain Valerie of the examples has an answer that uses one: ask her for some of the pay up front. In a world that you already had, `/storynpcs quickstart` adds them.

## How the roll works

The dice and the bonus of the player together have to reach the difficulty. With `1d20`, a bonus of 3 and a difficulty of 12, a 9 on the dice is enough, which is a chance of 60%.

| Difficulty with 1d20 | Without a bonus | With +5 |
|---|---|---|
| 5, easy | 80% | 95% |
| 10, fair | 55% | 80% |
| 15, hard | 30% | 55% |
| 20, very hard | 5% | 30% |

The best roll, a 20, always succeeds and the worst one, a 1, always fails. You can turn that off, use other dice, or none at all: then only the bonus counts, and whoever has enough always succeeds.

## Make a skill

1. Open `/storynpcs hub`, choose **Skill checks** and click **New**. `/storynpcs check new` opens the same form.
2. Give it a name and a color, and a sentence for the players.
3. Under **What helps**, add bonuses. Each one is a number that is added to the roll:
   - **always the same**, for everybody or only for players who meet conditions. "+2 for friends of the Town Guard" is a bonus of 2 with a condition. Below 0 it makes the check harder, such as -3 for whoever the guard hunts.
   - **growing with something**: +1 for every 10 levels of a skill. It can grow with the level of StoryNPCs, the experience level, points with a faction, beaten NPCs, drops of a boss, finished dungeons, the best item from the [blacksmith](BLACKSMITH.md), a scoreboard, or a number of another mod.

With Lifepath, choose **Lifepath: level** and then the skill, such as Scholarship. Without that mod the bonus is 0 and the rest goes on working.

## What players see

The answer shows the skill and the chance: `[Persuasion 60%]`. Pointing at it shows what the roll needs and everything that helps. After the click the dice roll on the screen, and a click or a key skips that. The result stays above the text of the NPC. Whoever does not want to watch dice turns off **Rolling dice** in their own settings and sees the result at once.

`/storynpcs check` tells every player what they are good at.

You can show the difficulty instead of the chance, or only the name of the skill, with the setting `checks.show`.

## Trying again

What a player rolled is remembered for each answer, also when they leave and come back. So nobody can ask again and again until it works. You choose for each answer:

| Try again | `afterFail` | |
|---|---|---|
| After some time | `WAIT` | after `waitMinutes` of real time, or as set for the server (20 minutes). This is normal |
| Once better | `BETTER` | when their bonus is higher than when they failed. Good for skills that players train |
| Never | `NEVER` | one try. Make sure that the story goes on without it |
| At once | `ROLL` | as often as they like |

| After success | `afterPass` | |
|---|---|---|
| Just works | `KEEP` | without another roll. This is normal |
| Needs a new roll | `ROLL` | |
| Is gone | `HIDE` | for an answer that gives something, or they collect it again each time |

An answer that has to wait is gray and says how long. `/storynpcs check forget <players>` lets them try again at once.

**A piece of advice:** let a failure lead somewhere. A line that is funny, a longer way or a higher price keeps players in the story, a dead end sends them away. Never let the main quest hang on one roll.

## Use skills elsewhere

The condition `CHECK` asks for the bonus of a player without rolling. It works for answers, for NPCs that only some players see, for regions, lessons and everywhere else with conditions:

```yaml
conditions:
  - {type: CHECK, target: "storynpcs:persuasion", operator: ">=", value: "5"}
```

Other mods can listen to `DialogueCheckEvent` in the API.

## The files

Skills are files in `world/storynpcs/definitions/checks/`. Only `id` and `name` are needed.

```yaml
schemaVersion: 1
id: "storynpcs:old_runes"
name: "Old runes"
color: 9425919
about: "Read what nobody has read for a hundred years."
bonuses:
  - {from: CUSTOM, customType: "lifepath:skill_level", target: "lifepath:scholarship", per: 10, most: 5}
  - {name: "Finished the library", amount: 3, conditions: [{type: QUEST_STATUS, target: "storynpcs:firewood", value: COMPLETED}]}
```

| Field | Default | |
|---|---|---|
| `name` | | what players read, up to 32 characters |
| `color` | light blue | a whole number. The form and the command `set` take `#8FD3FF` |
| `about` | | a sentence for the players |
| `dice` | | `1d20`, `2d6`, `none` and so on, up to 10 dice with 100 sides. Empty for those of the server |
| `bonuses` | | up to 32, see below |

| Field of a bonus | Default | |
|---|---|---|
| `name` | | what players read beside the number. Empty for the name of what it grows with |
| `amount` | 1 | what it adds, -1000 to 1000 |
| `from` | | what it grows with: `LEVEL`, `PLAYER_LEVEL`, `FACTION_POINTS`, `NPC_DEFEATS`, `BOSS_DROPS`, `DUNGEON`, `GEAR_LEVEL`, `SCOREBOARD` or `CUSTOM`. Empty for a bonus that is always the same |
| `target`, `customType` | | which one, as in conditions |
| `per` | 1 | for every how many `amount` is added |
| `most` | 0 | the most it can add in all, 0 for no limit |
| `conditions` | | all of them have to be true, up to 8 |

The check of an answer is in the file of the conversation:

```yaml
schemaVersion: 1
id: "storynpcs:rune_door"
title: "The door of runes"
entryNodeId: "door"
nodes:
  door:
    id: "door"
    text: "The runes on the door glow. Something behind it is waiting."
    options:
      - text: "Read the runes aloud."
        targetNodeId: "open"
        check:
          id: "storynpcs:old_runes"
          difficulty: 14
          failNodeId: "shut"
          afterFail: BETTER
        actions:
          - {type: GIVE_ITEM, target: "minecraft:amethyst_shard", value: "1"}
      - text: "Leave it alone."
        targetNodeId: "left"
  left:
    id: "left"
    text: "You feel watched until you are around the corner."
  open:
    id: "open"
    text: "The door swings open without a sound."
  shut:
    id: "shut"
    text: "The glow dies. You will need to learn more before it listens to you again."
```

| Field of `check` | Default | |
|---|---|---|
| `id` | | the skill |
| `difficulty` | 12 | 1 to 100000 |
| `failNodeId` | | the line for those who fail |
| `afterPass`, `afterFail`, `waitMinutes` | `KEEP`, `WAIT` | see [Trying again](#trying-again) |

What players rolled is remembered by the id of the conversation, the id of the line and the skill. So it is forgotten when you change one of these.

## Commands

| Command | |
|---|---|
| `/storynpcs check` | what you are good at. Everybody can use it |
| `/storynpcs check list`, `info <skill>` | all skills; one with its bonuses and the answers that use it |
| `/storynpcs check new`, `edit <skill>` | opens the form |
| `/storynpcs check create <name>`, `delete <skill>` | without the form |
| `/storynpcs check set <skill> <path> <value>` | changes one value, such as `set storynpcs:persuasion dice 2d6` or `bonuses.1.amount 2`. For the dice, `none` is no dice and `default` those of the server |
| `/storynpcs check add <skill> bonuses <bonus>` | such as `2`, `1 per 5 level most 5` or `1 per 10 lifepath:skill_level lifepath:scholarship` |
| `/storynpcs check remove <skill> <path>` | such as `bonuses.2` |
| `/storynpcs check answer <conversation> <line> <number> needs <skill> <difficulty> <fail line>` | puts a check on an answer. The first answer of a line is 1 |
| `/storynpcs check answer <conversation> <line> <number> off` | takes it off |
| `/storynpcs check roll <players> <skill> <difficulty>` | a roll outside of a conversation, such as for a trap or a locked chest. The result is how many made it, so command blocks and `execute store` can go on from there |
| `/storynpcs check forget <players> [conversation]` | lets them try again |

## Settings

In `storynpcs-server.toml`, in the settings of the game or with `/storynpcs config set`:

| Setting | Normally | |
|---|---|---|
| `checks.enabled` | on | off: these answers always work, without a roll |
| `checks.dice` | `1d20` | what is rolled |
| `checks.extremesDecide` | on | whether the best and the worst roll always decide |
| `checks.show` | `CHANCE` | or `DIFFICULTY`, or `NOTHING` |
| `checks.showLocked` | on | whether answers that wait stay in the list |
| `checks.retryMinutes` | 20 | the usual wait after a failure |

All of them are explained in [Settings](../CONFIGURATION.md).

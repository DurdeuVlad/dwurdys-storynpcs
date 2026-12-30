---
title: Skill checks
keywords: [dice, persuasion, d20, roll, chance, intimidation, charisma]
---
An answer can need a roll of the dice. It shows the chance, and pointing at it shows what helps you. `/storynpcs check` lists what you are good at.

{{ shot("check", "This answer works in 55 of 100 tries.", "A conversation with the answer Read the runes aloud, marked Old runes 55 percent") }}

If you fail, you usually have to wait 20 minutes for the next try. **Rolling dice** in the settings of the mod turns the animation off.

## Put a check on an answer

1. Open the conversation with the [Dialogue Wand](talk.md) and click the answer.
2. Choose a skill under **Skill check** and set the difficulty. The row below shows how often that works.
3. Click **+** at **If it fails** and write that line.

What is under **When it works** only happens after a success. Don't let the main quest depend on one roll.

New worlds have Persuasion, Intimidation, Deception and Knowledge. In an older world `/storynpcs quickstart` adds them.

## Difficulty

Dice and bonus together have to reach the difficulty.

| Difficulty with 1d20 | How often it works |
|---|---|
| 5 | 80%, with a bonus of 5: 95% |
| 10 | 55%, with a bonus of 5: 80% |
| 15 | 30%, with a bonus of 5: 55% |
| 20 | 5%, with a bonus of 5: 30% |

A 20 always works and a 1 always fails, unless you turn off `checks.extremesDecide`.

## Make a skill

Choose **Skill checks** in `/storynpcs hub`, then **New**. Under **What helps** add bonuses:

- **Always the same**, for everybody or with a condition, such as +2 for friends of the guard.
- **Growing**, such as +1 for every 5 levels. It can grow with faction points, finished dungeons, [gear](smith.md), a scoreboard or a skill of Lifepath.

## Trying again

| After a failure | |
|---|---|
| `WAIT` | after some time, 20 minutes unless you change it |
| `BETTER` | when the bonus is higher than before |
| `NEVER` | one try only |
| `ROLL` | at once |

After a success the answer keeps working. If it gives something, choose `HIDE`, or players collect it again and again.

## Commands

| Command | What it does |
|---|---|
| `/storynpcs check list` | Lists all skills |
| `/storynpcs check roll <players> <skill> <difficulty>` | Rolls outside of a conversation, such as for a trap |
| `/storynpcs check forget <players>` | Lets them try again |

They need the permission `storynpcs.checks`. The condition `CHECK` asks for a bonus without a roll. All settings: [checks](settings.md#checks).

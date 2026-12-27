# Lifepath: skills, species and specializations

> **Not on Minecraft 26.1.2 yet.** Lifepath has no version for it, so nothing on this page works there today. It works on Minecraft 1.21.1. Files that use it load on 26.1.2 and are kept as they are.

With [Lifepath](https://www.curseforge.com/minecraft/mc-mods/lifepath) 1.5.0 or newer on the server, NPCs and quests know what a player has become: a smith who only teaches level 20 miners, a gate that only dwarves pass, a quest that ends when a player has chosen a specialization.

You need no extra file. `/storynpcs integrations` shows whether Lifepath works, and a click on a line lists all targets with their ids.

## What you can use

| `customType` | Use it as | `target` | The number |
| --- | --- | --- | --- |
| `lifepath:skill_level` | condition, quest step | a skill, such as `lifepath:mining` | the level |
| `lifepath:species` | condition, quest step | a species, such as `lifepath:dwarf` | |
| `lifepath:specialization` | condition, quest step | a specialization | |
| `lifepath:skill_xp` | quest reward, action of an answer | a skill | the XP |
| `lifepath:skill_levels` | quest reward, action of an answer | a skill | the levels |

Skills, species and specializations from data packs work too.

## In the editors

- **Conditions** (NPC: who sees it and who may talk to it; conversations and answers): add a condition and choose **Lifepath: level**, **species** or **specialization**. The row below lists the names.
- **Answers**: add an action and choose **Lifepath: XP** or **Lifepath: levels**. A player can pick such an answer again in the next conversation, also with **Only once**, so keep the amount small. For XP that a player gets one time, use a quest or a [trainer](#trainers).
- **Quests**: the same kinds are in the type list of a step and of a reward.

## With commands

```
/storynpcs quest objective add storynpcs:deep_vein mod lifepath:skill_level lifepath:mining 10
/storynpcs quest reward add storynpcs:deep_vein mod lifepath:skill_xp lifepath:mining 250
```

## In files

A quest: [lifepath_quest.yaml](examples/lifepath_quest.yaml). A condition, here for an NPC that others do not see at all:

```yaml
availability:
  otherwise: "HIDE"
  conditions:
    - { type: "CUSTOM", customType: "lifepath:species", target: "lifepath:dwarf" }
    - { type: "CUSTOM", customType: "lifepath:skill_level", target: "lifepath:mining", operator: ">=", value: "20" }
```

Levels take `>=`, `<=`, `>`, `<`, `==` and `!=`. A species or a specialization takes `==`, which you can leave out, or `!=`.

An answer that gives XP:

```yaml
options:
  - text: "Show me how you hold the pick."
    targetNodeId: "lesson"
    onceOnly: true   # gone until the next conversation
    actions:
      - { type: "CUSTOM", customType: "lifepath:skill_xp", target: "lifepath:mining", value: "50" }
```

## Skill checks

A skill of Lifepath can help with the dice of an answer: +1 for every 10 levels of Scholarship on "Read the runes aloud". Make it under **Skill checks** in the hub, or with a command:

```
/storynpcs check create Old runes
/storynpcs check add storynpcs:old_runes bonuses 1 per 10 lifepath:skill_level lifepath:scholarship
```

The [guide to skill checks](CHECKS.md) has a conversation to copy.

## Trainers

A trainer sells lessons. Players see each lesson with its price, or with the reason why they can't have it yet. A right click opens the lessons when the NPC has no conversation. With a conversation, add an answer that opens the service **Lessons** (in files `{ type: "OPEN_ROLE", target: "trainer" }`).

In the NPC editor, open **Role & job**, switch on **Lessons** and press **Add a lesson**. With commands:

```
/storynpcs npc lesson add storynpcs:brakka mod lifepath:skill_xp lifepath:mining 100 minecraft:emerald 4
/storynpcs npc lesson list storynpcs:brakka
/storynpcs npc lesson remove storynpcs:brakka <lesson>
/storynpcs npc lesson reset storynpcs:brakka <player>
```

In a file, see [miner_trainer.yaml](examples/miner_trainer.yaml). A lesson has:

| Field | Default | What it does |
| --- | --- | --- |
| `id` | needed | Your name for the lesson. How often a player had it is remembered under this id, so do not change it. |
| `customType`, `target`, `amount` | needed | What the player gets: `lifepath:skill_xp` or `lifepath:skill_levels`, the skill, and how much. |
| `title` | empty | Shown in front of what the player gets. |
| `price`, `priceItem` | 1, emerald | The price in any item. 0 is free. |
| `priceLevels` | 0 | Experience levels of the game that it costs on top. |
| `conditions` | none | Who can have it, with the same conditions as everywhere. |
| `lockedText` | empty | What players read who do not meet the conditions. Without it they read the first one that is missing, such as "Reach level 20 in Mining". |
| `hideLocked` | `false` | Leaves the lesson out for these players. |
| `timesPerPlayer` | 0 | How often one player can have it. 0 is without a limit. |
| `waitTicks` | 0 | Time before the same player can have it again. 24000 is one Minecraft day. |

For a teacher who only knows so much, add a condition with `operator: "<"`: a village smith teaches Smithing below level 20, the master in the capital goes on from there.

A player at the highest level of a skill can't pay for a lesson in it. If a lesson fails, the player gets the price back. `/storynpcs config set trainers.enabled false` turns off all trainers.

## Good to know

- A step for a level counts the level that a player already has. Somebody with level 30 is done at once.
- A level that is reached once stays counted in the quest.
- Players get exactly the XP that the quest shows. With `lifepath.multiplyXp` set to `true`, the XP multipliers of Lifepath count too.
- The highest level of Lifepath holds: XP above it is lost.
- Lifepath can be switched off for StoryNPCs with `/storynpcs config set lifepath.enabled false`.
- Without Lifepath, or with a version before 1.5.0, its conditions are not met, also those with `!=`. Its rewards are left out and all others are given. The log names each kind once. Your files stay as they are and work again when Lifepath is back.
- What players have reached in Lifepath is kept by Lifepath. Players who join while it is not installed start again there afterwards, as with every mod that you take out. So make a copy of the world first.

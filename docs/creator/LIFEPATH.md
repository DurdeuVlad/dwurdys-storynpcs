# Lifepath: skills, species and specializations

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

- **Conditions** (NPC: who sees it and who may talk to it; conversations and answers): add a condition and choose **Lifepath: skill level**, **species** or **specialization**. The row below lists the names.
- **Answers**: add an action and choose **Lifepath: skill XP** or **skill levels**. A player can pick such an answer again in the next conversation, also with **Only once**, so keep the amount small. For XP that a player gets one time, use a quest.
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

## Good to know

- A step for a level counts the level that a player already has. Somebody with level 30 is done at once.
- A level that is reached once stays counted in the quest.
- Players get exactly the XP that the quest shows. With `lifepath.multiplyXp` set to `true`, the XP multipliers of Lifepath count too.
- The highest level of Lifepath holds: XP above it is lost.
- Lifepath can be switched off for StoryNPCs with `/storynpcs config set lifepath.enabled false`.
- Without Lifepath, or with a version before 1.5.0, its conditions are not met, also those with `!=`. Its rewards are left out and all others are given. The log names each kind once. Your files stay as they are and work again when Lifepath is back.

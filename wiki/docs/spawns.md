---
title: Templates and spawns
keywords: [NPC cloner, wild NPCs, spawner, abilities, patrol]
---
## Reuse a character

Use the NPC Cloner on an NPC, then on a block to place a copy. To keep [Mina](npc.md) as a template:

```
/storynpcs template capture storynpcs:inn storynpcs:innkeeper
/storynpcs template list
/storynpcs template spawn storynpcs:inn
```

## Fixed or wild spawns

- **At one place:** **Spawners** in the hub. `/storynpcs spawner list` shows them.
- **Around players:** the wild NPCs in the hub. `/storynpcs naturalspawn list` shows them. Blocked dimensions and the time between checks are under [naturalSpawn](settings.md#naturalspawn).

## Patrol and combat

{{ picture("spawns", "A Larkhill guard patrols the road from the gate.", "A guard in a metal helmet strides down the path with an iron sword in hand.") }}

Use the path tool on an NPC, then right-click blocks to add points. Sneak and right-click the air to clear the path. A guard also needs a stance and a [faction](factions.md) with enemies.

**Stances:** {{ values("domain/npc/TacticalStance","TacticalStance") }}

Each ability works only with some triggers. Spells need [Iron's Spells](install.md).

{{ abilities() }}

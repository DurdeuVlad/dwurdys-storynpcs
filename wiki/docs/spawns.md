---
title: Templates and spawns
keywords: [NPC cloner, wild NPCs, spawner, abilities, patrol]
---
## Reuse a character

Use the NPC Cloner on a character, then on a block to place a copy. To keep a named template from [Mina](npc.md), run these commands in order.

```
/storynpcs template capture storynpcs:inn storynpcs:innkeeper
/storynpcs template list
/storynpcs template spawn storynpcs:inn
```

## Fixed or wild spawns

For a fixed camp, choose **Spawners** in the hub and select an enemy definition. Inspect `/storynpcs spawner list`. For encounters around players choose the wild NPC section. Check `/storynpcs naturalspawn list`, the blocked dimensions and the check interval under [naturalSpawn](settings.md#naturalspawn).

## Patrol and combat

{{ picture("spawns", "A Larkhill guard patrols the road from the gate.", "A guard in a metal helmet strides down the path with an iron sword in hand.") }}

Use the path tool on an NPC and right-click blocks to add waypoints. Sneak and right-click air to clear the path. Set a stance before testing a guard against a hostile [faction](factions.md).

{{ values("domain/npc/TacticalStance","TacticalStance") }}

Combat abilities have trigger restrictions. For example, use Smash on attack and Block when damaged. Spell requires the spell integration.

{{ abilities() }}

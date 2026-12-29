---
title: Bosses and levels
keywords: [boss attacks, warning color, experience, elite, drops]
---
![A giant goblin facing a player](shots/04.jpg)

Run `/storynpcs level` to check your level. The server chooses its source with `levels.playerLevelFrom`. A large model alone does not set the rank. Authors can set an NPC's level and rank separately.

## Read the warning

Move out of the marked area before the blow lands. Change `warningColor` and `warningStrength` under [client settings](client.md) if the marks blend into the ground. On Lite, watch for particles.

## Build a fight

Set the NPC's health and damage before adding phases. Begin with a circle attack. Leave a path out of its radius. Add helpers or a shield in a later phase and test with a party. Use `/storynpcs boss list` to check bosses. The server can scale the fight and change warning time in [bosses](settings.md#bosses).

Attack types in the editor model include {{ values("domain/boss/BossAttackType") }}. Spell attacks depend on [Iron's Spells](install.md).

## Loot

Check `loot.defaultRule` before testing with a group. Set the NPC's loot rule if this boss needs different drop access. The boss drop log has separate settings for tracking missing drops and showing chances.

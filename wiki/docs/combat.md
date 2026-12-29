---
title: Bosses and levels
keywords: [boss attacks, warning color, experience, elite, drops]
---
![A giant goblin facing a player](shots/04.jpg)

`/storynpcs level` shows your level. The server chooses where it comes from with `levels.playerLevelFrom`. The size of an NPC says nothing about its level or rank.

## Read the warning

Leave the marked area before the blow lands. If you can't see the marks well, change `warningColor` and `warningStrength` in the [client settings](client.md). On Lite the marks are particles.

## Build a fight

Set health and damage first, then add phases. Phases can add helpers and a shield. `/storynpcs boss list` shows all bosses. The server can scale fights and change the warning time under [bosses](settings.md#bosses).

**Attacks:** {{ values("domain/boss/BossAttackType") }}. Spells need [Iron's Spells](install.md).

## Loot

`loot.defaultRule` decides who gets the drops. A boss can have its own rule. The drop log has its own settings for counting missing drops and for showing chances.

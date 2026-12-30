---
title: Party dungeons
keywords: [instance, dungeon copy, checkpoint, difficulty, daily chest, random dungeon, sunken crypt]
---
Every party gets its own copy of a dungeon. It is gone when the party leaves.

{{ shot("dungeon", "The way to the Ember Vault below Karrowmoor.", "A stone bridge with lanterns leads over lava to a barred gate") }}

## Play one

1. Talk to the NPC who opens it. In [Karrowmoor](village.md) that is Captain Ebba. Choose the difficulty.
2. **Go in together** asks your [party](journal.md#invite-a-friend). Everybody has to answer and stay near the NPC. If all copies are taken, you wait in line.
3. The bar at the top says what to do. If you are beaten, you keep your things and come back at the last checkpoint. Some dungeons limit the lives.
4. Open the chest at the end. Everyone has their own rewards.

Also useful:

- `/storynpcs dungeon leave` brings you home at any time.
- `/storynpcs dungeon return` brings you back in, for example after a lost connection.
- Hired companions wait outside.
- Without chests left for today you can still help friends, if the dungeon allows it.

## Make one

You need the permission `storynpcs.dungeons`.

1. Choose **Dungeons** in `/storynpcs hub`, click **New** and name it.
2. **Building** takes you to a small hall in a world of its own. Build in creative mode.
3. Run `/storynpcs dungeon save`.
4. Run `/storynpcs dungeon try <dungeon>` to play it alone, without rewards.

It works from the start, with one room, five zombies and a chest.

To copy a building from your world, mark it with the [Region Wand](zones.md#protect-a-region), stand where players should arrive and run `/storynpcs dungeon capture marked The Old Mine`. NPCs, monsters and chests come along.

## Let players in

- **An NPC:** the action `OPEN_DUNGEON` in a [conversation](talk.md).
- **A command block:** `/storynpcs dungeon open <dungeon> @p`. `random` instead of the name lets the server choose.
- **The journal:** turn on `dungeons.openAnywhere`.

## Rooms

Rooms come one after the other. A room begins when somebody walks into its area.

| Goal | It is done when |
|---|---|
| `DEFEAT` | all enemies are beaten |
| `REACH` | a player is in the area |
| `USE` | a player clicks the block, such as a lever. It can ask for an item as a key |
| `SURVIVE` | the time is over |
| `HOLD` | players held the area for that time. It stops while an enemy is in it |

A room can set a checkpoint, open a gate when it is done, and let more enemies come later.

## Difficulty and chests

Write the numbers for one player. Each further player adds 50% more enemies and 10% more health. A difficulty can change health, damage and number of enemies, and limit time and lives.

`chests: 3` with `reset: DAILY` gives each player three chests a day.

A quest can ask for a finished dungeon with `FINISH_DUNGEON`.

## When something is wrong

- **"Not finished yet":** save the building first.
- **A room does not begin:** nobody walked into its area. `/storynpcs dungeon skip` goes on.
- **A room does not end:** an enemy is left. The last ones glow through walls.
- **The dungeon is closed:** on Peaceful there are no monsters.
- **Too many parties wait:** raise `dungeons.maxCopies`.

`/storynpcs dungeon status` shows who plays and who waits. All fields of the file are in the [guide on GitHub](https://github.com/DurdeuVlad/dwurdys-storynpcs/blob/{{ ref() }}/docs/creator/DUNGEONS.md#the-file), all settings under [dungeons](settings.md#dungeons).

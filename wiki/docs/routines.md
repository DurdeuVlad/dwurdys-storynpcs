---
title: Daily routines
keywords: [schedule, opening hours, tavern, sleep in bed, chair, day and night]
---
An NPC can work by day, sit in the tavern in the evening and sleep at night. Without a routine it does the same all day.

{{ shot("inn", "The inn of Sorrelwick after 18:00.", "Villagers sit on wooden chairs at a table with a red cloth, night outside the window") }}

## Make a routine

1. Open the NPC in the [editor](npc.md) and turn on **Daily routine**. It gets a usual day: work from 8:00, a seat from 18:00, a bed from 22:00.
2. Go to the tavern, open the editor there, click the line of 18:00 and press **Here**. Do the same at its bed.
3. Save. `/time set 12000` shows you 18:00 at once.

{{ shot("routine", "Each line is a part of the day. It lasts until the next one.", "The editor page Daily routine with lines for 08:00, 18:00 and 22:00") }}

An hour of the game takes 50 seconds. If `doDaylightCycle` is off, the NPC stays in the same part of the day.

## Chairs and beds

The NPC takes a free one within 4 blocks of the place. You can send five guests to one table.

- Stairs with room above them are chairs. Chairs of Create, Another Furniture, Handcrafted and Macaw's Furniture work too.
- Without a free chair or bed it uses the ground.
- Players and NPCs can't use the same bed.

## Opening hours

While an NPC sits or sleeps, its shop and other services are closed. Players read when to come back. **Shop is open** and **Talks** change that for each part of the day.

A part of the day can be only for rain or for some days of the week. It can have its own conversation, skin and item in the hand.

## Why is the NPC not there?

- It sets out up to 8 seconds late, so that a village does not move all at once.
- It stays while it talks, fights or is hired.
- A [scene](scripts.md) sent it away. Give the scene the last step `RESET`.
- The place is more than 512 blocks away or in another dimension.

`/storynpcs npc routine now <npc>` tells the time and what the NPC is doing.

## Commands

| Command | What it does |
|---|---|
| `/storynpcs npc routine on <npc>` | Gives it a usual day. `off` stops it |
| `/storynpcs npc routine show <npc>` | Lists the parts of the day |
| `/storynpcs npc routine add <npc> steps 18:00 sit here` | Adds a part where you stand |
| `/storynpcs npc routine set <npc> steps.3.at 23:00` | Changes one value |

An answer or a quest can also depend on the clock: condition `TIME_OF_DAY` with `18:00..22:00`. All settings: [routines](settings.md#routines).

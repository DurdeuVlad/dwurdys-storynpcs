# Daily routines: work, tavern, bed

An NPC with a daily routine does different things at different times of the day. It opens the shop at 8, sits in the tavern at 18 and sleeps at 22. Players see it walk from one to the next, and a shop can be closed.

NPCs without a routine do the same all day, as before.

In the village [Sorrelwick](ZONES.md#sorrelwick-a-frozen-village-for-level-20-and-up) everybody has a routine: watch the inn fill up at 18:00.

- [Make a routine](#make-a-routine)
- [What an NPC can do](#what-an-npc-can-do)
- [Chairs and beds](#chairs-and-beds)
- [Opening hours](#opening-hours)
- [Rain, and days of the week](#rain-and-days-of-the-week)
- [How it gets there](#how-it-gets-there)
- [What comes before the routine](#what-comes-before-the-routine)
- [Times in conversations and quests](#times-in-conversations-and-quests)
- [The file](#the-file)
- [Commands](#commands)
- [Settings](#settings)

## Make a routine

1. Open the NPC in the editor, go to **Daily routine** and turn it on. It gets a usual day: work from 8:00, a seat from 18:00, a bed from 22:00, all of it near the place where the NPC was set down.
2. Go to the tavern, open the editor there, click the line of 18:00 and press **Here** beside **Where**. Do the same beside its bed.
3. Save. To see it now and not in the evening, use `/time set 12000`, which is 18:00.

Each part of the day lasts until the next one begins. The clock is that of the game: the sun rises at 6:00, noon is 12:00, and one hour of the game takes 50 seconds. When the server does not let time pass (`doDaylightCycle` is off), the NPC stays in the same part of the day, until somebody changes the time.

## What an NPC can do

| In the editor | `do` | |
|---|---|---|
| Works | `WORK` | its job, and it stands, strolls or walks its path as set on the page **Movement** |
| Stands | `STAND` | stands at the place |
| Strolls | `WANDER` | walks about around the place |
| Walks its path | `PATROL` | walks from point to point of its path |
| Sits | `SIT` | sits on a free chair near the place |
| Sleeps | `SLEEP` | sleeps in a free bed near the place |

Farmers, builders and cooks use their hands only while the NPC works. Guards, healers, bards and other jobs go on until it sleeps.

Every part of the day can also have its own small talk, its own conversation, an animation, an item in the hand and a skin: an apron by day, a nightgown at night.

## Chairs and beds

You name a place, and the NPC looks for a free seat or bed around it, usually within 4 blocks. So you can send five guests to the same table: each takes another chair, and nobody sits on a player.

- **Chairs** are stairs with room above them. Stairs that go on up or down are a staircase and stay free. A slab counts when you name exactly its place.
- **Chairs of other mods**: those of Create, Another Furniture, Handcrafted and Macaw's Furniture count as they are. A data pack can add more to the block tag `storynpcs:seats`.
- **Beds** are all beds. While an NPC sleeps in one, players cannot, and the other way round.
- Without a free one the NPC sits or lies down on the ground at the place, or right beside it. It takes a chair or a bed as soon as one is free.

## Opening hours

While an NPC sits or sleeps, its services are closed: shop, bank, travel, gifts, lessons, upgrades, mail and auctions. Players read "Maren is off work. Come back at 08:00." While it sleeps, it does not talk either.

You decide for each part of the day: **Shop is open** and **Talks** in the editor, `services` and `talk` in the file. **When closed** is an answer of your own.

Players can hire a companion at any time of the day at which it talks.

## Rain, and days of the week

A part of the day can be for rain only, or for dry weather only. When one for rain and one for any weather begin at the same time, the one for rain counts while it rains.

It can also be for some days of a week, 1 to 7. On the other days the part before it goes on. The first day of a new world is day 1, and `/storynpcs npc routine now` tells which day it is.

## How it gets there

- When a player is near, the NPC walks, opens doors on its way and closes them.
- When nobody is within 48 blocks, it is there at once.
- When a player waits in the tavern and the NPC is far away, it comes in sight from around a corner and walks the rest.
- When its home is in a part of the world that is not loaded, that part is loaded for ten seconds so that the NPC can set out.
- When there is no way, for example behind a wall, it is there after a few tries.

NPCs do not all set out in the same moment. Each has its own delay of up to 10 minutes of the game, which are 8 seconds.

A place can be up to 512 blocks from where the NPC was set down, in the same dimension.

## What comes before the routine

- **A talk.** Nobody walks away from a player in the middle of a conversation.
- **A fight.** A hit wakes a sleeping NPC. It goes back to bed 20 seconds after the fight.
- **Being hired.** A companion follows its player and has no routine until it is dismissed.
- **Scenes, quests, world events and scripts** that send the NPC somewhere. After a scene its day goes on once the scene has a step `RESET` for it, see [scenes](SCENES.md).

When you take the routine away or turn it off, the NPC goes back to where it stood before.

## Times in conversations and quests

The condition **Time of day** takes times of the clock too, besides day and night. With it an answer, a quest or the NPC itself is there only in the evening:

```yaml
conditions:
  - { type: TIME_OF_DAY, target: "18:00..22:00" }
```

It can go past midnight, such as `22:00..06:00`.

## The file

`routine` is a part of the file of an NPC. A longer one is in [examples/grocer_routine_npc.yaml](examples/grocer_routine_npc.yaml).

```yaml
routine:
  steps:
    - { at: "08:00", do: "WORK" }
    - { at: "18:00", do: "SIT", place: { x: 40.5, y: 64, z: -12.5 } }
    - { at: "22:00", do: "SLEEP", place: { x: 8.5, y: 68, z: 3.5 } }
```

`enabled: false` turns it off without losing it. A day has up to 24 steps, and their order in the file does not matter.

| Field of a step | Default | |
|---|---|---|
| `at` | `08:00` | when it begins, in quotes |
| `do` | `WORK` | see [what an NPC can do](#what-an-npc-can-do) |
| `place` | where it was set down | `{x, y, z}`, and `yaw` for where it looks |
| `radius` | `4` for seats and beds | how far from the place a seat or bed may be, 0 to 16. For `WANDER` how far it strolls, 0 to 64 |
| `path` | the path of the NPC | for `PATROL`: `{mode, waypoints}` as in `ai.waypointPath` |
| `speed` | `1` | how fast it goes there, 0.2 to 3 |
| `weather` | `ANY` | `ANY`, `CLEAR` or `RAIN` |
| `days` | every day | numbers from 1 to 7, such as `[6, 7]` |
| `services` | closed for `SIT` and `SLEEP` | whether its shop and other services are open |
| `talk` | not for `SLEEP` | whether players can talk to it |
| `refusal` | when to come back | what it answers while it is closed or does not talk. `@player` is the name of the player |
| `say` | | a line when this part of the day begins |
| `lines` | the usual ones | small talk |
| `dialogueId` | the usual one | a conversation that comes before the usual ones |
| `animation` | the usual one | plays while it is there |
| `look` | | what it wears and holds meanwhile, as in a [phase of a boss](BOSSES.md) |

Places in a [zone file](ZONES.md) move with the zone.

## Commands

You need operator level 2 or the permission `storynpcs.npcs`. All of it works from the console and from command blocks.

| Command | |
|---|---|
| `/storynpcs npc routine on <npc>`, `off <npc>` | turns the routine on or off. Without one it gets a usual day |
| `/storynpcs npc routine show <npc>` | lists the parts of its day |
| `/storynpcs npc routine now <npc>` | tells the time, the day of the week, and what the NPC is doing |
| `/storynpcs npc routine add <npc> steps <time> <what> [here]` | such as `add storynpcs:maren steps 18:00 sit here`. `here` is where you stand and look, or write three numbers |
| `/storynpcs npc routine set <npc> <path> <value>` | such as `set storynpcs:maren steps.2.place here` or `steps.3.at 23:00` |
| `/storynpcs npc routine remove <npc> <path>` | such as `remove storynpcs:maren steps.2` |

## Settings

They are in the section `routines` of the [settings](../CONFIGURATION.md):

| Setting | Default | |
|---|---|---|
| `routines.enabled` | `true` | off, all NPCs go home and do the same all day |
| `routines.spreadMinutes` | `10` | the most minutes of the game by which an NPC sets out late. 0 is on the minute |
| `routines.catchUpBlocks` | `48` | how near a player must be for an NPC to walk instead of being there at once |
| `routines.fetchFarNpcs` | `true` | whether NPCs also come from parts of the world that are not loaded |

# World events: raids, caravans and holidays

An event happens in the world whether or not anybody asked for it. Raiders come to the village on Saturday evening. A caravan needs guards. Everybody nearby has the same goal, everybody who helped is rewarded, and something changes when it is won or lost.

- [Make a raid in two minutes](#make-a-raid-in-two-minutes)
- [What players see](#what-players-see)
- [When it begins](#when-it-begins)
- [What happens: stages](#what-happens-stages)
- [How strong it is](#how-strong-it-is)
- [Who is rewarded](#who-is-rewarded)
- [When it is lost](#when-it-is-lost)
- [A world boss](#a-world-boss)
- [Use events elsewhere](#use-events-elsewhere)
- [The file](#the-file)
- [Commands](#commands)
- [Settings](#settings)
- [When something does not work](#when-something-does-not-work)

You need operator level 2, or the permission `storynpcs.events`.

## Make a raid in two minutes

1. Stand in the middle of your village. Open `/storynpcs hub`, choose **Events** and click **New here**. `/storynpcs event new` opens the same form.
2. Give it a name. It already has one stage with six husks, and a reward.
3. Click **Start** at the bottom. It is saved and begins at once, so you can try it.
4. Under **When it begins**, click **+ Begin by itself**. Until then only you can begin it.

One line is one thing: click a stage, some enemies, a start or a reward to open it. **All** at the top shows the rarer options.

Without the editor: `/storynpcs event create Raid on the Village`, and then `/storynpcs event start storynpcs:raid_on_the_village`.

## What players see

- A line in the chat says that the event has begun and where.
- Who comes near sees a bar at the top of the screen: what to do, and how much is left.
- Each stage shows its name in large letters. The last three enemies glow through walls, so nobody has to look for them.
- The journal has a page **Events**: what goes on now, what comes next and in how many minutes, what there is to win, and **Show the way**.

Who takes part is decided by where they are, not by asking. Who arrives in the middle joins in. Who falls can come back. Spectators do not count, and the event does not get stronger for players in creative mode.

## When it begins

Any one of its starts begins an event. Each start can have a chance in percent.

| `when` | It begins | Uses |
|---|---|---|
| `GAME_TIME` | each day in the game at that time. 18:00 is dusk, 6:00 is dawn | `at` |
| `REAL_TIME` | at a time of the real day, on some days of the week or on all | `at`, `days` |
| `EVERY` | again and again. Time counts only while somebody is online | `minutes` |
| `NEAR` | when players come near. They must leave before it can begin again | `blocks`, `players` |

- Times of the real day are those of the server. Choose another clock with the setting `events.timeZone`, such as `Europe/Bucharest`.
- A night that the players sleep through, or that a command skips, begins nothing. A time that passed while the server was off begins nothing either.
- `calendar` limits an event to some days of the year, for a holiday: `{from: "12-20", to: "01-06", name: "Winter Feast"}` comes back every year. With a year in front, `2027-05-01`, it happens once.
- `minPlayers` and `conditions` ask for players online who meet them, such as three players of level 20.
- `cooldownMinutes` keeps it from beginning again too soon after its end.
- Another event can start it: see `next` in [the file](#the-file). That makes a chain, such as a raid after a lost caravan.

## What happens: stages

Stages come one after the other. Each has one goal, and can have enemies.

| `goal` | It is reached when | Uses |
|---|---|---|
| `DEFEAT` | every enemy of the stage is beaten | `enemies` |
| `SURVIVE` | the time is over | `seconds` |
| `HOLD` | somebody stood in the circle for so many seconds in all. While an enemy is in it, the time stops | `amount`, `at`, `radius` |
| `GATHER` | players threw so many of an item into the circle | `item`, `amount`, `at`, `radius` |
| `ESCORT` | the travelers reached the end of their way. It is lost when their leader is beaten | `caravan`, `route`, `speedPercent`, `waitBlocks` |

**Enemies** are NPCs of yours or any mob, also from other mods. They appear on open ground around the middle, or at a place that you choose, and walk to the middle. `afterSeconds` lets some come later. On a way, `atPoint: 3` lets them wait until the travelers reach the third point.

Enemies of an event do not burn in the sun, drop what they always drop, and are gone when the event is over. Unloaded chunks and restarts neither lose nor double them. A creeper that blew up counts as beaten.

**NPCs who must survive**: name them in `protect`. The event is lost when one of them is beaten. One who does not live there already comes with the event.

`minutes` is the time for the whole event. With `seconds`, a stage has a limit of its own.

## How strong it is

Write the numbers for **one** player. For each player after the first, `growth` adds 50 percent more enemies and 10 percent more health, up to ten players. A group with `fixed: true` does not grow: that is for a leader who comes alone. NPCs with a [boss fight](BOSSES.md) grow by the rules of their own file.

The number of players counts again at the beginning of each stage. At most `maxAlive` enemies are there at once, and the others wait until there is room.

## Who is rewarded

Everybody who **helped**: who hurt or beat an enemy, healed somebody who fights, stood in the circle, brought items, or walked with the caravan. It does not matter who struck last. Who only watched gets nothing.

`rewards` are for all of them. `bestRewards` come on top for the `bestPlayers` who helped the most. `lostRewards` are for those who helped although it was lost. Rewards are the same as those of quests, also with a `chance` in percent, or with `pick: true` on several of them, so that each player chooses one. Who went offline before the end gets theirs when they come back.

## When it is lost

An event is lost when its time is over, when somebody from `protect` or the leader of a caravan is beaten, or when nobody came. With `lostWhenNobodyCame: false` it then just ends.

With `occupation`, the enemies **stay**. As long as they hold the place, the NPCs there do not talk, trade or help. Players see how many enemies are left, and who drives them out gets the rewards of the occupation. After `minutes` they leave by themselves; 0 means never.

While nobody is online, events and occupations wait. No village is lost overnight. The setting `events.pauseWhenNobodyIsOnline` changes that.

## A world boss

Make a boss as described in [boss fights](BOSSES.md), and an event with one stage:

```yaml
stages:
  - goal: DEFEAT
    enemies:
      - {id: "storynpcs:bandit_chief", count: 1, fixed: true}
```

The boss brings its attacks, phases and music. The event brings the time, the announcement, the rewards for everybody and the page in the journal.

## Use events elsewhere

- The condition `WORLD_EVENT` asks whether an event is `RUNNING` or `OCCUPIED`, or was `WON` or `LOST` the last time. The elder can thank the players, and the smith can open only after a won raid.
- The condition `DATE` asks for days of the year, for NPCs, quests and conversations of a holiday.

```yaml
conditions:
  - {type: WORLD_EVENT, target: "storynpcs:village_raid", operator: "==", value: WON}
  - {type: DATE, target: "12-20..01-06", operator: "=="}
```

- `won`, `lost`, `started` and the end of an occupation can each play a [scene](SCENES.md), run commands and begin another event.
- Other mods can listen to `WorldEventEvent` in the API.

## The file

Events are files in `world/storynpcs/definitions/events/`. Two finished ones to copy: [a raid](examples/village_raid.yaml) and [a caravan for a holiday](examples/winter_caravan.yaml).

| Field | Default | |
|---|---|---|
| `name` | | up to 64 characters |
| `about` | | for the journal |
| `place` | | see below |
| `starts`, `calendar`, `minPlayers`, `conditions`, `cooldownMinutes` | | [when it begins](#when-it-begins) |
| `stages` | | [what happens](#what-happens-stages), at least one |
| `protect` | | NPCs who must survive |
| `minutes` | 20 | the time for all of it |
| `growth` | 50, 10, 0, 10 | `countPercent`, `healthPercent`, `damagePercent`, `maxPlayers` |
| `maxAlive` | 30 | enemies at once |
| `emptySeconds` | 0 | it ends when nobody was there for so long. 0: it goes on until its time is over |
| `lostWhenNobodyCame` | `true` | |
| `rewards`, `bestRewards`, `bestPlayers`, `lostRewards` | | [who is rewarded](#who-is-rewarded) |
| `occupation` | | `enemies`, `minutes`, `closesServices`, `text`, `rewards`, `freed` |
| `started`, `won`, `lost`, and `freed` in `occupation` | | `text`, `sound`, `scene`, `commands`, `next` |
| `color` | `RED` | of the bar: `PINK`, `BLUE`, `RED`, `GREEN`, `YELLOW`, `PURPLE`, `WHITE` |
| `music` | | plays for everybody who takes part |
| `announceTo` | `EVERYONE` | who reads in the chat about it: `EVERYONE`, `DIMENSION` or `NEARBY` |
| `secret` | `false` | the journal does not say when it comes, only when it is there |
| `enabled` | `true` | `false`: it neither begins by itself nor is in the calendar |

The **place** is one of these:

| | |
|---|---|
| `at` | a spot. When it is not in the overworld, write `dimension` below `at`, not in its brackets |
| `region` | a [region](REGIONS.md). Everybody inside takes part. `at` can say where its middle is |
| `nearPlayer: true` | each time near another player, `distance` blocks away. With `region`, only near players who are in it |

`radius` (48) says how near to the middle players take part, and `enemyDistance` (24) how far from it enemies appear.

A stage can also have `name`, `text` (what to do, in your words), `pauseSeconds` (5, time to breathe before it) and `scene`. In `commands`, `%x%`, `%y%` and `%z%` are the middle of the event.

## Commands

| Command | What it does |
|---|---|
| `/storynpcs event list` | all events, and what they are doing |
| `/storynpcs event info <event>` | one of them, with its stages and what is to do now |
| `/storynpcs event calendar [days]` | what goes on, what comes next, and the holidays ahead |
| `/storynpcs event start <event> [here]` | begins it, at its place or where you stand |
| `/storynpcs event stop <event> [won or lost]` | ends it, with that result or without one |
| `/storynpcs event next <event>` | goes on to the next stage |
| `/storynpcs event free <event>` | the enemies leave the place that they hold |
| `/storynpcs event new`, `edit <event>` | opens the editor |
| `/storynpcs event create <name>` | makes a small raid where you stand |
| `/storynpcs event enable`, `disable`, `delete <event>` | |
| `/storynpcs event set <event> <path> <value>` | changes one value |
| `/storynpcs event add <event> <path> <value>`, `remove <event> <path>` | adds to a list, or takes something out |

All but the editor work from the console and in command blocks. A path is the way through the file, with entries counted from 1: `stages.2.enemies.1.count`. The game suggests paths and values while you type. These short forms save typing:

```
/storynpcs event add storynpcs:raid starts every 90
/storynpcs event add storynpcs:raid starts real_time 20:00 saturday sunday
/storynpcs event add storynpcs:raid stages defeat minecraft:zombie 8 minecraft:skeleton 4
/storynpcs event add storynpcs:raid stages gather minecraft:wheat 64
/storynpcs event add storynpcs:raid rewards item minecraft:emerald 5
/storynpcs event add storynpcs:raid calendar 12-20..01-06 Winter Feast
/storynpcs event set storynpcs:raid place.at here
```

## Settings

The section `events` of the [settings](../CONFIGURATION.md) is for the whole server: how many events and enemies there can be at once, how much health and damage the enemies have, whether events begin by themselves, whether lost places are occupied, and what is shown on the screen. `guide.journalEvents` is for the page in the journal.

Only somebody with the permission `storynpcs.admin` can add commands that the server runs.

## When something does not work

- **It does not begin.** `/storynpcs event start <event>` says why: an NPC that does not exist, a region that is gone, peaceful difficulty, or too many events at once. When that works but it never begins by itself, look at `/storynpcs event info` and `/storynpcs event calendar`.
- **Too few enemies.** Other events, and `events.maxEnemies`, share the room. Enemies also need open ground: indoors or underground, give them a place with `at`.
- **Time does not go on.** While nobody is online, events wait.

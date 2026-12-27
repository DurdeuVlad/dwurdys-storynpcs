# Party dungeons

You build a dungeon once. Every party that goes in gets its own copy: nobody else is there, no chest is empty, and no boss is already dead. Copies are built in a world of their own and are gone when the party goes home, so your world stays as it is.

The mining town [Karrowmoor](ZONES.md#karrowmoor-a-mining-town-for-level-16-and-up) has two dungeons that are ready to play and to copy from.

- [Make a dungeon in two minutes](#make-a-dungeon-in-two-minutes)
- [Open it for players](#open-it-for-players)
- [What players see](#what-players-see)
- [The building](#the-building)
- [Rooms](#rooms)
- [Difficulties](#difficulties)
- [The chest and the daily limit](#the-chest-and-the-daily-limit)
- [A random dungeon](#a-random-dungeon)
- [How many copies there are](#how-many-copies-there-are)
- [Use dungeons elsewhere](#use-dungeons-elsewhere)
- [The file](#the-file)
- [Commands](#commands)
- [Settings](#settings)
- [When something does not work](#when-something-does-not-work)

You need operator level 2, or the permission `storynpcs.dungeons`.

## Make a dungeon in two minutes

1. Open `/storynpcs hub`, choose **Dungeons** and click **New**. Give it a name.
2. Click **Building** at the bottom. The dungeon is saved, and you go to its building: a small hall with lanterns. Build whatever you like, in creative mode. Nobody moves there and nobody gets hurt.
3. Click **Save** in the chat, or type `/storynpcs dungeon save`.
4. Type `/storynpcs dungeon try <dungeon>` and play it alone. This costs nothing, gives nothing and counts for nothing.

It has one room with five zombies and a chest from the beginning, so it works before you have built anything.

**You have a building already?** Mark two corners of it with the region wand (`/storynpcs region wand`), stand where players should arrive, and type `/storynpcs dungeon capture marked The Old Mine`. The dungeon gets a copy of it, with its NPCs, monsters, chests and pictures. The one in your world stays.

## Open it for players

Players go in where you let them. Choose what fits your world:

- **An NPC**: in a conversation, add the action **Open a dungeon** to an answer. The players then have to stay near that NPC until they go in.
- **A command block or a button**: `/storynpcs dungeon open storynpcs:sunken_crypt @p`
- **The journal, from anywhere**: turn on the setting `dungeons.openAnywhere`.

## What players see

1. **The window** shows the difficulties, what is in the chest, how many chests they have left, their best times, and who of their [party](PARTIES.md) can come along.
2. **Go in together** asks the others. Each says yes or no in the window or in the chat. Who does not answer stays behind.
3. When too many parties play, they **wait in line** and see their number. They can do something else meanwhile. When their turn comes after a longer wait, they are asked once more.
4. Inside, a bar shows what to do, the time and the lives. The last enemies of a room glow through walls.
5. Who is beaten keeps everything and comes back at the last checkpoint. Nobody can be hurt in the first four seconds, while the place is loading. Who loses the connection or is teleported away can go back in, from the chat or with `/storynpcs dungeon return`.
6. After the last room they open the chest and go home, to where they came from.

`/storynpcs dungeon leave` always works. Nobody can take blocks along or lose their way: outside of the building they are sent back. Hired companions do not come along: they wait where the player went in.

The journal has a page **Dungeons** with what each one is about, and the player's best times.

## The building

`/storynpcs dungeon build <dungeon>` brings you there, again and again. The place where you build is not one of the copies: players never see it. What you save, the next party gets. Parties that already play keep the old one.

- Every block stays as you build it, up to 512 blocks to each side and 1,048,576 in all.
- **NPCs and monsters** that you place stand there in every copy. Place them with the NPC Wand and with spawn eggs. Bosses with a [boss fight](BOSSES.md) work too. Whoever attacks players, and every boss, has to be beaten before a room with the goal `DEFEAT` is done.
- **Chests and barrels** are full again in every copy. Give one a loot table, and every party finds something else.
- Command blocks, buttons and redstone work as everywhere.
- Players can use doors and chests, but they neither build nor hurt each other. Change that under `rules`, with the same words as for [regions](REGIONS.md).

`/storynpcs dungeon close <dungeon>` ends the building and frees its place. It asks whether to save.

## Rooms

Rooms come one after the other. Each has one goal. A room begins when somebody walks into its area; without an area, it begins as soon as the one before is done.

| `goal` | It is done when | Uses |
|---|---|---|
| `DEFEAT` | everybody who came with the room is beaten, and every enemy who stood in its area | `enemies`, `area` |
| `REACH` | one player is in the area | `area` |
| `USE` | somebody clicks the block, such as a lever, a button or an altar. With `item` it takes that item from the player: a key | `block`, `item`, `itemCount` |
| `SURVIVE` | the time is over | `seconds` |
| `HOLD` | somebody stood in the area for so many seconds. While an enemy is in it, the time stops | `area`, `seconds` |

Every room can also have:

- **`enemies`**: any mob, also from other mods, or NPCs of yours. They come when the room begins, where players can get to them. `afterSeconds` lets some come later, `at` says where.
- **`checkpoint`**: from this room on, whoever is beaten comes back here.
- **`opens`**: the blocks in these boxes disappear when the room is done. That is how gates open.
- **`showPlace`**: a golden line shows players where to go or to stand, and sparks show what to use. `false` when they should search for it.
- **`scene`**: a [scene](SCENES.md) that plays when it begins. `text` says what to do in your own words.

In the editor, stand in the building. **Here** takes the place where you stand, **This block** the block that you look at.

**A key that somebody carries**: give an NPC or a chest in the first room a tripwire hook, and the second room the goal `USE` with that item.

## Difficulties

A dungeon has at least one. Each has its own numbers for the same building:

| Field | Default | |
|---|---|---|
| `key` | `normal` | small letters, for commands and quests. Do not change it later: the records of players are kept by it |
| `name` | | what players read |
| `healthPercent`, `damagePercent`, `countPercent` | 100 | of the enemies |
| `level` | 0 | the [level](LEVELS.md) of NPCs who take theirs from the region. 0: as they are |
| `minutes` | 0 | after that it is lost. 0: no limit |
| `lives` | 0 | how often players can be beaten, all together. 0: no limit |
| `afterPrevious` | `false` | only for those who have finished the one before |
| `conditions` | | who can choose it |
| `rewards` | | in the chest, on top of the rewards of the dungeon |

NPCs in `people` can have `fromDifficulty: 2`: they are only there from the second difficulty on, such as a harder boss.

Write the numbers for **one** player. For each player after the first, `growth` adds 50 percent more enemies and 10 percent more health.

## The chest and the daily limit

The chest appears at the end, and each player gets their own rewards from it. Nobody can take those of somebody else. Without a `chest` everybody gets them at once. Whoever forgets to open it gets them on the way home.

Rewards are the same as those of [quests](QUESTS.md): items, experience, [coins](COINS.md), standing, commands, also by chance.

`chests: 3` with `reset: DAILY` means: three chests for each player and day. After that the dungeon still can be played, to help friends, but gives nothing. With `playWithoutChests: false` they cannot go in either. `WEEKLY` counts by the week. When days and weeks begin is a [setting](../CONFIGURATION.md), `days.*`.

## A random dungeon

Players who do not mind which dungeon they play can let the server choose. It takes one that the whole party can go into, at the first difficulty. The first one that they finish each day also gives the `randomRewards` of that dungeon.

- Open it like any other, with the word `random`: `/storynpcs dungeon open random @p`, or in a conversation.
- `inRandom: false` keeps a dungeon out of it.
- The setting `dungeons.random` turns it off for the whole server.

This brings new players together with those who have seen everything: the bonus is a reason to play the old dungeons again.

## How many copies there are

`dungeons.maxCopies` (10) is for the whole server, `maxCopies` in the file for one dungeon. The lower one counts. Parties who find no free copy wait in line, first come, first served.

A copy is built a little at a time, so that the server stays fast. A small one is there in a second or two; a very large one takes longer, and players see how far it is. An empty copy ends after five minutes (`dungeons.emptySeconds`).

After a crash or restart, everybody who was in a dungeon finds themselves where they went in. That run is over, and no chest was used.

## Use dungeons elsewhere

- **Quests and boards**: the objective `FINISH_DUNGEON` has the dungeon as its `target`, or `storynpcs:sunken_crypt#hard` for that difficulty or a harder one, or `*` for any dungeon.
- **Conditions**: `DUNGEON` asks how often a player has finished it, for NPCs, conversations, titles and other dungeons.
- **Conversations**: the action `OPEN_DUNGEON` opens the window, with the dungeon or `random` as its `target`.
- **Rankings**: a ranking board can list who has finished the most dungeons.
- **Scenes and commands**: `started`, `won` and `lost` can each play a [scene](SCENES.md) and run commands.
- **Zones**: a dungeon that somebody in a [zone](ZONES.md) opens is saved with that zone, building included.
- Other mods can listen to `DungeonEvent` in the API.

```yaml
objectives:
  - {id: "crypt", type: FINISH_DUNGEON, target: "storynpcs:sunken_crypt#hard", requiredCount: 1}
conditions:
  - {type: DUNGEON, target: "storynpcs:sunken_crypt", operator: ">=", value: "3"}
```

## The file

Dungeons are files in `world/storynpcs/definitions/dungeons/`. The building is beside it, as `storynpcs/sunken_crypt.schem`, with `.nbt` for the monsters and pictures in it. A finished file to copy: [the Sunken Crypt](examples/sunken_crypt.yaml).

All places count from the corner of the land where the dungeon is built. `/storynpcs dungeon where` says yours. They never change, however large the building gets.

| Field | Default | |
|---|---|---|
| `name`, `about` | | what players read |
| `enabled` | `true` | `false`: nobody can go in |
| `minPlayers`, `maxPlayers` | 1, 5 | |
| `conditions` | | every member of the party has to meet them |
| `price`, `priceItem` | 0, emeralds | what each player pays at the door |
| `maxCopies` | 0 | [how many copies](#how-many-copies-there-are). 0: as many as the server allows |
| `inRandom` | `true` | [a random dungeon](#a-random-dungeon) can be this one |
| `sky` | `NIGHT` | or `DAY`: what is above a building without a roof |
| `music` | | a sound that plays all the time |
| `color` | `PURPLE` | of the bar: `PINK`, `BLUE`, `RED`, `GREEN`, `YELLOW`, `PURPLE`, `WHITE` |
| `corner` | | where the building begins. Saving the building sets it |
| `arrival` | | where players arrive |
| `rooms` | | [what happens](#rooms). Without any, all enemies in the building have to be beaten |
| `people` | | NPCs who stand there: `npc`, `at`, `fromDifficulty`, and `counts` (`IF_HOSTILE`, `YES`, `NO`): whether they must be beaten. Saving the building sets who and where |
| `difficulties` | one | [how hard it is](#difficulties) |
| `growth` | 50, 10, 0, 10 | `countPercent`, `healthPercent`, `damagePercent`, `maxPlayers` |
| `rules` | | what is allowed inside, as for [regions](REGIONS.md) |
| `chest`, `rewards`, `chests`, `reset`, `playWithoutChests` | | [the chest](#the-chest-and-the-daily-limit) |
| `randomRewards` | | the bonus of [a random dungeon](#a-random-dungeon) |
| `started`, `won`, `lost` | | `text`, `sound`, `scene`, `commands`. In commands, `%x%`, `%y%` and `%z%` are the place where players arrive |

## Commands

For every player:

| Command | What it does |
|---|---|
| `/storynpcs dungeon come`, `stay` | answers the party: I come along, or I stay here |
| `/storynpcs dungeon leave` | goes home, out of a dungeon or out of the line. Once more, at home: gives it up, to go into another one |
| `/storynpcs dungeon return` | goes back into the dungeon where the party still is |

For whoever builds and runs them:

| Command | What it does |
|---|---|
| `/storynpcs dungeon list`, `info <dungeon>` | all of them, or one with its rooms and what is still missing |
| `/storynpcs dungeon status` | who plays, who waits, and which buildings are open |
| `/storynpcs dungeon open <dungeon or random> [players]` | shows them its window |
| `/storynpcs dungeon try <dungeon> [difficulty]` | plays it alone, without price, chests or rewards |
| `/storynpcs dungeon goto <player>` | goes to a player in a dungeon |
| `/storynpcs dungeon skip [player]` | goes on to the next room |
| `/storynpcs dungeon end <player> <won, lost or cancel>` | ends the dungeon of that player |
| `/storynpcs dungeon reset <players> <dungeon>` | they begin again: chests, times and difficulties |
| `/storynpcs dungeon new`, `edit <dungeon>` | opens the editor |
| `/storynpcs dungeon create <name>` | makes a small one that works at once |
| `/storynpcs dungeon capture marked <name>` | makes one of what you marked with the region wand |
| `/storynpcs dungeon capture from <corner> <other corner> <name>` | the same, with two corners |
| `/storynpcs dungeon build <dungeon>`, `save [dungeon]`, `close <dungeon>` | [the building](#the-building) |
| `/storynpcs dungeon where` | your place, as the file counts it |
| `/storynpcs dungeon enable`, `disable`, `delete <dungeon>` | |
| `/storynpcs dungeon set <dungeon> <path> <value>` | changes one value |
| `/storynpcs dungeon add <dungeon> <path> <value>`, `remove <dungeon> <path>` | adds to a list, or takes something out |

A path is the way through the file, with entries counted from 1: `rooms.2.enemies.1.count`. The game suggests paths and values while you type. In the building, `here` is where you stand, `looking` is the block that you look at, and `marked` is what you marked with the region wand:

```
/storynpcs dungeon add storynpcs:crypt rooms defeat minecraft:zombie 5 minecraft:skeleton 2
/storynpcs dungeon add storynpcs:crypt rooms use looking minecraft:tripwire_hook
/storynpcs dungeon add storynpcs:crypt rooms hold 30 marked minecraft:zombie 10
/storynpcs dungeon set storynpcs:crypt rooms.2.checkpoint here
/storynpcs dungeon add storynpcs:crypt rooms.2.opens marked
/storynpcs dungeon add storynpcs:crypt difficulties hard
/storynpcs dungeon add storynpcs:crypt rewards item minecraft:emerald 5
/storynpcs dungeon set storynpcs:crypt chests 3
```

## Settings

The section `dungeons` of the [settings](../CONFIGURATION.md) is for the whole server: how many copies there can be, whether the journal opens every dungeon, whether there is a random one, how long players have to answer, to look around at the end and to come back, what is shown on the screen, and how fast copies are built. `guide.journalDungeons` is for the page in the journal.

Only somebody with the permission `storynpcs.admin` can add commands that the server runs.

## When something does not work

- **"Not finished yet".** The dungeon has no building. `/storynpcs dungeon build <dungeon>`, and then save it.
- **A room does not begin.** Nobody has walked into its area. Look at the area in the editor, or type `/storynpcs dungeon where` in the building. `/storynpcs dungeon skip` goes on.
- **A room does not end.** Somebody is still to be beaten. The last enemies glow; an NPC who only looks angry gets `counts: NO`.
- **Monsters are missing.** On Peaceful there are none, so a dungeon with monsters stays closed.
- **"The dimension of the dungeons is missing".** A data pack replaces the dimensions of the mod. The two are called `storynpcs:dungeons` and `storynpcs:dungeons_day`.
- **What you built is gone.** It was not saved, or closed with **Throw the changes away**. Earlier versions of the file and the building are in `/storynpcs history`.

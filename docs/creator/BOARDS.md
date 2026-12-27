# Quest boards: new tasks every day

A quest board gives players a reason to come back tomorrow. You write a few templates, such as "defeat 5 to 10 zombies or skeletons". Each player gets some of them by chance, can swap one that they do not like, and opens a chest after the last. The next day there are others.

- [Make a board in two minutes](#make-a-board-in-two-minutes)
- [What players see](#what-players-see)
- [What can come up: tasks](#what-can-come-up-tasks)
- [How many and how often](#how-many-and-how-often)
- [The chest](#the-chest)
- [Swapping](#swapping)
- [In a party](#in-a-party)
- [Where players find it](#where-players-find-it)
- [The file](#the-file)
- [Commands](#commands)
- [Settings](#settings)
- [When something does not work](#when-something-does-not-work)

You need operator level 2, or the permission `storynpcs.boards`.

## Make a board in two minutes

1. Open `/storynpcs hub`, choose **Quest boards** and click **New**. `/storynpcs board new` opens the same form.
2. Give it a name and press **Save**. It already has four kinds of tasks and a chest, so you can play it at once.
3. Take the block **Quest Board** from the creative tab **StoryNPCs** and place it. Right-click it with the **NPC Wand** and pick your board.
4. Click the block with an empty hand. That is what your players see.

One line in the editor is one task: click it to open it. **All** at the left shows the rarer options.

Without the editor: `/storynpcs board create Town Board`, and then `/storynpcs board open storynpcs:town_board`.

## What players see

- Their tasks, what each of them gives, how far they are, and how long it is until new ones come.
- **Take** begins a task. From then on it is an ordinary quest: in the tracker, with an arrow to the next step, and in the journal. It is done as soon as its goal is reached, and nobody has to walk back for the reward.
- **Swap** brings another task instead of one that they have not begun.
- **Give up** makes a begun task open again. What was done of it is lost.
- **Open chest**, when enough tasks are done.

Tasks count in the [ranking board](BLOCKS.md#ranking-board) "Quests completed" like every other quest.

## What can come up: tasks

A task is one of two things.

**One step**, with a target and an amount by chance. Every step of a [quest](QUESTS.md) works: defeat, collect, craft, fish, use a block, visit, talk, finish a [dungeon](DUNGEONS.md), escort and defend.

- **Or instead** (`otherTargets`): one of all the targets comes up. Tags such as `#minecraft:logs` and things from other mods work too.
- **Up to** (`mostCount`): the amount is anything from **How many** up to this.
- **Name** and **Text** can hold `@target` and `@count`: "Hunt: @target" becomes "Hunt: Spider".
- **More for more** (`rewardsGrow`): the rewards are for the smallest amount. For 5 to 10 zombies, who gets 10 also gets twice the reward.
- **Time limit**: who is too late can begin the task again.

**A whole quest**, just as you wrote it, with all its steps and rewards. Use it for a job that needs a story. For the board it does not matter whether players have done that quest before.

Both can have **conditions**, such as a level, so that a new player does not get the hunt for the witch. And both have a weight, **How often**: a task with 20 comes up twice as often as one with the usual 10.

A player gets the same template twice only when there are not enough others. With 3 tasks a day, write 6 or more, and each day looks different.

## How many and how often

| Field | Default | |
|---|---|---|
| `tasksPerPlayer` | 3 | up to 12 |
| `reset` | `DAILY` | `DAILY`, `WEEKLY` or `HOURS` |
| `resetHours` | 8 | for `HOURS`: every so many hours, counted from the beginning of the day |
| `sameForEveryone` | `false` | everybody gets the same tasks, for parties and races. Tasks with conditions still come only to those who meet them |
| `keepBegun` | `true` | a task that a player has begun stays until it is done, and takes the place of a new one |

A day begins at midnight UTC. The settings `days.timeZone`, `days.startHour` and `days.weekStart` change that for all boards. With `days.startHour` 4, players who are up late still finish the day before.

## The chest

Its rewards are the same as those of quests, also with a `chance` in percent, or with `pick: true` on several of them, so that each player chooses one. It opens after all tasks, or after the number in `tasksForChest`. Without rewards there is no chest.

A chest that somebody has earned and not opened is not lost: it waits, also when the next tasks are there.

## Swapping

| Field in `swap` | Default | |
|---|---|---|
| `most` | 3 | how often a player can swap until new tasks come. 0: never |
| `free` | 1 | how many of these cost nothing |
| `priceItem` | emeralds | what the others cost, such as `{itemId: "minecraft:gold_ingot"}` |
| `price` | 1 | how many of it |
| `rise` | 1 | how much more each further one costs |

## In a party

Kills, visits and talks count for all members nearby who do the same task, as with every quest. **Share** asks the members nearby to do a task together: they click **[Take it]** in the chat. For them it takes the place of a task that they have not begun, so nobody gets more tasks than others. See [parties](PARTIES.md).

## Where players find it

- The block **Quest Board**. More than one block can show the same board, and a town can have several boards.
- An answer in a conversation: **+ Quest, reward or action**, then **Opens a board**. In the file it is `{type: OPEN_BOARD, target: "storynpcs:town_board"}` in the `actions` of the answer.
- `/storynpcs board open <board> <players>`, from a command block or another mod.

**Conditions** of the board itself decide who can use it at all, such as only members of a guild.

## The file

Boards are files in `world/storynpcs/definitions/boards/`. A finished one to copy: [Town Board](examples/town_board.yaml).

| Field | Default | |
|---|---|---|
| `name` | | up to 48 characters |
| `about` | | stands above the tasks, up to 256 characters |
| `tasks` | | [what can come up](#what-can-come-up-tasks), up to 200 |
| `tasksPerPlayer`, `reset`, `resetHours`, `sameForEveryone`, `keepBegun` | | [how many and how often](#how-many-and-how-often) |
| `chest`, `tasksForChest` | | [the chest](#the-chest) |
| `swap` | | [swapping](#swapping) |
| `conditions` | | who can use it |
| `enabled` | `true` | `false`: nobody can open it, and players keep what they have |

And in each of the `tasks`:

| Field | Default | |
|---|---|---|
| `key` | | a short name that is there only once on this board. Players keep a running task as long as its `key` is there, so do not change it |
| `step` | | as in a [quest](QUESTS.md). `requiredCount` is the smallest amount |
| `otherTargets`, `mostCount` | | what else can come up |
| `quest` | | the id of a quest, instead of a `step` |
| `title`, `description`, `rewards`, `timeLimitSeconds` | | for a `step`; a `quest` has its own |
| `rewardsGrow` | `false` | |
| `weight` | 10 | 1 to 1000 |
| `conditions` | | who can get this task |

## Commands

| Command | What it does |
|---|---|
| `/storynpcs board list` | all boards |
| `/storynpcs board info <board>` | one of them, with its tasks |
| `/storynpcs board open <board> [players]` | opens it, for you or for others |
| `/storynpcs board reset <players> <board>` | gives them new tasks now, new swaps too |
| `/storynpcs board new`, `edit <board>` | opens the editor |
| `/storynpcs board create <name>` | makes a board with four kinds of tasks |
| `/storynpcs board enable`, `disable`, `delete <board>` | |
| `/storynpcs board set <board> <path> <value>` | changes one value |
| `/storynpcs board add <board> <path> <value>`, `remove <board> <path>` | adds to a list, or takes something out |
| `/storynpcs board accept` | takes the task that somebody shared. For all players |

All but the editor work from the console and in command blocks. A path is the way through the file, with entries counted from 1: `tasks.2.mostCount`. The game suggests paths and values while you type. These short forms save typing:

```
/storynpcs board add storynpcs:town_board tasks defeat minecraft:zombie,minecraft:wolf 5-10
/storynpcs board add storynpcs:town_board tasks bring minecraft:wheat 16-32
/storynpcs board add storynpcs:town_board tasks quest storynpcs:bounty_goblins
/storynpcs board add storynpcs:town_board tasks.1.rewards item minecraft:emerald 5
/storynpcs board set storynpcs:town_board tasksPerPlayer 4
```

The words for a task are `defeat`, `collect`, `bring`, `craft`, `fish`, `use`, `dungeon`, `talk` and `quest`. With `bring` the items are taken, with `collect` players keep them.

## Settings

The section `boards` of the [settings](../CONFIGURATION.md) is for the whole server: turn off boards, swapping, chests or sharing. The section `days` says when a new day and a new week begin.

Only somebody with the permission `storynpcs.admin` can add rewards that run commands.

## When something does not work

- **A player finished a task at once.** They had the items already. Turn on **Take the items away** (`consume: true`), or the same stack counts again the next day.
- **There are fewer tasks than there should be.** The player does not meet the conditions of the others, or a quest or its target does not exist any more.
- **"This board has no tasks. Its owner has to choose a quest board for it."** Right-click the block with the NPC Wand and pick one.
- **A change does not show.** New templates come up with the next tasks. `/storynpcs board reset @a <board>` brings them now, and players lose the tasks they have.

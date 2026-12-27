# Blocks: places that take part in your story

For authors of a world. You need operator rights (level 2) and creative mode.

All blocks are in the creative tab **StoryNPCs**. Place one, then right-click it with the **NPC Wand**
to open its settings. On blocks that do nothing for players, an empty hand works too. Settings take
effect when you press **Save**.

Players cannot break the blocks for authors, and nobody but operators can change them. The Mailbox and
the Carpentry Bench are normal wooden blocks that players can take down, so protect the area if that matters.

| Block | What it does |
|---|---|
| [Player Detector](#player-detector) | redstone signal while the right player is near |
| [Border](#border) | invisible wall that only some players get through |
| [Quest Location](#quest-location) | a place that quests know by name |
| [Mailbox](#mailbox) | players read and write mail |
| [Carpentry Bench](#carpentry-bench) | players craft your recipes, up to 4x4 |
| [Building Copier](#building-copier) | saves a part of the world as a building |
| [Building Site](#building-site) | puts up a building, by itself or by NPCs |
| [Scripted Block](#scripted-block-and-story-door) | looks like any block and runs your scripts |
| [Story Door](#scripted-block-and-story-door) | a door that opens only for the right players |
| [Ranking Board](#ranking-board) | shows the best players of the server |
| [Quest Board](#quest-board) | players pick up their tasks of the day |

**Invisible blocks.** The Border and the Quest Location are invisible, and players walk through them.
You see them while you hold the wand or the block itself. Blue lines show the space that a block has to
do with. Lost one? `/storynpcs blocks` lists all of them near you; click a line to go there.

**Conditions.** Several blocks ask who a player is. The conditions are the ones you know from
conversations: quest, faction, item, permission, time, level and score. A player has to meet all of them.

## Player Detector

Gives a redstone signal of 15 to all sides while a player is near.

- **Starts within** and **Stops beyond**: distances in blocks. Keep the second one larger, or the signal
  flickers when somebody walks along the edge.
- **Per direction** (under **All**): separate distances to the side and up, such as for one floor of a house.
- Players in spectator mode do not count.

## Border

An invisible wall, with the block at the bottom of its middle. It runs to your left and right as you place it.

- **Width** up to 64 and **Height** up to 256 blocks. Use several for a longer wall.
- **Who gets through**: without a condition, nobody. "Quest: completed" opens the way after a quest.
- **Message**: what a player reads who is held back.
- Players in creative mode, NPCs and mobs always get through. Ender pearls and chorus fruit do not help.
  Commands do: `/tp` puts a player behind it.

## Quest Location

Gives a place a name. Name the block `Old mill`, then give the quest the objective **Visit a place** with
the target `place:Old mill`. In a file:

```yaml
objectives:
  - id: find_mill
    type: VISIT_LOCATION
    target: "place:Old mill"
    requiredCount: 1
    description: "Find the old mill"
```

Capital letters make no difference. Several blocks with the same name are one place, which helps with odd
shapes. The block has to be in a loaded chunk, and it is as soon as the player is near.

## Mailbox

Opens the player's own mail, the same in every mailbox. Writing here costs nothing. If letters should cost
something, use an NPC with the role `POSTMAN`.

## Carpentry Bench

Players craft the recipes you made for StoryNPCs, 3x3 and 4x4. A list beside the bench shows them. A click
on a recipe lays it out from the inventory, with shift for as many as possible.

You make recipes in the game: right-click the air with the NPC Wand and choose **Recipes**.

- **Only the group**: a bench for the smith and another one for the baker, each with its own recipes. A
  recipe gets its group in the recipe editor, under **All**.
- **Recipe list** off: players have to find out the recipes.

## Building Copier

Saves what stands in the blue box, with the contents of chests, but without mobs.

1. Place the block beside the building.
2. Set the size, and where the box starts. East and south are plus, west and north are minus. Press **Save**
   and look at the blue lines.
3. Give it a name in small letters and press **Save the building**.

The file is `config/storynpcs/schematics/<name>.schem`, a Sponge schematic that WorldEdit reads too.
A box can be up to 128 blocks long on each side.

## Building Site

Puts up a building in the blue box: one that you copied, or [one that comes with the mod](BUILDINGS.md).

- **Built by**: *Itself* takes moments. *Builder NPCs* do it by hand: every NPC with the job `BUILDER`
  whose own building is empty comes from up to 48 blocks away. Several build together.
- **Starts**: when you press **Build now**, when a player who meets your conditions comes near, or with a
  redstone signal.
- It builds once. **Reset** makes it ready for the next time. What stands there stays.
- The building replaces what is in its place.

## Scripted Block and Story Door

Both look like whatever you choose, and players cannot tell. A click on them does what it should do in the
story, so only the wand opens their settings.

The **Story Door** needs no script:

- **Who can open it**: conditions, such as a quest or an item that serves as the key. The others read your
  message. NPCs and players in creative mode always get through.
- **Closes after**: seconds until it closes by itself.
- **Opens with redstone**: off at first, so that nobody gets in with a lever.

What scripts can do with both is in [Scripting](SCRIPTING.md#change-a-block-blockchange).

## Ranking Board

A board for the town square with the best players of your server. Click a wall to hang it there, or the ground
to stand it up. Right-click it with the NPC Wand to choose what it counts. Players click it for the whole list,
which also tells them their own place and what they are behind the next one.

**Ranks by:**

| Choice | Counts |
|---|---|
| Quests completed | different quests, each one once |
| NPCs beaten | victories over one NPC, such as a boss, or over all of them |
| Boss drops | different drops found of one boss, or of all of them |
| Titles | titles earned |
| Regions found | regions the player has been to |
| Level | the player level of your [settings](LEVELS.md) |
| Coins | how many [coins](COINS.md) somebody has in the wallet |
| Reputation | points with a faction |
| Scoreboard | any objective, so everything that the game, commands and other mods count |

- **Counts**: of all time, this month, this week or today. A week begins on Monday at midnight UTC, and
  everybody starts at zero again, so new players have a chance too. The [settings](../CONFIGURATION.md) `days.timeZone`,
  `days.startHour` and `days.weekStart` change that, together with daily quests and quest boards. The first week begins when you save
  the board. What a player had before that does not count.
- **Size**: 1, 3 or 5 blocks wide and high. A large board grows up from its block when it stands, and to all sides
  when it hangs. Clear the space first: where another block is, a click does not reach the board.
- **Players** on the board: up to 10. **Title** and **Title color**: an empty title takes one that fits, in the
  language of each player. **Glowing text** can be read at night.

**Scoreboards** make a board for almost anything. Two examples:

```
/scoreboard objectives add playtime minecraft.custom:minecraft.play_time "Time played"
/scoreboard objectives add race dummy "Harbour race"
```

For the first one, choose the objective `playtime` and write it as **Time, in ticks**. The game counts from the
moment you add the objective. For the race, let your finish line set the seconds of each runner, write it as
**Time, in seconds** and turn on **Lowest wins**. Names that begin with `#` are never shown.

**Who is shown.** Everybody who ever played here, also while they are away. Banned players are left out. In the
[settings](../CONFIGURATION.md#all-settings) (`rankings.*`) you can leave out operators too, change how often boards
refresh (every 60 seconds), and turn all boards off. A player who was last here
before the update to 1.8.0 may be missing until they come back. Victories, boss drops and titles are counted
since 1.8.0.

| Command | What it does |
|---|---|
| `/storynpcs ranking show <by> [target] [period]` | the first ten in the chat, such as `ranking show npc_defeats "storynpcs:goblin_chief" week` |
| `/storynpcs ranking hide <player>`, `unhide` | leaves a player out of all rankings, or not any more |
| `/storynpcs ranking refresh` | brings all boards up to date now |

The commands need operator level 2 or the permission `storynpcs.players`.

## Quest Board

Players click it and see their tasks of the day. The only setting is which board it shows. Make one first:
`/storynpcs hub`, **Quest boards**, **New**. More than one block can show the same board. See
[quest boards](BOARDS.md).

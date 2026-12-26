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

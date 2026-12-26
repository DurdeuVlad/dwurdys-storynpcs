# Zones: a whole village as one file

A zone is a piece of land with everything on it: the buildings, the NPCs, their conversations, quests, factions, shops and skins. One command puts it into a world, and one command saves your own.

- [Place the starter village](#place-the-starter-village)
- [Make it yours](#make-it-yours)
- [Save your own zone](#save-your-own-zone)
- [Share a zone](#share-a-zone)
- [What is in a zone file](#what-is-in-a-zone-file)
- [Good to know](#good-to-know)

You need operator level 2, or the permission `storynpcs.zones`.

## Place the starter village

Larkhill comes with the mod: a farming village with 14 villagers, a goblin camp to the east of it, and 8 quests that take a new player to about level 10. It needs 152 x 96 blocks of flat, dry land.

1. `/storynpcs zone find starter_village` looks for a good place within about 2000 blocks. Click **Build it here** in the answer. **Go and look** takes you there first.
2. Wait. Each step is in the chat. In land that nobody has visited the game has to make the land first, which takes the longest.
3. Click **Let new players start here** in the last message, if the village should be the spawn of your world. New players then arrive at the gate and look at the village.

If you know the place, stand where players should arrive, look the way they should look, and type `/storynpcs zone place starter_village`. On a slope, over water or where chests would be lost, the mod tells you so and builds only if you click **Build it here anyway**.

| Command | What it does |
|---|---|
| `/storynpcs zone list` | the zones you can place, and those in this world |
| `/storynpcs zone info <zone>` | what a zone is and what it brings along |
| `/storynpcs zone find <zone>` | looks for flat, dry land away from villages of the game |
| `/storynpcs zone place <zone> [<x> <y> <z> [north\|east\|south\|west]] [as <name>] [anyway]` | builds it. The position is where players arrive, the direction is where they look |
| `/storynpcs zone goto <name>` | takes you there |
| `/storynpcs zone spawn <name>` | new players start there |
| `/storynpcs zone remove <name>` | takes it away with its NPCs and quests, and puts the land back as it was |
| `/storynpcs zone save <name> <corner> <corner> [replace]` | saves your own, see below |

### The quests of Larkhill

Each quest shows one part of StoryNPCs, and its file starts with a line that says which.

| Quest | Given by | What to do |
|---|---|---|
| A Warm Welcome | Elder Maren | eat at the inn, ask the miller |
| Mice in the Mill | Wat | catch mice in the mill |
| Bread for Larkhill | Tilda | bring twelve wheat from the field |
| Eyes on the Hills | Captain Rowan | climb the watchtower |
| Thin Them Out | Pim | drive off five goblin scouts |
| Stolen Tools | Hilda | take three tools back from the raiders |
| Not Alone | Sister Anwen | find friends, or hire Bryn at the inn |
| The Bell of Larkhill | Captain Rowan | beat Chief Grub and bring the bell home |

Players can do all of it alone or in a [party](PARTIES.md). Kills count for the whole party, and everyone gets their own tools and their own bell.

## Make it yours

After placing, the village is made of ordinary files in `world/storynpcs/definitions/`. Nothing about it is special:

- Click an NPC with the NPC Wand to change its name, skin, words or strength.
- Edit quests and conversations in `/storynpcs hub`, or edit the files and type `/storynpcs reload`.
- Build and tear down what you like. The blocks are normal blocks.
- Every change can be undone, see [Undo a change](../getting-started.md#undo-a-change).

To keep your version for other worlds, save it as a zone of your own.

Tip for enemies: a weapon in the hand adds its damage to `attackDamage`, as it does for a player. A goblin with `attackDamage: 2` and a wooden sword hits for 5, and with an iron sword for 7. For new players, let enemies hold something harmless such as a bone, and turn off `defendAllies`, or one shout brings the whole camp.

## Save your own zone

1. Choose two opposite corners, for example with F3. The box must reach at least one block below the ground, better three, and above the highest roof.
2. Stand inside it, on the ground, where players should arrive. Look the way they should look.
3. Type `/storynpcs zone save my_town <corner> <corner>`, for example `/storynpcs zone save my_town 100 61 100 220 95 200`.

The file is `config/storynpcs/zones/my_town.zip` on the server. It holds the blocks with the content of chests, the NPCs, armor stands, pictures and animals that stand there, and all definitions and painted skins that those NPCs need: their conversations, the quests in them, factions, shops, travel places.

Look at it before you give it away: place it in a test world with `/storynpcs zone place my_town`. A box can have up to 512 blocks to a side and about one million blocks in all.

## Share a zone

Give the `.zip` file to somebody. They put it into `config/storynpcs/zones/` of their server or game, and `/storynpcs zone list` shows it at once, without a restart.

- **In a modpack**, ship the file in `config/storynpcs/zones/`.
- **In a data pack or a mod**, put the unpacked files into `data/<namespace>/zones/<zone name>/`.

Zones from others can run commands and scripts, with the rights of the server. `/storynpcs zone info <zone>` says when a zone does. Place such a zone only if you trust whoever made it.

### When names are already taken

NPCs and quests have ids such as `larkhill:maren`. If your world already has something else under one of these ids, or you add `as <name>`, everything in the zone gets the name of the placed zone in front, such as `larkhill_two:maren`, and all links between them are changed too. So two copies never share an NPC, and you can change one without the other.

## What is in a zone file

Unpack the `.zip`, change it with a text editor, and pack it again, or leave it as a folder of the same name in `config/storynpcs/zones/`. Larkhill is a good example to copy from: its [files](../../src/main/resources/data/storynpcs/zones/starter_village) have comments.

| File | What it is |
|---|---|
| `zone.yaml` | name, arrival, and which NPC stands where |
| `blocks.schem` | the blocks, in the format of WorldEdit (Sponge schematic, version 2) |
| `entities.nbt` | armor stands, pictures and animals; may be missing |
| `definitions/` | NPCs, conversations, quests, [regions](REGIONS.md) and more, in the same folders as in a world |
| `skins/<namespace>/` | painted skins as PNG files |

```yaml
formatVersion: 1
title: "Larkhill"
description: "A farming village below a goblin camp."
author: "StoryNPCs"
# The layer of blocks.schem that is level with the land outside.
ground: 3
# So many blocks around the zone, the land is made to rise or fall towards it. 0 to 32.
blend: 12
# Where players arrive. yaw 0 looks south, 90 west, 180 north, -90 east.
arrival: { x: 48.5, y: 4, z: 93.5, yaw: 180 }
people:
  - { npc: "larkhill:maren", x: 47.5, y: 4, z: 56.5, yaw: 0 }
  - { npc: "larkhill:odo", x: 57.5, y: 5, z: 22.5, yaw: 90 }
```

All positions, also those in the definitions, such as patrol points and travel places, count from the north-west corner of `blocks.schem`: x goes east, y up, z south. They become real ones when the zone is placed.

Blocks from a mod that is not installed are left out, and the message names them.

## Good to know

- Building uses the speed limit `schematic.build.blocks_per_tick` from the [settings](../CONFIGURATION.md) and stops while `schematic.build.enabled` is off.
- One zone is placed, saved or taken away at a time.
- If the server stops while a zone is going up, the half-finished zone is taken away at the next start and the land is put back.
- `zone remove` puts back every block that placing the zone changed, also where players built on it since. What they built in the free air above stays. What is in the chests of the zone is lost.
- `zone remove` also deletes the files of its NPCs and quests, with your changes to them. `/storynpcs history` brings them back. What players have done stays saved: a player who finished a quest has finished it when you place the zone again.
- Buildings of your own that a Building Site or a builder in your zone puts up are not in the file. Copy them from `config/storynpcs/schematics/` as well.

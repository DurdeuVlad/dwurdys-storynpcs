# Zones: a whole village as one file

A zone is a piece of land with everything on it: the buildings, the NPCs, their conversations, quests, factions, shops and skins. One command puts it into a world, and one command saves your own.

- [Place the starter village](#place-the-starter-village)
- [Merrowhaven, a town for level 10 and up](#merrowhaven-a-town-for-level-10-and-up)
- [Karrowmoor, a mining town for level 16 and up](#karrowmoor-a-mining-town-for-level-16-and-up)
- [Sorrelwick, a frozen village for level 20 and up](#sorrelwick-a-frozen-village-for-level-20-and-up)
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

## Merrowhaven, a town for level 10 and up

The second place that comes with the mod is a harbour town with a market, a lake with a ship and a lighthouse, a wall with a gate, and a gang in an old toll house. It is where players go after Larkhill, and a place for a whole server to meet. It needs 176 x 104 blocks of flat, dry land: `/storynpcs zone find market_town`, then click **Build it here**.

It works without Larkhill, and without any setup. Players should be about level 10 and have iron armor for the last four quests.

| Quest | Given by | What to do |
|---|---|---|
| Market Day | Reeve Isolde Marr | read the quest board beside the town hall |
| Something for the Pan | Nessa | catch three fish from the pier |
| Barrels for the Boats | Garrick | make two barrels |
| Before the Fog | Maud | ring three bells in 90 seconds |
| The Late Wagon | Sergeant Corin | bring a peddler to the market, past two ambushes |
| Hold the Gate | Sergeant Corin | stand with the sergeant against three waves |
| The Toll King | Reeve Isolde Marr | beat Vask, a boss with three phases |
| A Name on the Board | Piers | find your own name on a ranking board |

After the story the town goes on:

| What | Where | How it works |
|---|---|---|
| Town work | [quest board](BOARDS.md) beside the town hall | new tasks every day, others for each player |
| Bounties | quest board inside the gate | new every week, the same for everybody |
| Toll Day | [event](EVENTS.md), on some evenings | the gang raids the town. When it wins, nobody trades until players drive it out |
| The Caravan from the East | event, every hour | walk with Zahra to the market. While the last caravan arrived, her stall is open |
| The Winter Fire | event, every morning in the game from 20 December to 6 January | bring coal, then keep the cold away |
| Six [titles](TITLES.md) | page **Titles** of the journal | one of them is a secret |
| Three [ranking boards](BLOCKS.md#ranking-board) | beside the town hall | most quests this week, most victories over Vask, most titles |

Events begin only when players are near. To see one now, type `/storynpcs event start merrowhaven:toll_day` (or `caravan`, or `winter_fire`).

**Protection.** The town is a [region](REGIONS.md) where only operators can build and where monsters, explosions and fights between players are off. To let everybody build, type `/storynpcs region rule merrowhaven:town BUILD default`. The toll house has a region of its own, `merrowhaven:toll_house`. Its levels decide how strong the gang there is.

**Too hard, too easy, too often?** Each of these is one line in a file, or a field in `/storynpcs hub`:

- The boss: `maxHealth` in `npcs/vask.yaml`. It grows by itself when more players fight.
- The gang: `minLevel` and `maxLevel` of the region `merrowhaven:toll_house`.
- The raid: `chancePercent` in `events/toll_day.yaml`, or `/storynpcs event disable merrowhaven:toll_day`.

## Karrowmoor, a mining town for level 16 and up

The third place that comes with the mod is where players earn money and spend it: a mining town at the foot of a hill, with two [party dungeons](DUNGEONS.md) under it, two [blacksmiths](BLACKSMITH.md), an [auction hall](AUCTIONS.md) and prices in [coins](COINS.md). It needs 144 x 128 blocks of flat, dry land: `/storynpcs zone find mining_town`, then click **Build it here**.

It works without Larkhill and Merrowhaven, and without any setup. Players should be about level 16, with iron armor and an enchanted iron sword. One player can finish everything on Normal, more players meet more enemies.

| Quest | Given by | What to do |
|---|---|---|
| Paid in Coin | Hedda Vane, the steward | talk to the paymaster and get your first coins |
| A Better Edge | Ulla | bring something to +1 |
| Going Once | Silas Crane | look at the auction, then ask the outfitter what sells best |
| Lamps for the Deep | Jonas | make four lanterns |
| The Missing Shift | Hedda Vane | find Nils in the Old Shaft |
| The Master's Price | Haldor | defeat five of the hollow ones below |
| The Last Smith | Haldor | beat Orrin Karrow in the Ember Vault |
| Deeper | Captain Ebba | finish the Ember Vault on Hard |

**The two dungeons.** Captain Ebba stands at the end of the tunnel and opens both. Every party gets its own copy, and nobody dies in there: whoever is beaten goes back to the last checkpoint.

| | The Old Shaft | The Ember Vault |
|---|---|---|
| Players | 1 to 4 | 1 to 5 |
| Rooms | 4, about 5 minutes | 7, about 10 minutes |
| What it shows | a lever that opens bars, a boss, somebody to find | a key and its lock, a place to hold, a bridge over lava, a wait until the gate opens, a boss with three phases |
| Difficulties | one | Normal, Hard and Ember, each one after the one before |
| Chests | 3 a day for each player | 3 a day for each player |

**Where the money goes.** Tobias Quill changes emeralds and gold into coins and keeps a bank. Ulla brings gear up to +3, and it always works. Haldor goes on to +9 for players who have finished The Master's Price: up to +6 a failed try costs only the price, and from +7 on the piece can lose a level. An **Everhot Ember** protects it. Embers come from both dungeons and from the chest of the quest board. Garrod goes along as a companion for 25 coins a day. Jonas and Marthe sell gear and food.

After the story the town goes on:

| What | Where | How it works |
|---|---|---|
| Mine work | [quest board](BOARDS.md) beside the steward | new tasks every day, others for each player, paid in coins |
| Wherever you need somebody | Captain Ebba | a random dungeon, with extra coins once a day |
| Five [titles](TITLES.md) | page **Titles** of the journal | the hardest one asks for the Ember Vault on Ember |
| Three [ranking boards](BLOCKS.md#ranking-board) | beside the way to the mine | most dungeons, most coins, most victories over Orrin Karrow |

**Protection.** The town is a [region](REGIONS.md) where only operators can build and where monsters, explosions and fights between players are off. To let everybody build, type `/storynpcs region rule karrowmoor:town BUILD default`.

**One market for the server.** Silas shows what players sell at every auctioneer of the market `main`. Give the auctioneers in your other towns the same market, and all of them show the same things.

**Too hard, too easy, too generous?** Each of these is one line in a file, or a field in `/storynpcs hub`:

- The bosses: `maxHealth` in `npcs/last_smith.yaml` and `npcs/broodmother.yaml`.
- How strong everybody in a dungeon is: `level` and the percents of each difficulty in `dungeons/ember_vault.yaml`, `level` in `dungeons/old_shaft.yaml`.
- What a dungeon pays: `rewards` and `chests` in the same files.
- What an upgrade costs, and its chance: `steps` in `npcs/ulla.yaml` and `npcs/haldor.yaml`.

## Sorrelwick, a frozen village for level 20 and up

The fourth place that comes with the mod is about a village that changes. In Sorrelwick it has been winter for seven years. Whoever ends it sees the spring from then on, while the next player beside them still walks through snow. It needs 128 x 128 blocks of flat, dry land: `/storynpcs zone find frozen_village`, then click **Build it here**.

It works without the other places, and without any setup. Players should be about level 20, with iron or diamond armor and a good weapon. One player can finish everything, and the boss grows with every player who fights along.

| Quest | Given by | What to do |
|---|---|---|
| The Longest Winter | Sunniva Hale, the reeve | get warm at the inn and ask Dorrit what she thinks |
| The Silent Bell | Odalric, the bell ringer | find out why the bell sounds wrong |
| After Closing Time | Dorrit, the innkeeper | find out where Ansgar, the clockmaker, goes after 22:00 |
| Something Green | Elsie | bring her a flower |
| Three Stones | Yrsa | read the old stones around the village |
| The Ones Who Walked Out | Harl | put six of the Stilled to rest |
| The Winter That Stayed | Sunniva Hale | beat Isbrand in the ring of stones |
| First Bell | Odalric | decide with Ansgar what happens at the pond, then ring the bell |
| An Evening Out | Sunniva Hale | sit with everybody at the inn between 18:00 and 22:00 |

**What it shows, and where to look it up.** Each of these is in a file with comments, ready to copy:

| Part of the mod | In Sorrelwick | File |
|---|---|---|
| [Changing places](SITES.md) | winter, spring, and a spring with a stone at the pond, all on the same ground | `sites/village.yaml` |
| NPCs that belong to one look | nine villagers twice, once in winter clothes and once in spring clothes | `npcs/sunniva_in_winter.yaml` and `npcs/sunniva.yaml` |
| [Cutscenes](SCENES.md) | the arrival, and the snow that goes away before the eyes of the player | `scenes/first_bell.yaml` |
| [Daily routines](ROUTINES.md) | work by day, the inn at 18:00, home at 22:00. Ansgar goes to the pond instead, with a lantern | `npcs/ansgar_in_winter.yaml` |
| [Skill checks](CHECKS.md) | Persuasion, Nerve and Winter Lore, each with its own bonuses | `checks/`, and the answers in `dialogues/odalric_in_winter.yaml` |

No quest hangs on a roll of the dice: every check that matters has another way round, or can be tried again after a few minutes.

**Two endings.** Before the bell rings, the player decides with Ansgar what happens to Linnea. Both endings give the same rewards and a title of their own, and they change who lives in the village afterwards.

**Friends together.** Every player sees the look of their own story, and all of them always see each other. The Cold Acre with its enemies and the boss looks the same for everybody, so a player who has finished can help one who has not.

After the story, the [quest board](BOARDS.md) on the square has new tasks every day, and Isbrand comes back for those who want the title **Winter's End**.

**Protection.** The village is a [region](REGIONS.md) where only operators can build and where monsters, explosions and fights between players are off. To let everybody build, type `/storynpcs region rule sorrelwick:village BUILD default`.

**Show a player the winter again**, for a picture or a test: `/storynpcs site show <player> sorrelwick:village winter`, and `auto` to go back to their own story.

**Too hard, too easy?** Each of these is one line in a file, or a field in `/storynpcs hub`:

- The boss: `maxHealth` in `npcs/isbrand.yaml`.
- The Stilled: `attackDamage` in `npcs/stilled.yaml` and `npcs/stilled_archer.yaml`.
- The dice: `difficulty` of an answer in `dialogues/`, and the bonuses in `checks/`.

## Make it yours

After placing, a zone is made of ordinary files in `world/storynpcs/definitions/`. Nothing about it is special:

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

Unpack the `.zip`, change it with a text editor, and pack it again, or leave it as a folder of the same name in `config/storynpcs/zones/`. The places of the mod are good examples to copy from: the files of [Larkhill](../../src/main/resources/data/storynpcs/zones/starter_village), [Merrowhaven](../../src/main/resources/data/storynpcs/zones/market_town), [Karrowmoor](../../src/main/resources/data/storynpcs/zones/mining_town) and [Sorrelwick](../../src/main/resources/data/storynpcs/zones/frozen_village) have comments that say what each one shows.

| File | What it is |
|---|---|
| `zone.yaml` | name, arrival, and which NPC stands where |
| `blocks.schem` | the blocks, in the format of WorldEdit (Sponge schematic, version 2) |
| `entities.nbt` | armor stands, pictures and animals; may be missing |
| `definitions/` | NPCs, conversations, quests, [boards](BOARDS.md), [events](EVENTS.md), [dungeons](DUNGEONS.md) with their buildings, [titles](TITLES.md), [regions](REGIONS.md) and more, in the same folders as in a world |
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

# Dwurdy's StoryNPCs (`storynpcs`)

**Put real characters in your Minecraft world: NPCs with a name, a skin, branching conversations, quests, shops, factions and jobs.** Build them in game with editors and wands, or write them as YAML files that live in the world folder. Both ways produce the same files, so a whole town can ship with your server or modpack.

Minecraft 1.20.1, Forge 47.1.10 or newer (or NeoForge 47.1), Java 17. This branch is the 1.20.1 line; the `main` branch is for Minecraft 1.21.1. Install it on the server and on every client. It needs no other mod.

[CurseForge](https://www.curseforge.com/minecraft/mc-mods/storynpcs) · [Getting started](docs/getting-started.md) · [Changelog](CHANGELOG.md) · [Report a problem](docs/reporting-problems.md)

## Try it in a minute

As an operator, on dry open ground:

```
/storynpcs quickstart
```

You get a small scene to play: a guard captain with a goblin bounty, a merchant with a shop and an errand, a sword for hire who follows you once paid, and the goblins. You also get the wands to edit all of them. `/storynpcs quickstart remove` cleans the scene up again.

## A finished village in one command

```
/storynpcs zone find starter_village
```

finds flat land and offers to build **Larkhill** there: a farming village with its own buildings, 14 villagers, a goblin camp with a boss, and 8 quests that take a new player to about level 10, alone or in a party. Make it the spawn of your world with one click, and change everything about it, because it is made of ordinary NPCs, files and blocks. If you do not like it, one command takes it away and puts the land back.

For players who are past that, `/storynpcs zone find market_town` builds **Merrowhaven**: a harbour town with quest boards, a raid, a caravan and a winter feast, titles, ranking boards, and 8 quests that end with a boss in the hills.

And for those who want to earn something, `/storynpcs zone find mining_town` builds **Karrowmoor**: a mining town where work is paid in coins, with two party dungeons, two blacksmiths, an auction hall, and 8 quests that lead down to the last smith of the mine.

The newest one is about choices: `/storynpcs zone find frozen_village` builds **Sorrelwick**, a village where winter has stayed for seven years. Nine quests, a boss and a decision later it is spring, for you alone, while the player beside you still walks through snow. The villagers have a day of their own, from the first bell to the evening at the inn.

The same commands save a piece of your own world, with its NPCs, quests and buildings, as one file that you can share. See [zones](docs/creator/ZONES.md).

## What you can build

- **Conversations** that branch, remember, and react to quests, faction standing and items. Options can start quests, open the shop, give items or run commands. Write them in game like a script, look at the whole talk on a map, and try it before you save.
- **Quests**: kill, gather, deliver, craft, fish, visit, talk-to and use-a-block objectives, against the clock if you like, with item, XP, faction, command and mail rewards. Rewards can come by chance, or players pick one of several. One-time, repeatable, daily or weekly. See the [quest guide](docs/creator/QUESTS.md). A tracker on the player's screen follows progress and points an arrow at the next step, a journal lists every quest, boss and place that is open to the player, and the mark over an NPC's head shows each player their own next step.
- **Shops, banks, travel points and mail**, opened by talking to an NPC.
- **Coins**: money with a wallet. Anything can cost coins, and any quest, chest or enemy can give them. Your server gives them their name. See [coins](docs/creator/COINS.md).
- **Auctioneers**: players sell to each other, for a price and a time that they choose, with a search and a small fee. Sellers are paid while they are away. See [auctioneers](docs/creator/AUCTIONS.md).
- **Scripts** in JavaScript that make an NPC talk, walk, fight and run commands. Start from the [scripting guide](docs/creator/SCRIPTING.md) and its example.
- **Companions** that players hire for a daily wage. They follow, fight beside their owner and defend them.
- **Factions** with standing per player. Below the hostile line, that faction attacks on sight.
- **Jobs and behaviour rules** for guards, bards, healers, farmers, builders, spawners and more, with no code.
- **Parties**: do quests together, see your friends' health and progress on the screen, and get your own drops from a boss. Parties of FTB Teams work too. See [parties and shared loot](docs/creator/PARTIES.md).
- **Boss fights**: phases, attacks with a warning mark on the ground, helpers, and a boss that grows with the number of players and starts over when all are gone. Start from a finished one. See [boss fights](docs/creator/BOSSES.md).
- **Levels and regions**: NPCs with a level and a rank, in colors that show how strong they are for you, and named parts of the world with their own levels, music and rules. See [levels](docs/creator/LEVELS.md) and [regions](docs/creator/REGIONS.md).
- **Quest boards**: you write a few templates, such as "defeat 5 to 10 zombies or skeletons", and each player gets some of them every day, swaps one, shares one with the party, and opens a chest after the last. See [quest boards](docs/creator/BOARDS.md).
- **World events**: raids, caravans, world bosses and holidays that begin by the clock, by chance or when players come near, grow with the number of players, reward everybody who helped, and leave the village occupied when they are lost. See [world events](docs/creator/EVENTS.md).
- **Party dungeons**: you build a dungeon once, and every party gets its own copy of it, with rooms, keys, checkpoints, difficulties, a time limit and a chest for each player. Too many parties? They wait in line. Or players let the server choose a dungeon, for a daily bonus. See [party dungeons](docs/creator/DUNGEONS.md).
- **Blacksmiths**: an NPC that upgrades gear from +1 to +9 for a price. You choose the cost, the chance and what a failed try does; by default nothing ever breaks. See [blacksmiths](docs/creator/BLACKSMITH.md).
- **A world that remembers**: after a quest one player sees the burned village rebuilt, with other people in it, while a new player still sees the ruins. Both see each other. See [changing places](docs/creator/SITES.md).
- **Daily routines**: an NPC opens its shop at 8, sits in the tavern at 18 and sleeps in its bed at 22, and players see it walk there. Closed is closed. See [daily routines](docs/creator/ROUTINES.md).
- **Titles**: words such as "Goblinbane" that players earn from quests or by what they did, and wear above their name. See [titles](docs/creator/TITLES.md).
- **Skill checks**: an answer in a conversation can need a roll of the dice, helped by what the player is good at, with one line for success and one for failure. You make the skills, such as Persuasion, and say what helps: levels, friends in a faction, finished quests, or the skills of Lifepath. See [skill checks](docs/creator/CHECKS.md).
- **One editor for everything about an NPC**, with a live preview and a Simple mode for the common settings. New NPCs can start as a villager, shopkeeper, quest giver, guard, enemy, boss or companion.
- **Everything in one list**: right-click the air with the NPC Wand for the NPCs around you, travel places, spawners, wild NPCs, scenes, recipes and player data, each with its own editor.
- **Scenes and cutscenes**: several NPCs that talk, walk, fight and wave on cue. Write them line by line and press Play. Add a camera, and players see the scene as a cutscene, with subtitles and a key to skip. See [scenes](docs/creator/SCENES.md).
- **Voices**: lines in a bubble over the head when clicked, now and then, or in a fight, and your choice of sounds.
- **NPCs for some players only**: hide an NPC, or let it turn players away, until they finish a quest, reach a level, earn a faction's trust and more.
- **Animations you make in the game**: pose the figure with the mouse, add the next pose, press Play. NPCs play them while they stand, walk, talk, fight or work, or as an answer in a conversation. 21 come with the mod, from waving to a somersault.
- **Looks**: paint an NPC's skin in the game, directly on the figure, and every player sees it. Or use any texture from a resource pack, a Minecraft player's skin, or a skin linked from the web. Or any mob of the game and of your mods, with its breeds and colors. Humans can be dwarfs, elves or brutes with their own proportions.

## For server owners and pack makers

- Everything is a file in `world/storynpcs/definitions/`. Edit it while the server runs, then `/storynpcs reload`. Files are checked first, and a broken file is reported by name instead of being loaded.
- **Undo for everything you make**: the last 20 versions of every file are kept, with who changed it and what is different. Bring back an earlier version, or something that was deleted, with one click or from the server console.
- All in-game text can be translated through a language file. A few technical editor messages and definition diagnostics are English only.
- MIT licensed: put it in any modpack, public or private, without asking.
- **Works with Lifepath**: conversations, NPCs and quests can ask for a skill level, a species or a specialization of [Lifepath](https://www.curseforge.com/minecraft/mc-mods/lifepath), and give skill XP. Trainers teach skills for a price. It is optional. See the [Lifepath guide](docs/creator/LIFEPATH.md).
- **Works with Farmer's Delight**: NPCs cook at the cooking pots of [Farmer's Delight](https://www.curseforge.com/minecraft/mc-mods/farmers-delight), fill up their own shop with the meals, or cook for you out of your chests. Farmers look after its tomatoes and rice, and quests can ask for a cooked meal. It is optional. See the [Farmer's Delight guide](docs/creator/FARMERS_DELIGHT.md).
- **Works with Iron's Spells 'n Spellbooks**: NPCs cast its spells in a fight and sell its scrolls, and quests can ask for spells and give scrolls. It is optional. See the [Iron's Spells guide](docs/creator/IRONS_SPELLS.md).
- **Settings without code**: the rules of a server are in `serverconfig/storynpcs-server.toml` in the folder of the world, and a modpack can ship its own. `/storynpcs config` lists them, explains them and changes them while the server runs. See [settings](docs/CONFIGURATION.md).
- **Coming from CustomNPCs?** `/storynpcs import customnpcs` brings over the NPCs standing in your world and your clones, dialogs, quests, factions, shops, travel places, recipes, scenes and scripts, and the progress and bank items of your players. It shows first what will come over and what will not, and it never changes your CustomNPCs files. See the [migration guide](docs/creator/MIGRATION_GUIDE.md).

## For mod developers

Forge events for quests, dialogue and NPCs, a typed Java API (`StoryNpcsApi`) and bounded scripting hooks. Every change, from a command, a screen, the API or a script, goes through one service that checks permissions and revisions. See [Business.md](Business.md) for the domain, [Decision.md](Decision.md) for the design decisions and [Milestones.md](Milestones.md) for progress.

```bash
./gradlew test               # unit and integration tests
./gradlew runGameTestServer  # tests in a live server world
./gradlew build              # the mod jar, in build/libs
```

## What is not claimed

StoryNPCs covers most of what CustomNPCs does, but it is **not a verified drop-in replacement**. Its behaviour has not been compared side by side with CustomNPCs, so the project's own parity gate stays `BLOCKED` and the rows stay `UNVERIFIED_TARGET_RUNTIME`. Measured server performance, known limits and intentional differences are in the [release notes](docs/RELEASE-NOTES.md) and the [parity roadmap](docs/CUSTOMNPCS_PARITY_ROADMAP.md).

## License

StoryNPCs is MIT licensed: see [LICENSE](LICENSE).

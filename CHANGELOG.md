# Changelog

All notable changes to Dwurdy's StoryNPCs are documented here.
Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/);
versions follow [Semantic Versioning](https://semver.org/).

## [1.10.1+mc26.1.2] - Unreleased

### Fixed

- Servers with many NPCs were slower since 1.10.0, also in worlds without any changing place. Every NPC asked for the
  list of changing places at each block around it, many times per tick. The question is answered at once now.

## [1.10.0+mc26.1.2] - Unreleased

For Minecraft 26.1.2. Everything of 1.10.0 for Minecraft 1.21.1. The connections to Lifepath, Iron's Spells 'n Spellbooks
and Farmer's Delight still do nothing here, because none of the three has a version for 26.1.2 yet. The server and all
players need this version. Worlds from 1.9.0 open as they are.

### Added

- **Changing places: a world that remembers.** After a quest, one player sees the burned village rebuilt with other
  people in it, while a new player beside them still sees the ruins. The blocks are real for whoever sees them: they
  walk on the floors, open the doors, and arrows stick in the walls. Players always see each other. Any condition can
  decide who sees what, and conversations and commands can change it. See the
  [guide to changing places](docs/creator/SITES.md).
- NPCs can belong to one version of a place. They come and go with its walls, and find their way through doors and over
  floors that do not exist in the world.
- Looks are built in a place of their own, a copy at the same coordinates, so nothing in the world is touched. Every
  saved version can be brought back.
- `/storynpcs site`, a page **Changing places** in `/storynpcs hub`, a button for the region wand, the permission
  `storynpcs.sites`, and the section `sites` of the [settings](docs/CONFIGURATION.md).
- **Cutscenes.** A scene can have a camera: players see it from here and there, with black bars and subtitles, instead of
  from where they stand. Stand where the camera should be, look, and press one button for each shot; the camera flies
  between them, or follows an NPC. You choose who sees it: everybody near, one player, or their party. Players can hold
  a key to skip, take no damage meanwhile, and can turn cutscenes off for themselves. See the
  [guide to scenes](docs/creator/SCENES.md).
- `/storynpcs scene camera` and `/storynpcs scene skip`, and `/storynpcs scene start <scene> for <players>`. The
  settings of the server are in the section `scenes`.
- **Daily routines.** An NPC can do different things at different times of the day: open the shop at 8, sit in the tavern at
  18, sleep at 22. Players see it walk there, take a free chair and lie down in a bed. NPCs that you have made stay as
  they are until you give them a routine.
  - Set one up in the NPC editor under **Daily routine**, with `/storynpcs npc routine`, or in the file. One click gives
    a usual day.
  - Chairs, sofas and benches of Create, Another Furniture, Handcrafted and Macaw's Furniture work without setup.
  - A shop, a bank and other services can be closed out of hours, and players read when to come back.
  - Parts of the day can be for rain or for some days of the week, and have their own small talk, conversation,
    animation, skin and item in the hand.
  - NPCs walk while a player is near. Otherwise they are there at once, also from parts of the world that are not loaded.
  - The section `routines` of the [settings](docs/CONFIGURATION.md) turns routines off for the whole server and says how
    near a player must be to see an NPC walk.
  - The [guide](docs/creator/ROUTINES.md) has a grocer to copy.
- The condition **Time of day** takes times of the clock, such as `18:00..22:00`.
- **Skill checks.** An answer in a conversation can need a roll of the dice, helped by what the player is good at, with
  one line for success and one for failure. The answer shows the chance, such as `[Persuasion 60%]`, and what helps. The
  dice roll on the screen, and a click skips that.
  - You make the skills in the hub under **Skill checks**: what they are called, and what helps, such as +1 for every 5
    levels, +2 for friends of the guard, or +1 for every 10 levels of Scholarship in Lifepath.
  - For each answer you choose the difficulty and when somebody who failed may try again: after some time, when they got
    better, never, or at once.
  - Without the editor: `/storynpcs check`, with the permission `storynpcs.checks`. `roll` makes a player roll outside
    of a conversation, for traps and locked chests.
  - Settings for the dice, what players see, and the wait. See the section `checks` of the
    [settings](docs/CONFIGURATION.md). Off, these answers always work.
  - New condition **Skill in talks**, and `DialogueCheckEvent` for other mods. The [guide](docs/creator/CHECKS.md)
    explains all of it.
- **Sorrelwick, a fourth place that is ready to play.** `/storynpcs zone find frozen_village` builds a village for players
  from about level 20 where winter has stayed for seven years: 9 quests, a boss, two endings, and a full inn in the
  evening. When a player ends the winter, it is spring for them, while the next player beside them still walks through
  snow. It shows changing places, cutscenes, daily routines and skill checks at work. See the
  [guide to zones](docs/creator/ZONES.md#sorrelwick-a-frozen-village-for-level-20-and-up).

### Changed

- `%player%` in a command of a scene is now always the player for whom the scene was started, also far away from the NPC.
- `@player` in what NPCs say in a scene, and "the player" in its other steps, is now the player who started the scene
  while they are within 64 blocks. It was always the player nearest to the NPC.
- When a scene is started for several players, a command with `%player%` runs once for each of them, also for those who
  come while it plays. Whoever leaves the game before it ends gets the rest of these commands at once.
- Where a region forbids that players fight, this now counts for operators too. A swing of their sword at a monster hurt
  the friends beside them.

### Fixed

- Whoever edited an NPC while it acted in a scene or was in a phase of a boss fight, and saved, wrote that look and pose
  into its file for good. The editor now always opens the NPC as it was made.
- NPCs stay with a player who reads the last line of a conversation, instead of walking off in the middle of it.
- The picture of an NPC stays in the conversation when an answer sends the NPC away.
- **An NPC with the job of keeping chunks loaded switched off chunks that were not its own.** When it died, was removed
  or walked on, chunks that an operator keeps loaded with `/forceload` stopped too. It now lets go only of what it
  holds itself. Its chunks no longer appear in `/forceload query`. Chunks that it kept loaded before this version are
  taken off that list once: if you added the same ones yourself with `/forceload`, add them again.
- An NPC that gets another job, or whose chunk loading is turned off while the server is stopped, lets go of its chunks.

## [1.9.0+mc26.1.2] - Unreleased

For Minecraft 26.1.2. Everything of 1.9.0 for Minecraft 1.21.1. The connections to Lifepath, Iron's Spells 'n Spellbooks
and Farmer's Delight still do nothing here, because none of the three has a version for 26.1.2 yet. The server and all
players need this version. Worlds from 1.8.0 open as they are.

### Added

- **Coins with a wallet.** Shops, banks, travel, wages, lessons, postage and quest boards can ask for coins, and quests,
  chests, events, conversations and defeated NPCs can give them. They go into the wallet by themselves and take no space
  in the inventory. The coin is the first item in every list of items. Prices that you have made stay as they are. See the
  [guide to coins](docs/creator/COINS.md).
- `/storynpcs coins` shows what you have, sends coins to another player and takes them out as an item: loose coins, or a
  pouch for many. For the staff there are `of`, `give`, `take` and `set`, with the permission `storynpcs.coins`.
- A price in a shop can be up to 1,000,000,000 coins. Other items still end at 64.
- Settings for coins: what they are called on your server, how many new players get, the most a wallet holds, what the
  dead lose, and whether players can send them or take them out. See the section `coins` of the
  [settings](docs/CONFIGURATION.md).
- Ranking boards can list the richest players.
- **Blacksmiths.** An NPC upgrades weapons, tools and armor from +1 to +9 for a price and materials, and each level
  makes them 5 percent stronger. For every level you choose the price, the chance and what a failed try does: nothing,
  one level lost, or the item breaks. If you change nothing, no item is ever harmed. Each failed try makes the next one
  likelier, and you can name an item that protects the gear.
  - Set one up in the NPC editor under **Role & job**, with the new start **Blacksmith**, or with `/storynpcs npc smith`.
  - What a level is worth is in the section `blacksmiths` of the [settings](docs/CONFIGURATION.md). Bows, tools and
    items of other mods count too.
  - New quest step **Upgrade items**, new condition **Gear level**, and `/storynpcs gear` to look at a level or give one.
  - The [guide](docs/creator/BLACKSMITH.md) has a blacksmith to copy.
- **Auctioneers.** An NPC where players sell to each other: they choose a price and how long, and the auctioneer keeps a
  part of what is paid. A search finds names, enchantments and sellers. Coins go to the seller by themselves, also to
  somebody who is away, and what nobody bought can be collected at every auctioneer. Turn it on in the editor under
  **Role**. See the [guide to auctioneers](docs/creator/AUCTIONS.md).
- An auctioneer can take only some items, have a market and fees of its own, and use another item as money.
- Settings for auctions: the fees, how many things a player can offer, the hours, the lowest and highest price, and items
  that nobody can sell. `/storynpcs auction` shows the staff what is on sale and takes things off, with the permission
  `storynpcs.auctions`.
- **Party dungeons.** You build a dungeon once, and every party that goes in gets its own copy of it. See the
  [guide to dungeons](docs/creator/DUNGEONS.md).
  - **Build it in the game**, starting from a small hall that can be played at once, or from a building that stands in
    your world already. Place NPCs, monsters, chests and redstone as you like.
  - **Rooms** with a goal: defeat everybody, get somewhere, use a lever or a key, hold out, or hold a place. They bring
    enemies, open gates and set checkpoints.
  - **Difficulties** with their own strength, time limit, number of lives and rewards. A harder one can ask for the one
    before.
  - **A chest at the end** with rewards for each player, as often a day or week as you choose.
  - **Your party says whether it comes along.** You set how many copies there can be; other parties wait in line. Who
    loses the connection can go back in.
  - **A random dungeon**, with a bonus once a day.
  - Quests, quest boards, conditions, conversations and ranking boards know dungeons, the journal has a page with
    everybody's own best times, and a zone brings its dungeons along.
  - The commands `/storynpcs dungeon`, the permission `storynpcs.dungeons`, and the section `dungeons` of the
    [settings](docs/CONFIGURATION.md).
- **Karrowmoor, a third place that is ready to play.** `/storynpcs zone find mining_town` builds a mining town for players
  of about level 16. It has two party dungeons, one of them with three difficulties, two blacksmiths, an auction hall, a
  bank and shops that take coins, 8 quests, a quest board with daily work, five titles, three ranking boards and 18
  painted skins. See the [guide to zones](docs/creator/ZONES.md#karrowmoor-a-mining-town-for-level-16-and-up).

### Fixed

- **A player could push an NPC away from its place for good**, or knock it back with a hit, for example a trader out of
  its shop. An NPC that stands somewhere now walks back to exactly where it stood. One that you move with a command stays
  where you put it.
- An NPC could get stuck at a sharp bend round a wall that is one block thick.
- The lists of NPCs, quests and other things came in another order each time.
- A scene without a name was called "New scene" in the hub. It now shows its id.
- When a world moves from Minecraft 1.20.1 to a newer one, gear keeps the level that a blacksmith gave it.
- **Dungeons that were saved on Minecraft 1.20.1 lost what makes the items of armor stands and mobs special**, such as
  enchantments and the colors of armor, and mobs lost the health they were given. The same happened to chests that
  stood where a zone was built, when the zone was removed after the move. All of it stays now, and so does short grass.

## [1.8.0+mc26.1.2] - Unreleased

For Minecraft 26.1.2. Everything of 1.8.0 for Minecraft 1.21.1. The connections to Lifepath, Iron's Spells 'n Spellbooks
and Farmer's Delight still do nothing here, because none of the three has a version for 26.1.2 yet. The server and all
players need this version. Worlds from 1.7.0 open as they are.

### Added

- **New quest steps**: make an item, fish, and use a block. These and the step to defeat something can count in one
  region only.
- **Escort and defend.** An NPC walks along with the player who comes to them, and enemies lie in wait on the way. Or
  waves of enemies come for an NPC or a place, and everybody near can help. You choose who attacks, how many and how
  often. Whoever is overwhelmed does not die, and players can try again. Times and distances are in the section `escort`
  of the [settings](docs/CONFIGURATION.md).
- **Quests against the clock.** A quest can have a time limit. The tracker shows the time that is left, and a quest that
  is not done in time fails and can be started again.
- **Rewards by chance, and rewards to pick from.** Each reward can have a chance in percent, and players can pick one of
  several in a window. A choice waits until it is made: `/storynpcs rewards` opens it again.
- Steps and rewards of a quest have an editor of their own, with lists to choose from and buttons that take the place
  where you stand or the block you look at. A reward can have a wording of its own, also one that runs a command.
- The [quest guide](docs/creator/QUESTS.md) lists every step and reward.
- **Quest boards.** Every day each player finds other tasks on the board of your town, made by chance from the
  templates that you write, such as "defeat 5 to 10 zombies or skeletons". They can swap a task that they do not like,
  the first time for free, share one with their party, and open a chest after the last. A task can also be a whole
  quest of yours.
  - Players open a board at the new block **Quest Board**, or an NPC shows it in a conversation.
  - New tasks come each day, each week or every few hours, and you say when a day begins.
  - **An editor** on the page **Quest boards** of `/storynpcs hub`. New boards have four kinds of tasks and a chest. The
    [guide](docs/creator/BOARDS.md) has a finished board to copy.
- Command `/storynpcs board`, the permission `storynpcs.boards` and the sections `boards` and `days` in the
  [settings](docs/CONFIGURATION.md).
- **World events.** A raid, an invasion, a caravan or a world boss that begins at a time of the day, at a time of the real
  week, every so often, when players come near, after another event, or by command.
  - **Stages with a goal that everybody shares**: defeat the enemies, hold out, hold a place, gather items, or escort a
    caravan along its route. A bar at the top of the screen says what to do and how far it is.
  - **As strong as the players are many**, and everybody who helped is rewarded, also healers, and also those who left
    before the end. The best can get more.
  - **It matters who wins.** After a lost raid the enemies can hold the village, where nobody trades or talks until
    players drive them out. Conversations, quests and NPCs can ask how an event went.
  - **A calendar** for holidays, such as from 20 December to 6 January, and conditions for days of the year.
  - A raid goes on where it was after a restart, and waits while nobody is online.
  - **An editor** on the page **Events** of `/storynpcs hub`, with a button that begins the event at once.
  - **A page in the journal** with what goes on, what comes next and the way there. The [guide](docs/creator/EVENTS.md)
    has two finished events to copy.
- Command `/storynpcs event`, the permission `storynpcs.events` and the section `events` in the
  [settings](docs/CONFIGURATION.md).
- **Titles.** Players earn titles such as "Goblinbane" and wear one of them in a line above their name. Quests,
  conversations and commands give them, or players earn them by themselves as soon as they meet the conditions of a title.
  The journal has a new page with the titles that a player has and those they can still earn. Titles also stand behind
  the name in the player list and, if you turn it on, in the chat, always beside the prefixes and colors of LuckPerms,
  teams and other mods. The [guide](docs/creator/TITLES.md) explains the rest. Conditions everywhere can ask for a title.
- **A log of boss drops.** The page Bosses of the journal shows how often a player beat each boss, and a slot for
  everything it drops, empty until they have it. Conditions can ask how often a player beat an NPC (`NPC_DEFEATS`) and
  how many drops of a boss they have (`BOSS_DROPS`), so a title can need 100 goblins. Owners can hide what is not found
  yet, show the chances, or turn the log off, and change it with `/storynpcs boss log`.
- **Ranking boards.** A new block for the town square shows the best players: quests completed, victories over a boss
  or any NPC, boss drops, titles, regions, level, reputation, or any scoreboard objective. It can count of all time or
  only this month, week or day, comes in three sizes up to 5 x 5 blocks, and opens the whole list with a player's own
  place on a click. The [guide](docs/creator/BLOCKS.md#ranking-board) has examples for time played and a race.
- **Merrowhaven, a second place that is ready to play.** `/storynpcs zone find market_town` builds a harbour town for
  players from about level 10: 8 quests with an escort, a fight at the gate and a boss, two quest boards, a raid, a
  caravan and a winter feast, six titles and three ranking boards. The town is protected, and one command changes that.
  Its files have comments, to copy from. The [guide](docs/creator/ZONES.md#merrowhaven-a-town-for-level-10-and-up) lists it all.
- The commands `/storynpcs ranking` and `/storynpcs title`, the permission `storynpcs.titles`, the sections `titles` and `rankings` in the
  [settings](docs/CONFIGURATION.md), and a setting for each player.

### Fixed

- A left click with a creator tool in creative mode broke the block that was clicked. Only the Region Wand was safe.
- **The server could stop when every player left a boss that had called helpers**, for example when they all died or
  used a teleport. Helpers of a boss that is left alone are now gone for good, and do not wait there next to new ones.
- A wounded boss with a level kept its wounds after a restart. It is well again now, as other bosses are.
- Arrows of NPCs could not be saved with the world, and the log showed an error for each of them.
- A step to use a ranking board counted only a click on the middle of a large board.
- The message at the start of an escort showed the id of a Quest Location, such as `old_mill`. It now reads "Old mill".
- A setting changed by a command could fall back to its old value when another one was changed about half a second
  earlier, for example by command blocks.
- NPCs that spawn by themselves in the Nether appeared on top of its roof. They now stand on the lowest floor above the
  lava.
- Enemies of quests, events and bosses could appear on a roof or in a closed room, where nobody could reach them, and
  the fight never ended. They now come where a way leads to the players, and one that is stuck comes again elsewhere.
- An NPC that notices enemies only from close by did not find the way out of a room or round a wall in a fight, and
  stood still there. It now looks for a way as far as it follows its enemy.
- A place with deep ground, such as a harbour, could not be built in a flat world.
- A reward or an item to bring that has a name of its own was shown by its plain name, such as "Fishing Rod".
- A click on "You can pick a reward" in the chat opened the window only after the chat was closed.
- The message at the start of an event tells the name of the region, when there is one, instead of coordinates.

## [1.7.0+mc26.1.2] - 2026-12-27

For Minecraft 26.1.2. Everything of 1.7.0 for Minecraft 1.21.1, except the connections to Lifepath, Iron's Spells 'n
Spellbooks and Farmer's Delight: none of the three has a version for 26.1.2 yet. That also means that trainers have
nothing to teach and cooks have no pot here. Worlds and files that use these mods open, and what is written in them stays
as it is. The server and all players need this version. Worlds from 1.6.1 open as they are.

On 26.1.2 only:

- The list of mods shows the picture of StoryNPCs.
- The music of a boss fight or a region also plays in the Pale Garden, where Minecraft turns all music off.

### Added

- **Levels.** An NPC can have a level and a rank: normal, elite or boss. Its health, damage and experience grow with
  the level, drops can depend on it, and players see it beside the name in a color that says how strong the NPC is for
  them. The level can be the NPC's own, that of its region, that of the players nearby, or that of the summoner who
  called it. What the level of a player is, is a setting: all experience ever earned, the experience level or a
  scoreboard. The [guide](docs/creator/LEVELS.md) has the numbers. NPCs without a level stay as they are.
- **Regions.** Named parts of the world: players see the name when they come in, find each region once, and hear its
  music. A region can have levels for its NPCs, a level or conditions to enter, and rules for building, chests, doors,
  fights between players, explosions, mobs and monsters. The new Region Wand marks them in the world, and the
  [guide](docs/creator/REGIONS.md) explains the rest. Quests, conversations and wild NPCs can ask for a region.
- Party frames show the level of each member.
- Commands `/storynpcs region` and `/storynpcs level`, the permission `storynpcs.regions`, and the sections `levels` and
  `regions` in the [settings](docs/CONFIGURATION.md).
- **Boss fights.** An NPC can fight as a real boss, set up on the new Boss page of the NPC editor, in its file or with
  `/storynpcs boss`. The [guide](docs/creator/BOSSES.md) builds one step by step.
  - **Attacks that players see coming.** A mark on the ground shows where the blow lands, the boss gets ready, and who
    steps out is safe: a circle, a cone, a charge and falling rocks. A boss can also call helpers and raise a shield.
  - **Phases** begin at a share of its health or after a time, with other attacks, another look, size and weapon, a line,
    music and helpers.
  - **A fair fight.** The boss grows with the number of fighters and starts over when all of them are gone or defeated.
    Nobody can shoot it from outside its arena, and who only watches is spared.
  - A new NPC can start as a **Boss** with three phases, and server owners get their own settings and the permission
    `storynpcs.bosses`.
- Eight animations for bosses, which every NPC can use: `slam_ready`, `slam`, `roar_ready`, `roar`, `charge_ready`,
  `charge`, `call_down` and `guard_up`.
- Block tags for data packs, so that farmers can look after plants of more mods: `storynpcs:farmer_grows`,
  `storynpcs:farmer_picks` and `storynpcs:worker_storage`.
- A new way to fight, "Staying back": the NPC keeps its distance. It suits archers.
- Every special ability can wait until the NPC has lost health: `belowHealthPercent` in files, `below_health_percent`
  in `/storynpcs npc ability set`.
- Lists of items in the editors have potions and enchanted books in all their versions, by name.
- `/storynpcs integrations` shows which mods StoryNPCs works together with here.
- A condition for an installed mod, `storynpcs:mod`, so that a pack can offer content only where it works.

### Changed

- In the quest editor, the type of a step or reward, NPCs and factions are chosen from a list.
- The way to fight that was called "Keeping away" is now "Fleeing if hurt", because that is what it does.
- The key for the party window is now **I**. It was **O**, which other mods use. Players who had
  1.6.0 or 1.6.1 keep **O** until they change it under Options > Controls.
- A farmer sows again with the seed of the crop. For crops of other mods whose seed is another item than the crop, it
  took nothing back before.

### Fixed

- NPCs with more than 1024 health in their file have it now. The game cut everything above. One that was unhurt in an
  older version is unhurt after the update.
- An NPC that you attack says "That is enough!" once, and not again at every hit of the fight.
- A travel place that is paid with an item kept that item only until it was saved in the editor.
- `/storynpcs zone find` could offer land that was then refused as too hilly. It now looks for flatter land.
- An unopened chest of a ruin no longer rules a place out for a zone.
- Animals that stood where a zone was built could end up on its roofs and towers. They now come to its arrival place.
- An NPC that circled its enemy slid on for up to 15 blocks when the fight was over. It now stands still.
- The check of a conversation file says which answer has no `targetNodeId`, or leads to a missing node. It only
  spoke of a formatting problem.
- "You bought" names the potion or the enchanted book, not only the kind of item.

## [1.6.1+mc26.1.2] - 2026-12-26

For Minecraft 26.1.2. Everything of 1.6.0 and 1.6.1 for Minecraft 1.21.1. The server and all players need this
version. Worlds from 1.5.1 open as they are, and so do worlds with StoryNPCs 1.6 that you move from 1.21.1.

On 26.1.2 only:

- Chests, signs and named animals in buildings and zones that were saved on 1.21.1 keep their contents and names.

### Added

- **A starter village in one command.** `/storynpcs zone find starter_village` finds flat land and offers to
  build Larkhill there: a village with 14 villagers, a goblin camp with a boss, and 8 quests that take a new
  player to about level 10, alone or in a party. One click makes it the place where new players start.
  `/storynpcs zone remove` takes it away again and puts the land back as it was.
- **Zones: a piece of your world as one file.** `/storynpcs zone save` keeps the buildings with their NPCs,
  conversations, quests, factions, shops and painted skins. Place the file in any world, turned to any side
  and as often as you like, or ship it with a modpack or data pack. The [guide](docs/creator/ZONES.md) shows
  how, and the permission is `storynpcs.zones`.
- **An arrow and a distance under each quest step.** They lead to the NPC to talk to, the enemy to
  beat or the place to find, also when that is far away or in a part of the world that is not loaded.
  In another dimension the tracker names the dimension.
- **The journal** (K) replaces the quest log and lists everything a player can do now:
  - Quests: the running ones, the ones that somebody would give them now with the name of that NPC,
    and the finished ones.
  - Bosses: every NPC with a boss bar.
  - Places: the travel places, also those the player still has to find.
  - "Show the way" puts any of them at the top of the tracker with an arrow, until it is done.
- A player with no running quest sees the nearest quest that they can start, within 96 blocks.
- Quest steps have the field `guide`, in the quest editor "Arrow to". It gives an arrow to steps that
  have no place of their own, such as gathering items, and `none` takes an arrow away.
- Secret quests and secret bosses stay out of the journal: `secret: true` in a quest, `secretBoss: true`
  in the `display` of an NPC, or the buttons in the editors.
- Server owners can turn off the arrows, the nearby quests and each page of the journal, or all of it at
  once: `/storynpcs config set guide.enabled false`. The [settings](docs/CONFIGURATION.md) turn off single parts.
- Players can turn off the arrows and the nearby quests in the settings of the mod.
- Parties. Sneak and right-click a player with an empty hand to invite them, or press O. Kills, visits
  and talks count for all members within 64 blocks who have the quest. The other members are shown on
  the screen with their health and their next step. The [guide](docs/creator/PARTIES.md) has the details.
- Parties of FTB Teams are used when that mod is installed.
- Every NPC can say who gets its drops: anyone, the last hit, the party, or everyone who fought or
  healed. Each of these players then gets their own drops, which nobody else can see or take.
  Your NPCs keep dropping for anyone until you change it, for one NPC or for the whole server.
- Settings for parties and loot, among them one that turns parties off.
- `/storynpcs party` with `invite`, `accept`, `decline`, `remove`, `leader` and `leave`.
- Undo for your content. StoryNPCs keeps the last 20 versions of every NPC, conversation, quest
  and other file in `definitions/`, of painted skins, and of buildings that you save over.
  - **Earlier versions** in the StoryNPCs screen (`/storynpcs hub`) lists what was changed or
    deleted, when and by whom. **Versions** beside an entry, or **More > Earlier versions** for
    an NPC, opens the versions of that one.
  - Red and green lines show what a version would change. **Restore this** brings it back, and
    NPCs in the world change at once. Restoring can itself be undone.
  - Deleted things come back too, and files that you changed or broke by hand. Comments in
    your files come back with them.
  - `/storynpcs history` does the same from chat and from the server console, for example
    `/storynpcs history restore 3 npcs/miller.yaml`.
  - `/storynpcs config set history.versions 50` keeps more or fewer than 20, 0 keeps none.
  - After a failed `/storynpcs reload`, and when an operator joins a server whose files have
    errors, the message says where to find the earlier versions.
- `config/storynpcs-server.toml`, the rules of a server, with an explanation of each setting. A
  modpack can ship it. All settings are listed in [the guide](docs/CONFIGURATION.md).
- `/storynpcs config` lists the settings in groups and marks what you changed. `config get` explains
  a setting, `config reset` brings back its default. Changes apply at once, also when you edit
  the file while the server runs.
- Permissions for LuckPerms and other permission mods. Let builders make NPCs, writers write quests or
  helpers correct player data without making them operators, or take one of these from an operator.
  The [settings guide](docs/CONFIGURATION.md#permissions) lists all of them. Without a permission mod
  nothing changes: operators of level 2 may do everything.
- Settings for what a server may not want or needs to limit:
  - `script.enabled` turns all scripts off, `script.commandPermission` sets the operator level of the
    commands they run, and `script.stopAfterFailures` says how soon a failing script is stopped.
  - `naturalSpawn.enabled` turns wild NPCs off. `naturalSpawn.blockedDimensions` keeps them out of some
    dimensions, `naturalSpawn.maxPerDimension` and `naturalSpawn.checkSeconds` limit how many there are.
  - `schematic.build.enabled` stops all building, `schematic.build.maxActive` allows more or fewer than
    4 buildings at once.
  - `chunkLoader.enabled` and `chunkLoader.maxRadiusChunks` limit NPCs that keep chunks loaded, and
    `farmer.maxRadiusBlocks` the size of fields.
  - `shops.enabled`, `banks.enabled`, `travel.enabled` and `companions.hiring` turn off what NPCs offer.
    `travel.withoutNpc` lets players travel only at an NPC.
  - `mail.betweenPlayers` stops letters between players, and three more settings limit them.
  - `starterContent.enabled` keeps the NPCs that come with the mod out of new worlds.
  - `report.byPlayers` leaves problem reports to operators.
  - `guide.trackerQuests` and `guide.trackerSteps` say how much of the running quests is on the screen,
    up to 10 quests instead of 3.

### Changed

- `/storynpcs config set` saves in that file. What older versions saved in the world still counts
  for that world until you set or reset it.
- Joining a party leaves a team that you are alone in.
- Players without a permission see only their own companions in `/storynpcs follower owner`, and
  `/storynpcs help` shows them only the commands that they can use.

### Fixed

- Deleting an NPC while it was in a fight stopped the server: with `/storynpcs npc delete`, or by
  deleting its file and `/storynpcs reload`. This mistake is older than 1.6.0. The NPC now just goes on until you
  take it away.
- `/storynpcs zone find` could still offer land with a village of the game on it, where two biomes meet. Building
  there was refused, so nothing was lost.
- `/storynpcs zone find` could offer land that was then refused as too hilly. It now looks for flatter land.
- An unopened chest of a ruin no longer rules a place out for a zone.
- Animals that stood where a zone was built could end up on its roofs and towers. They now come to its arrival place.
- NPCs on patrol stopped at a point for good, often at the first one, because they stood just beside it
  and waited to get closer. They walk their round now, giants too.
- A patrol point that nobody can reach any more, for example because a house stands there, held up the
  patrol for good. The NPC now tries for a few seconds and goes on to the next point.
- An NPC on patrol stood still for good when it was on its way to a point that you then removed.
- `waitTicks` of a patrol point did nothing that you could see. The NPC now stays at the point that long.
- NPCs that look for shade stopped in the sun, right beside it.
- After you moved or renamed the file of an NPC or quest, changing it in the game was refused
  until the server restarted, even after `/storynpcs reload`.
- Guards, bosses and other NPCs that stand still never went back to their place after a fight, although
  "Returns home" was on. They walk back now and look the way they did before.
- The health bar of a boss stayed on the screen for good when the boss was removed or its land was unloaded
  while it was shown.
- An NPC that tolerates no hit at all still warned with "That is enough! Defend yourself!" at the first one.
- `/storynpcs me` showed 0 for items that a player was carrying for a quest.
- Every player could list all NPCs, conversations, quests and factions of a server with commands. Now this
  takes the permission for the thing, or `storynpcs.players`.
- The mailbox said that it was empty while a reward that did not fit into the inventory was waiting. It
  now hands over what fits.
- A builder that stands still never built when 4 other buildings were going up as it started. It now
  tries again until there is room.

## [1.5.1+mc26.1.2] - 2026-12-26

A server with 1.5.1 and players with 1.5.0 can play together, and the other way round. Only the
server needs this fix.

### Fixed

- What you set with `/storynpcs config set` was forgotten at every restart. The saved values are
  read again now, also those that you set before this version. `/storynpcs config get` shows
  what is set.

## [1.5.0+mc26.1.2] - 2026-12-26

For Minecraft 26.1.2. Everything 1.5.0 has on Minecraft 1.21.1. The server and all players need
this version. Worlds from 1.4.2 open as they are, and so do worlds with StoryNPCs 1.5.0 that you
move from 1.21.1.

On 26.1.2 only:

- Pigs, cows and chickens have breeds too (temperate, warm, cold).
- Minecraft renamed the pictures of many mobs since 1.21.1. An NPC that names an old one, such as
  `textures/entity/fox/snow_fox.png`, finds the new one by itself.
- CustomNPCs does not exist for 26.1.2. Move the world, start it with StoryNPCs in the mods folder,
  and run the import there. StoryNPCs has to be installed from the first start on, or Minecraft
  throws away the old NPCs. The [guide](docs/creator/MIGRATION_GUIDE.md) has the steps.

### Added

- Nine blocks, in the StoryNPCs creative tab. The [guide](docs/creator/BLOCKS.md) shows what each one does:
  - **Player Detector**: a redstone signal while a player who meets your conditions is near.
  - **Border**: an invisible wall that only some players get through.
  - **Quest Location**: gives a place a name, for quests with the target `place:<name>`.
  - **Mailbox**: players read and write their mail.
  - **Carpentry Bench**: players craft your 3x3 and 4x4 recipes, with a list of them beside it.
  - **Building Copier**: saves a part of the world as a building.
  - **Building Site**: puts up a building, by itself or by NPCs with the job `BUILDER`.
  - **Scripted Block** and **Story Door**: look like any block or door and run your scripts. The
    door opens only for players who meet your conditions.
- NPCs with the job `BUILDER` and no building of their own work at the Building Sites within 48 blocks.
- `/storynpcs blocks` lists the placed blocks nearby, also the invisible ones.
- Scripts have the hooks `redstone`, `clicked`, `touch` and `door`, and can change their block.
- Animations that you make in the game. `/storynpcs animation` shows all of them, playing.
  New opens the animator: drag an arm, a leg or the head with the mouse, add the next pose,
  and press Play. The game fills in the movement from pose to pose. All shows more: how long
  a pose is held, and whether the figure speeds up or slows down on the way.
- 21 animations that come with the mod, among them wave, bow, clap, dance, hammer, sweep,
  drink, think, cry, sit down, lie down and a somersault. Edit makes your own copy.
- The NPC editor, under Look, sets what an NPC plays while it stands, walks or talks, and
  with All also when it strikes or works. The gallery shows them on the NPC itself.
- An answer in a conversation can make the NPC play an animation (`PLAY_ANIMATION`).
- `/storynpcs animation play`, `stop`, `list`, `edit` and `delete`, for the console and
  command blocks too.
- Animations are files in `definitions/animations/`, and mods can use them through
  `StoryNpcsApi`.
- Paint the skin of an NPC in the game. **Look > Paint the skin** in the NPC editor opens the
  figure, and you paint directly on it:
  - Brush in four sizes, fill, shade, eraser and a color picker. Mirror paints both sides of
    the body at once, and "Uneven color" makes cloth and skin look less flat.
  - Paint the body and the clothes over it separately, hide a body part to reach what is
    behind it, and switch between wide and thin arms.
  - Start from what the NPC wears, from any other skin, or drop a skin file from your
    computer onto the window. Undo takes back every step, also a whole new skin.
  - Every player sees the new skin as soon as you save. Nobody needs a resource pack.
- Painted skins are PNG files in `definitions/skins`. Put your own skin files there
  (64x64, 64x32 or 128x128 pixels) and choose them under **Skin from > Painted**.
  `/storynpcs reload` shows changed files to everybody.
- An NPC can look like any mob of the game or of your mods. **Look > Looks like** in the NPC
  editor opens a list with search, and the mob that you point at turns beside it. The NPC gets
  the size, texture, sounds and movement of that mob: a spider crawls, a dragon beats its
  wings, an iron golem swings its arms in a fight.
  - Choose the breed of a cat, wolf, horse, axolotl or frog, the wool of a sheep, the
    profession of a villager and more, and whether it is a young one.
  - **All > Other texture** paints the mob with another texture, and **Mob data** takes the
    same data as the `/summon` command, such as `{Color:14}`.
  - `/storynpcs npc set mob <npc> <mob>` does the same from chat, `human` turns it back.
  - When the mod of a mob is missing, the NPC shows as a human until the mod is back.
- Humans can have proportions: width, length and depth of head, body, arms and legs, under
  **All > Proportions**. Make a dwarf, an elf or a brute. Armor, held items and extra body
  parts fit along.
- The import from CustomNPCs keeps the mob an NPC looks like, its texture, and the sizes of
  head, body, arms and legs.
- One screen for everything you make. Right-click the air with the NPC Wand, or type
  `/storynpcs hub`. It lists the NPCs around you and all travel places, spawners, wild NPCs,
  scenes, recipes, conversations, quests and factions, with a search. A double click opens
  one, and you never type an id.
- NPCs nearby: edit one, go there, bring it to you, hold it still, send it back to its start
  healed, let it follow another NPC, or remove it.
- Forms for travel places, spawners and wild NPCs. "Here" takes the place where you stand.
- Recipes: click items from your inventory into the grid, with their names and enchantments.
  A saved recipe works at once. Give it a group, such as "smith", for a carpentry bench that
  only shows those.
- Scenes: write them line by line, such as "3 s Old Barnaby walks to ...", and press Play to
  watch. Playing a scene from this screen again starts over instead of adding the NPCs twice.
  Animations that you made yourself work too.
- Player data: see and correct the quests, standing, travel places and conversations of any
  player who has been in this world, also while they are away. Nobody gets rewards for that.
- Spawners, wild NPCs and scenes can use any NPC. Before, they needed a template file.
- Scenes can have a `name`.
- **The import from CustomNPCs brings over the whole world.** Until now it needed clones and left a
  lot behind. `/storynpcs import customnpcs apply` now also brings:
  - the NPCs that stand in the world, each at its place in every dimension, even when CustomNPCs is
    already removed
  - the progress of players: quests, faction points, dialogs they have read, places, letters
  - the items in banks and letters, with their names and enchantments
  - transport locations and recipes
  - builders, spawners, all effects of healers, the mobs a guard attacks, all items an item giver has, and
    prices in any item
  - scenes
  - scripts of NPCs, unchanged, with the files they share and what they had saved
  - placed blocks: mailboxes, carpentry benches, borders, redstone blocks, location blocks, copiers,
    builder blocks, scripted blocks and scripted doors become the new blocks above, with their
    settings, conditions and scripts. Remove CustomNPCs first, then run the import
  - quests to find a place, and the buildings in `customnpcs/schematics`
- Scripts written for CustomNPCs run as they are, with `e.npc`, `e.block`, `e.player` and their own
  variables for each NPC or block. Write `dialect: customnpcs` into the script file. The
  [scripting guide](docs/creator/SCRIPTING.md) lists what works.
- Scenes let NPCs act: they speak, walk, turn, change their pose and equipment, follow, fight and run
  commands, each at its second. See the [guide to scenes](docs/creator/SCENES.md).
- Recipes can be made on the normal crafting table, use up to 4x4 fields on the carpentry bench, and
  ask for and give items with names and enchantments.
- Travel places can be hidden until a player finds the transporter there, and an NPC with the
  transporter role can be made for a place in the game.
- Scripts remember things about players and about the world, and can ask for quests, faction points
  and dialogs a player has read.
- Scripts can control their NPC. Each action needs its line under `capabilities` in the script:
  - `npc.say`: talk in a bubble to everybody near or to one player, and open a conversation.
  - `npc.walk`: walk to a spot, to a player or home. The hook `arrived` runs at the end and tells
    whether the NPC got there. A fight or a talk on the way only interrupts the walk.
  - `npc.attack`: attack somebody, or stop fighting.
  - `npc.animate`: play an animation such as `wave`, or one that you made.
  - `npc.command`: run a command with the rights of a command block, and read its result and answer.
- `setData` and `getData` let a script remember something about each NPC across restarts.
- New hook `target_lost`, when the NPC stops fighting. `context` now also knows the player's name
  and, in `dialog`, which line was reached and by which answer.
- A [scripting guide](docs/creator/SCRIPTING.md) with every hook and action, what CustomNPCs calls
  them, and an example: a guide who shows players the way and hands them bread.
- Prices in any item. Bank tabs, travel, wages and letters can cost gold, copper or a coin of
  your own with a name on it. In the editor, **Held** takes the item from your hand. NPCs you
  already have still ask for emeralds.
- NPCs that give items can give up to 18 different ones: all, one by chance, or only what the
  player is missing. They give again after a pause, once, or once a day, and only to players
  who meet your conditions. `/storynpcs npc gift reset <npc_id> [player]` starts over.
- Healers: choose how much they heal, whom (players, friends, enemies or everyone) and which
  effects they give. A healer for enemies curses them instead.
- Guards: choose which mobs they fight and which they leave alone. They spare pets, and
  monsters that a summoner of their own faction called.
- Summoners call several NPCs and any mobs, in turn or by chance. They can wait for a fight,
  send their helpers at the enemy, and have them leave afterwards.
- Several NPCs can share one shop, with one stock.
- Clicking a postman opens your mailbox, where you can write letters.
- Shop offers have a form of their own. Pick the items from a list with search, or take them
  from your hand with **Held**, and set how many are in stock and when the stock fills up
  again. Before, you had to type the ids of the items.

### Changed

- The 28 buildings of the mod are new, all designed for StoryNPCs, with furnished rooms. The names are the
  same. Before, they were the ones from CustomNPCs, which may not be used commercially. The whole mod is
  under the MIT license now. What stands in your world stays: a builder that was halfway through an old
  building leaves it alone, and starts the new one when you clear the place. The
  [guide](docs/creator/BUILDINGS.md) shows all names and sizes, and how to finish an old building.
- Script timers belong to one NPC. Before, two NPCs with the same script overwrote each other's
  timers, and the script did not know whose timer it was.
- `/execute as <npc> run storynpcs script trigger ...` runs the script for that NPC.
- The job `PUPPET` plays any animation, not only the ten built-in ones, without a pause
  between two rounds.
- Spawners place their NPCs near their own height, so they work in caves and houses. Before,
  NPCs always appeared on the surface. Where there is no floor near, they still do.
- Deleting a spawner or a wild NPC rule in the screen also removes its NPCs, as far as they are
  in loaded parts of the world.
- Summoners look for a free place at their own height, up to 4 blocks up or down. Before, a
  summoner in a cellar put its helpers on the roof.

### Fixed

- The price per letter of a postman did nothing. Sending a letter at the postman now costs it.
  The command `/storynpcs panel mail` stays free.
- `/storynpcs npc set skin` did nothing for an NPC that wore a player's skin or one from the
  web. It also takes ids without quotes now, suggests the painted skins, and accepts them.
- NPCs with the body "Human" that wear one of the game's skins for thin arms are drawn with
  thin arms, without empty stripes.
- Golem, dragon, slime, crystal and pony bodies were drawn with a human skin and looked
  scrambled. They are the real mobs now, and they move.
- Sitting NPCs sit on the ground. They floated half a block above it, and also above chairs,
  boats and horses.
- **Show name > In a fight** never showed the name.
- Spawners that keep their NPCs (`cleanupOnChunkUnload: false`) could still make one too many
  after a server restart or a crash: when somebody was near the spawner, but its NPC stood in
  a part of the world that was not loaded yet, the spawner sent another one after 20 seconds.
  It now remembers where its NPCs are. This works from the first save with this version on.
  Extra NPCs that are already in your world stay there; remove them by hand.
- A condition "has read this conversation" was false for imported dialogs that the player reached from
  another dialog.
- Clicking an NPC without a conversation ran its `interact` script twice, the second time without a
  player. What the script made it say was covered at once by its standard greeting.
- The bank window shows every tab that a player has unlocked.
- NPCs whose script answers clicks no longer show "Has nothing to say" on top of it.
- The travel window of a transporter had no way to travel: a click only marked the place. It has
  a **Travel** button now.
- The bank window called every item by its id. It shows the names, also those from an anvil, with
  icons, and the full description when you point at them.
- A letter to a name that nobody here has was paid for and went nowhere. The postman now says so,
  and the letter stays open so that you can correct the name.
- The mailbox cut off letters after four lines, and letters could only have one line. Both have
  room now.
- An offer for friends of a faction showed the id of the faction to players. It shows the name.
- Long messages at the bottom of a window were cut off. They appear in full above it.

## [1.4.2+mc26.1.2] - 2026-12-26

A server with this version works with players on 1.4.0 and 1.4.1. The changes to windows only
show for players who update too.

If a conversation that you wrote for an NPC was gone after a restart, it comes back with this
version: the file was never damaged.

### Changed

- The quest editor speaks plain language. A new quest needs only a title, types read like
  "Defeat a mob or NPC", mobs and items can be chosen from a list, and the list of objectives
  and rewards shows names instead of ids.
- A shop or bank says inside its window what happened and what is missing, for example
  "You need 5 x Emerald. You have 2." Before, the answer was hidden behind the window.
- An offer in the shop editor reads "6x Bread for 1x Emerald".

### Fixed

- Conversations of NPCs made with the wand were missing after a server restart, and
  `/storynpcs reload` refused every change. The folder of a file now decides what it defines.
- A quest reward or purchase that did not fit into the inventory went to a hidden mailbox that
  only a postman could empty. Now the player is told at once and at the next login, and collects
  it with a click or with `/storynpcs mail collect`. A postman still delivers it too.
- `/storynpcs quickstart` on uneven ground put an NPC inside the player and left out a goblin.
  It now looks for open ground nearby.
- A shop made with the wand kept "StoryNPC 12345" in its title after the NPC got a name.
- NPCs without a name of their own were called `entity.storynpcs.npc` in some messages.
- NPCs with the job `GUARD` now also fight slimes, magma cubes, phantoms, ghasts, shulkers and
  hoglins. They ignored them before. A guard without a ranged attack leaves alone what flies
  more than 4 blocks above it.
- A wandering NPC that falls into water gets out within seconds. It could take minutes.

## [1.4.1+mc26.1.2] - 2026-12-26

Only the server needs this update, and single player worlds: it works with players on 1.4.0.

### Added

- Now you see NPCs do what they do for you:
  - Healers turn to the hurt player and lift their arm. Hearts rise from both.
  - Bards play while somebody listens: notes rise above their head.
  - NPCs that give an effect to everybody nearby turn to them, with sparks around each one.
  - NPCs that give items, sell or bring mail hold out their hand to you.
  - Summoners lift their arm, and whoever they call appears in a puff of smoke.
- `songId` of a bard plays that sound when the effect starts. It did nothing before.

## [1.4.0+mc26.1.2] - 2026-12-26

The server and all players need this version: NPCs move differently on the screen, and the
NPC editor has new settings.

### Added

- Builders build. An NPC with the job `BUILDER` walks around the house, turns to the spot,
  swings its tool and places the blocks, a few layers at a time. When something is missing
  later, it walks there and repairs it, then goes back to where it stood. It works from
  outside the walls and does not wall itself in. Where it cannot get to a spot, it finishes
  the building from where it is.
- `buildBlocksPerSecond` (1 to 200, normally 5) sets how fast a builder works.
- Farmers walk through the field and swing at the plants that they make grow.
- `farmHarvest: true` lets a farmer also cut ripe crops, sow them again and carry the harvest
  to a chest or barrel beside the field. When those are full the crops stay on the field;
  without any chest the harvest is dropped. It is off for the farmers in your world, and on
  for farmers that you make in the editor or import from CustomNPCs from now on.
- Where no player is near enough to see it (80 blocks, more for giants), builders and farmers
  work without walking. That keeps large towns fast.
- `walkToWork: false` brings back the old way: the NPC stands still and the work happens
  around it. Buildings with a volume of more than 65,536 blocks still go up that way.

### Fixed

- No NPC ever moved its arm. Swords, axes and fists hit without a swing; now you see it.
- An NPC that you talk to or trade with stops and looks at you instead of walking on.
- A builder that repairs its house closed doors that stood open and put chests and signs back
  to how they were in the building plan, every second. It replaces only what is missing or
  wrong now.
- A builder that moved, or was pushed, started a second house where it stood. The place of
  the building is remembered now. Bring the NPC more than 64 blocks away to give it a new one.
- Only four builders could work at the same time.
- NPCs that walk cost the server less: they look for shortcuts on their path four times less often.

## [1.3.4+mc26.1.2] - 2026-12-26

Only the server needs this update, and single player worlds: it works with players on
1.3.1, 1.3.2 and 1.3.3.

### Fixed

- NPCs never opened a door. With `doorInteract` on, which is the default, they walked up to
  a closed door and stood there. They open it now, let each other through one at a time, and
  the last one closes it. A door that somebody else left open stays open. With
  `doorInteract: false` an NPC never opens a door, but it does walk through an open one.
- An NPC with `doorBust` breaks the door as before. Where it is not allowed to, on peaceful
  difficulty or with the `mobGriefing` game rule off, it uses the handle if `doorInteract`
  is on.
- NPCs with `shelterIndoors` stopped under the eaves of a house or under the next tree. They
  go into a room now if they can reach one, spread out in it and stay there until the
  morning or until the rain stops. A tree or a porch is still good enough where there is no
  house.
- `shelterIndoors` also sent NPCs inside on a sunny day.

## [1.3.3+mc26.1.2] - 2026-12-25

Only the server needs this update, and single player worlds: it works with players on
1.3.1 and 1.3.2.

### Fixed

- Guards walked up to the player and attacked them instead of the enemy. An NPC with
  `attackOnSight` and `targetFactionIds: [goblins]` also attacked every player whom the
  goblins hate. Only the NPC's own faction decides now whether a player is an enemy.
- The sweep of a sword turned the guards next to you against you. In a shared fight a
  sweep no longer hurts or pushes NPCs on your side, and hits that land on them by
  accident are forgiven. Outside of a shared fight they still defend themselves.
- When several guards of one faction met a single boss, one fought and the others stood
  by. They all fight now. With several enemies they still spread out first.
- Hired companions did nothing when you attacked a hostile NPC. They only knew monsters.
- An NPC could give up a long fight in the middle when its enemy never hit it back.
- After a server start, NPC scripts could be lost without a word. The first run of a script
  is slow, and all other scripts of that moment were dropped: a hit, a kill or a talk did
  not count, timers never came, and often only one script got its `init`. They wait for
  the next tick now.
- On a slow server a good `tick` script could be stopped right after the start, until a
  reload. The slow first runs no longer count against a script. When a script is stopped,
  the server log says so.
- `/storynpcs script trigger` said "did not run" about a script that ran, but slowly.

### Changed

- Hired companions step in as soon as someone goes after you or another companion of
  yours, not only after the first blow. They finish one enemy before they turn to the
  next, and they never attack the player who hired them.

## [1.3.2+mc26.1.2] - 2026-12-25

Only the server needs this update, and single player worlds: it works with players on 1.3.1.

### Fixed

- Shops and quests brought over from CustomNPCs handed out items with number data of a
  datapack or another mod, for example a coin with `{token:500}`, with a changed kind of
  number. The datapack did not know its own coin and it did not stack. The import keeps
  the data exactly now. If you already imported such a shop, run
  `/storynpcs import customnpcs replace apply` once. That overwrites everything imported,
  also what you changed in the editor since.

## [1.3.1+mc26.1.2] - 2026-12-25

For Minecraft 26.1.2. Everything 1.3.1 has on Minecraft 1.21.1, above all the import from
CustomNPCs. Update the server and all players together: this version does not connect to
1.2.8 or older. Worlds from 1.2.x open as they are.

### Added

- `/storynpcs import customnpcs` brings your CustomNPCs world over. CustomNPCs does not
  exist for Minecraft 26.1.2, but the files it keeps in the world are still there after you
  move a world from 1.21.1 or 1.20.1: saved clones, dialogs, quests, factions, markets and
  bank settings. The command first shows what can come over and what cannot;
  `/storynpcs import customnpcs apply` does it. Your files are only read. How to, and how to
  keep the skins of CustomNPCs: `docs/creator/MIGRATION_GUIDE.md`.
- The import names commands in dialogs and quests that Minecraft 26.1.2 no longer
  understands, for example `/gamerule doDaylightCycle false`. Items that have a new name
  since then come over under the new one.
- An NPC can have several conversations. The first one whose conditions fit the player opens.
- An answer can lead into another conversation, and a line can start a quest, run a command
  or change faction points as soon as the NPC says it.
- Shops, quest rewards and wanted quest items keep names, enchantments and other item data.
- A quest can have a text for when it is done.

### Fixed

- Shops and quests take items with data of a datapack or another mod, such as special
  coins, as payment. In 1.3.1 for Minecraft 1.21.1 they can refuse the right item.
- Answers that run a command no longer show "[Command]" to players.

### Not brought over from CustomNPCs

NPCs that stand in the world but were never saved as clones, scripts, scenes, transport
locations, recipes, player progress and what players keep in banks.

## [1.2.8+mc26.1.2] - 2026-12-25

For Minecraft 26.1.2. Works with 1.2.6 on the other side: servers and players can update
separately, only servers and single player worlds need the fix.

### Fixed

- Spawners that keep their NPCs (`cleanupOnChunkUnload: false`) made too many. As soon as
  one of their NPCs walked into a part of the world that then unloaded, the spawner sent
  another one, and later both stood there. An NPC in an unloaded place keeps its slot now.
- NPCs of such spawners forgot their spawner when a world moved from Minecraft 1.20.1.
  With `respawnOnDeath: false` they came back after death although they must not. They
  stay with their spawner now, also in worlds that were already moved.

Extra NPCs that are already in your world stay there; remove them by hand.

## [1.2.6+mc26.1.2] - 2026-12-25

First release for Minecraft 26.1.2 (NeoForge 26.1.2.71 or newer, Java 25). It has
everything 1.2.6 has on Minecraft 1.21.1. Server and players both need this version.

Your world from Minecraft 1.21.1 or 1.20.1 comes along: NPCs with their gear and drops,
bank items with names, enchantments and contents, quests, faction points and shops.
Make a copy of the world first, as for every Minecraft update.

### Added

- Quests, shops, carpentry recipes, world tools and schematics that name an item or
  block by an id Minecraft has changed since (for example `minecraft:chain`, now
  `minecraft:iron_chain`) find it under its new name.

### Fixed

- Moving a world to a newer Minecraft keeps the names, armor and held items of the
  animals, monsters and armor stands that stand near an NPC. Minecraft skips the
  conversion of everything in a chunk that holds an entity it does not know.
- The soulstone keeps the captured NPC in creative mode. The NPC vanished and the stone
  stayed empty.
- NPCs with the dragon shape show their neck and tail, and the crystal shape stands on
  the ground.

## [1.3.2] - 2026-12-25

Only the server needs this update, and single player worlds: it works with players on 1.3.1.

### Fixed

- Shops and quests refused the right item when it carries number data from a datapack or
  another mod, for example a coin with `{token:500}`. They take it now. Shops and quests
  you already have work without a change.
- Shops and quests brought over from CustomNPCs handed out such items with a changed kind
  of number, so the datapack did not know its own coin and it did not stack. The import
  keeps the data exactly now. If you already imported such a shop, run
  `/storynpcs import customnpcs replace apply` once. That overwrites everything imported,
  also what you changed in the editor since.

### Added

- `/storynpcs import customnpcs` names commands in dialogs and quests that no longer work,
  for example `/give @dp minecraft:scute`, which is `minecraft:turtle_scute` since
  Minecraft 1.20.5. They are copied as they are, so that you can change them in the editor.

## [1.3.1] - 2026-12-25

Update the server and all players together: 1.3.1 does not connect to 1.3.0 or older.

### Fixed

- An older client could join a 1.3.0 server. When it saved an NPC, a quest or a
  conversation in an editor, the new settings of 1.3.0 were lost: extra conversations of
  an NPC, item data, actions of a line and the text of a finished quest. Different
  versions no longer connect, and the game says that the mod does not match.
- Spawners that keep their NPCs (`cleanupOnChunkUnload: false`) made too many. As soon as
  one of their NPCs walked into a part of the world that then unloaded, the spawner sent
  another one, and later both stood there. An NPC in an unloaded place keeps its slot now.
- NPCs of such spawners forgot their spawner when a world moved from Minecraft 1.20.1.
  With `respawnOnDeath: false` they came back after death although they must not. They
  stay with their spawner now, also in worlds that were already moved.

Extra NPCs that are already in your world stay there; remove them by hand.

## [1.3.0] - 2026-12-25

Bring your CustomNPCs world over. Update the server and all players together: players on
1.2.x can still join, but saving in an old editor removes the new settings (fixed in
1.3.1). Worlds from 1.2.x open as they are.

### Added

- `/storynpcs import customnpcs` reads the files CustomNPCs keeps in the world: saved
  clones, dialogs, quests, factions, markets and bank settings. First it shows what can
  come over and what cannot, in plain words; `/storynpcs import customnpcs apply` does
  it. The files of CustomNPCs are only read, and the full list is saved in
  `world/storynpcs/import-reports/`. CustomNPCs may be installed or already removed.
  How to: `docs/creator/MIGRATION_GUIDE.md`.
- An NPC can have several conversations. The first one whose conditions fit the player
  opens, so an NPC can greet a stranger and thank a friend.
- An answer can lead into another conversation, and a line can start a quest, run a
  command or change faction points as soon as the NPC says it.
- Shops, quest rewards and wanted quest items keep names, enchantments and other item
  data.
- A quest can have a text for when it is done.

### Fixed

- `/storynpcs import` answered "Package contains no YAML documents" to every CustomNPCs
  export, although this page and the README promised it would read them.
- Answers that run a command no longer show "[Command]" to players.

### Not brought over from CustomNPCs

NPCs that stand in the world but were never saved as clones, scripts, scenes, transport
locations, recipes, player progress and what players keep in banks. Skins that ship with
CustomNPCs show only while it is installed.

## [1.2.7] - 2026-12-25

Works with 1.2.0 to 1.2.6 on the other side: servers and players can update separately,
only servers and single player worlds need the fix.

### Fixed

- The soulstone keeps the NPC in creative mode. The second click removed the NPC, but
  the stone stayed empty, so there was nothing to put back down. Survival was fine.

An NPC that disappeared this way is not lost: its settings are still saved, and
`/storynpcs npc spawn` with its id puts it back.

## [1.2.6] - 2026-12-25

Replaces 1.2.5: please do not use that one. Works with 1.2.0 to 1.2.5 on the other
side; servers and single player worlds need this update.

### Fixed

- 1.2.5 could stop the game from loading anything saved before Minecraft 1.13. That
  includes old structure files that other mods and datapacks bring along: the first one
  failed to load, and the next one could freeze the server or world. The fix from 1.2.5
  stays: mobs near an NPC keep their gear when a world moves from Minecraft 1.20.1.

## [1.2.5] - 2026-12-25

For worlds that move from Minecraft 1.20.1 to 1.21.1. Works with 1.2.0 to 1.2.4
on the other side: servers and players can update separately, only the server
needs the fix.

### Fixed

- Mobs near an NPC keep their gear when the world moves from Minecraft 1.20.1. One
  NPC in a chunk made the game skip its upgrade for everything else there: weapons
  and armor on zombies and armor stands, items in item frames and items on the
  ground lost their enchantments, names and damage. The NPC's own gear did too.

Update StoryNPCs before you open the old world. Places nobody has visited since the
move are still saved in the old form and come through fine; items that already lost
their data stay plain.

## [1.2.4] - 2026-12-25

Works with 1.2.0 to 1.2.3 on the other side: servers and players can update
separately. The fix needs the update on both sides.

### Fixed

- An NPC's hitbox matches the size set in the editor. A giant can be clicked and hit
  anywhere on its body and no longer only at its feet, and a tiny NPC is no longer
  hit in the air above it. Golem, dragon, slime, crystal and pony shapes get a
  hitbox of their own size too.
- The name and the speech bubble of a big NPC sit above its head and no longer inside
  its body.

Resized NPCs in your world walk as before: a giant still fits through the doors and
under the ceilings of the place you put it in. Melee reach stays the number of blocks
set in the editor.

Known limit, from Minecraft itself: at some heights in the world, an arrow at the head
of an NPC more than about five blocks tall still flies through.

## [1.2.3] - 2026-12-25

Works with 1.2.0, 1.2.1 and 1.2.2 on the other side: servers and players can
update separately. Players need the update to see the portrait fix.

### Fixed

- `/storynpcs quest progress` works from the server console and from command
  blocks, and for an operator who names another player. It was refused with
  "requires permission level 2".
- The portrait in the conversation window shows the whole NPC at any size. A giant
  NPC showed only its leg, and a tiny one was a dot.
- `/storynpcs dialogue markread` and `unmarkread` work for an operator who names
  another player.
- `/storynpcs playerdata clear` really clears the player's data. It said so, but the
  old data came back from a backup file. One copy stays on disk, and the reply says
  how to undo the clear.

### Changed

- `/storynpcs quest progress` still adds to the count, and now says so: "Added 2 to
  objective ... (now 5)". It used to say "Set".
- `/storynpcs template spawn` says what it spawned and where.

## [1.2.2] - 2026-12-25

For worlds that move from Minecraft 1.20.1 to 1.21.1. Works with 1.2.0 and 1.2.1
on the other side: servers and players can update separately.

### Fixed

- Items in a bank keep their enchantments, names, potion effects, dye and
  contents when the world moves from Minecraft 1.20.1. They came out plain, and a
  full shulker box came out empty.
- NPCs keep the enchantments, names and dye of what they wear, hold and drop.
- Scutes in a bank and in NPC items are found under their new name, turtle
  scute. Such a stack could not be taken out of the bank.

Items still in the bank are safe and come out right with this version, also when
the world has already moved. What was taken out before stays plain.

## [1.2.1] - 2026-12-25

Works with 1.2.0 on the other side: servers and players can update separately.

### Fixed

- One NPC that danced, aimed, waved or pointed no longer raises the arms of the
  other NPCs around it, with their swords and shields in front of their faces.
- One sneaking or crawling NPC no longer makes the others sneak.
- Sleeves and jackets in the outer layer of a skin move with the arms and body
  during an emote.

## [1.2.0] - 2026-12-24

Conversations are now written like a script. Worlds and definition files from
1.0 and 1.1 load as they are. Update the server and every client together: 1.1
clients cannot join a 1.2 server.

### Added

- **A new conversation editor.** All lines of the NPC are on the left, in the
  order of the talk. The open line shows what the NPC says, the answers a
  player can give, and what comes after each. **+** beside an answer writes the
  next line. It replaces the old graph screen with its toolbar.
- **Try it** plays the conversation on your own screen before you save. Nothing
  is started, given or run.
- **Map** shows the whole conversation as cards and arrows. Pull a dot to join
  lines, double-click a card to write, scroll to zoom.
- **"The conversation ends"** can be chosen for any answer.
- **Lists to choose from** for quests, items, factions, sounds and services in
  answers and conditions, instead of typed ids. A note under each answer says
  what it does and who can pick it.
- Undo and Redo cover everything in the conversation editor.
- The editor opened from an NPC goes back to that NPC when it is closed.
- In every list, Enter takes the first match of a search.

### Changed

- **Simple** and **All** work in the conversation editor too. Speaker, sound,
  translation keys and copying a conversation as text are under **All**.
- Saving goes to the first thing that is missing and says what it is.

### Fixed

- Messages at the bottom of the editors are colored: red for a
  problem, yellow for unsaved work, green for saved.
- An answer that closes the conversation is no longer reported as a loop.
- Two "only once" answers that lead to the same line no longer disappear
  together when a player picks one of them.

## [1.1.0] - 2026-12-23

NPCs are now made on one screen, and they talk on their own. Worlds and
definition files from 1.0 load as they are. Update the server and every client
together: 1.0 clients cannot join a 1.1 server.

### Added

- **A new NPC editor.** Everything about an NPC is on one screen: Look, Talk,
  Fight, Movement, Role & job, Items, Who sees it and Rules. A live preview
  shows the NPC as you change it. **Simple** shows what most NPCs need, **All**
  shows every setting. It replaces the old editor and its display screen.
- **Starters.** A new NPC from the wand asks what it should be: villager,
  shopkeeper, quest giver, guard, enemy, companion or blank.
- **Lists to choose from** instead of typed ids: skins, sounds (click to hear
  them), items, factions, conversations, quests, scripts and buildings.
- **NPCs say things.** Short lines in a bubble over the head when a player
  clicks them, now and then, when a fight starts, after a win and when
  defeated. `@player` and `@npc` become the names.
- **NPC sounds** for now and then, attacking, being hurt, defeat and footsteps,
  with a voice pitch.
- **Who sees an NPC.** Hide an NPC, or let it turn players away, depending on a
  quest, faction standing, an item, a permission, a conversation they had, the
  time of day, their level or a scoreboard value. Conversations can use the
  same conditions.
- Jobs, services (travel, hire, mail, healing, effects), attacks, protection
  and abilities can be set in game. They needed the YAML file before.
- `/storynpcs npc edit <id>` opens the editor without the wand.

### Changed

- All StoryNPCs screens use the same flat buttons.
- A boss bar set to "in a fight" shows only while the NPC fights.

### Fixed

- The Builder job never built anything. It does now.

## [1.0.1] - 2026-12-22

A small update. Worlds and definition files from 1.0.0 load as they are.

### Changed

- `/storynpcs npc create` and `npc spawn` without coordinates put the NPC two
  blocks in front of you, facing you, instead of inside you.

### Fixed

- Hostile NPCs such as the Goblin Raider no longer warn you like a town guard
  when you hit them. They fight back at once.
- The warnings of peaceful NPCs and guards can be translated.
- The server no longer stops for about a second when a transporter NPC sends a
  player to another dimension.

## [1.0.0] - 2026-12-22

The first stable release. Worlds and definition files from the 0.11 betas load
as they are.

### Added

- **A demo you can play.** `/storynpcs quickstart` builds a small scene: a
  captain with a goblin bounty, a merchant with a shop and a firewood errand, a
  sword for hire, and the goblins. `/storynpcs quickstart remove` cleans it up.
- **Companions for hire.** Players hire them through conversation for a daily
  wage. They follow, stay or guard, fight beside their owner, and their kills
  count for the owner's quests.
- **Services inside conversations.** A dialogue option can open the NPC's shop,
  bank, travel desk, hiring screen, gifts or mail (`OPEN_ROLE`).
- **Travel desks.** Transporter NPCs sell their own destinations with their own
  fees, including places in unloaded chunks.
- **Quests that follow themselves.** Kills, gathered items, visits and talks
  count on their own. Players get an on-screen tracker, pop-ups and a readable
  quest log. Side, height, size and pop-ups are in the mod's config screen.
- **Deliveries.** `consume: true` on a gather objective takes the items when
  the player hands them in. Item tags such as `#minecraft:logs` work as targets.
- **Marks for each player.** A mark with a `quest` shows only while that player
  can start the quest. A yellow `?` shows where a running quest leads next.
- **Equipment & Drops screen** in the NPC editor. Click an item in your own
  inventory to copy it to the NPC, with its enchantments. Weapons, armour and
  drops could only be set in YAML before.
- **Skins**: five bundled NPC skins, skins by player name, and skins from a web
  link. Players can turn web downloads off.
- `/storynpcs report <what happened>` and `/storynpcs feedback <text>`, open to
  every player. The older `/storynpcs beta ...` spelling still works. Files now
  go to `world/storynpcs/support/`, with a size limit.

### Changed

- About a thousand in-game texts moved to the language file and can be
  translated.
- Name, title and mark above an NPC are separate, readable lines.
- NPCs no longer show a glowing outline through walls.
- Shop columns say what you pay and what you get.
- Starter goblins hit softer, so a new player survives the first fight.

### Fixed

- **Memory and save size grew with every NPC that died for good.** Their
  records are now removed.
- NPCs with a missing texture showed the pink and black pattern. They now fall
  back to a default skin.
- Marks set with `/storynpcs npc set marks` drew nothing.
- Defeated or hidden NPCs left their held items floating in the air.
- Labels in the editors were cut off or overlapped.

### Performance

- Large crowds cost less: looking up an NPC's definition no longer parses its
  id again on every use. Numbers are in the [release notes](docs/RELEASE-NOTES.md).

## [0.11.0-beta.6] — 2026-12-22

Update from beta.5: it can crash a server.

### Fixed

- **Server crash while NPCs walk or fight.** An NPC that reached the end of
  its path in the same tick a newer path was requested read past the path's
  end (`IndexOutOfBoundsException` in `Path.getEntityPosAtNode`).
- **Server crash when an NPC dies next to item-collecting mods.** If another
  mod merged or picked up the drop the moment it appeared, the server stopped
  with `count must be between 1 and 99`.
- **Placed NPCs disappeared** once every player had walked far enough away.
- **NPCs with a respawn time did not come back.** They now return to their
  post when the time is up.
- **A lag spike every second** from a search across the whole world, which
  also filled the log with errors next to Create Aeronautics (Sable).
- Spawners no longer add duplicates of NPCs they already own after a restart.
- Links between NPCs survive one of them being in an unloaded chunk.
- Opening a second world in the same session no longer carries over state
  from the first one.
- `/storynpcs reload` applies changed definitions and scripts to NPCs that are
  already in the world.

## [0.11.0-beta.5] — 2026-12-21

### Changed

- **The NPC tools looked like vanilla items.** All nine (wand, dialogue wand,
  cloner, moving path, mounter, NBT book, teleporter, remover, soulstone)
  borrowed vanilla textures such as the blaze rod, barrier and ender pearl.
  Each now has its own icon in one purple-and-gold family (#237).
- The NeoForge mod list now shows a StoryNPCs logo.

## [0.11.0-beta.4] — 2026-12-21

### Fixed

- **NPCs rendered as the default skin with no nameplate.** The client never
  resolved an NPC's definition (its synced id was never copied into the
  client state, and dedicated-server clients have no definitions at all), so
  skins, names, titles and quest marks never drew. The server now syncs a
  render-only view of each NPC (id, display, marks) through entity data.
- **Quest marks written with the singular `mark:` key never showed.** The key
  loads and validates, but the renderer only read `marks:`. Both now render
  (`marks:` wins when both are set).
- **A quest mark turned the whole nameplate its colour.** Only the mark glyph
  takes the mark colour now; name and title keep theirs.
- **Dialogue editor edges drew as solid rectangles.** Edges are now 2 px
  elbow lines with an arrow at the target node; long edge labels are
  shortened to fit their box instead of spilling over nodes.
- **Trade listings showed purchases as "left".** A fresh stall read
  `(0/12 left)`; it now reads `(12/12 left)` and counts down.
- **The dialogue portrait drew the NPC's world nameplate inside its box**,
  cut off at both edges. The portrait no longer draws nameplates.
- **The bank screen showed no item icons and clipped its Withdraw buttons.**
  Rows now show each item's icon (like the trade screen) and the buttons are
  tall enough for their text.
- **The NPC Wand tooltip said right-click edits an NPC.** The editor opens on
  sneak + right-click (plain right-click talks to the NPC); the tooltip now
  says so.

## [0.11.0-beta.3] — 2026-12-21

Third public beta: fixes the save lockout from #233.

### Fixed

- **One broken reference blocked every save in the world (#233).** Every
  save path validated the whole registry, so a single NPC pointing at a
  missing dialogue made all NPC edits, `npc create` and wand-spawns fail
  with `REF_NPC_DIALOGUE_MISSING`. Saves now only reject problems they
  introduce; problems that already existed are reported as warnings.
- **`/storynpcs dialogue delete` could create that broken state.** It now
  refuses to delete a dialogue that NPCs still use and names them.
- **Beta reports now list definition problems** (the broken NPC and the
  missing id), not just content counts.
- Missing item models for the NPC Remover, Soulstone and Teleporter.

## [0.11.0-beta.2] — 2026-10-09

**Second public beta.** Everything since beta.1: the whole authoring and
player UI moved onto the new `client/ui` kit, real-server benchmark
evidence is wired into the release gate, and CustomNPCs SNBT text exports
now import into native definitions.

> **Honest status:** live-runtime benchmarks are now *recorded*, and two
> of the three scenarios missed their performance thresholds on the dev
> server — the gate reports `LIVE_RUNTIME_FAIL` honestly rather than
> hiding it. That is evidence, not a certification claim. Target-runtime
> parity remains uncertified.

### Added

- **Unified client UI kit (`client/ui`)** — `UiTheme` design tokens,
  `UiScreen` base chrome, a retained-mode widget kit (selectable lists,
  scroll regions, form rows, status echo, busy states), and a
  deterministic integer-only layout engine that measures/arranges over
  the logical canvas with guiScale awareness (#198–#200).
- **Screen migrations onto the kit** — authored `CustomGuiScreen`
  layouts wrapped in shared chrome; all eight player panels (quests,
  factions, mail, transport, companions, hire, achievements, carpentry);
  trade and bank screens with buy-left/sell-right columns;
  `DialogueScreen` with a lit in-world NPC preview; NPC editor, display,
  and rules screens; trader/banker admin + authoring hub; quest/faction
  editors; NBT book; and the dialogue editor canvas on theme tokens
  (#203–#209).
- **Post-mutation refresh contract** — refresh payloads correlated to
  in-flight requestIds; pending states on mutation; retry-safe admission
  (#201, #219).
- **CustomNPCs SNBT import** — `CnpcTextExportTranslator` parses real
  CustomNPCs clone exports (SNBT via `TagParser`) into normalized npc
  YAML: identity, texture, stats, regen/respawn, movement (MoveSpeed /20),
  melee range/delay, aggro range, faction link. Dialogs, quests, and other
  CNPC families quarantine with explicit re-scope reasons; binary `.dat`
  world stores stay `UNSUPPORTED_NEEDS_EVIDENCE`. Ships with a
  provenance-recorded real-export corpus under
  `src/test/resources/fixtures/customnpcs/` (#194).
- **Live benchmark evidence** — the population, siege, and stress
  scenarios run inside a real NeoForge dedicated server via GameTest
  (`runLiveBenchmark`) and write `benchmark-live-*.json`; the release gate
  now consumes them (#192).
- **Rendered-screen audit** — all 21 screens verified rendered on a real
  client + dedicated server, then re-captured post-migration
  (`docs/beta/screens/AUDIT.md`, #210).

### Fixed

- `unlock_tab` retries wedged on `DUPLICATE` admission — journaled retries
  now reach the refresh ack (#220).
- Creator tools could not reach NPCs; editor blur fix (#197).
- Trade/bank/mail refresh payloads now correlate to their in-flight
  requestIds (#219).

### Verification & evidence

- 155 suites / 1,503 JUnit tests / 0 failures; 41/41 parity fixtures
  observed; 2,836/2,836 compatibility-report rows in terminal states;
  fingerprint-bound evidence re-generated for beta.2; live MSPT recorded
  for all three benchmark scenarios.

### Known limitations

- **Target-runtime parity: uncertified** — unchanged: no CustomNPCs
  runtime probe exists; behavioral rows are `UNVERIFIED_TARGET_RUNTIME`.
- **Live performance thresholds: FAILED on recorded runs** — population
  p99 50.9 ms and stress p95 86.8 / p99 95.6 ms on the dev box (Windows 11,
  NeoForge 21.1.248, MC 1.21.1); siege passed. The release gate reports
  `LIVE_RUNTIME_FAIL` by design — beta servers running real worlds are how
  this gets resolved.
- CustomNPCs binary `.dat` world stores remain unsupported; SNBT text
  exports import (see above).

## [0.11.0-beta.1] — 2026-10-06

**First public beta.** The complete CustomNPCs-parity program (milestones
M0–M12, issues P0-1 → P11-3) shipped in this release — ~220 commits and
100+ pull requests since v0.10.0.

> **Honest status:** the full feature set is implemented and heavily
> tested headlessly. Parity with the CustomNPCs target runtime is **not
> certified** — that evidence requires live servers; see Known limitations.

### Added

- **Core platform** — 15 typed canonical operations in
  `StoryNpcsApplicationService`; managed actor lifecycle with per-world
  scope identity; capability-based adapter authorization; versioned YAML
  definition families; durable persistence via atomic `.tmp`→rename writes
  with recovery; plain-language YAML diagnostics surfaced in-game.
- **NPC systems** — display variants, MPM cosmetic parts, emote
  animations; stats, melee/ranged combat, ADR-007 resistance/immunity
  contract; authored defeat modes (HIDE statue, FLEE, respawn); AI,
  movement, and targeting vocabulary; inventory, equipment, authored drop
  tables, marks; archetypes, simulation tiers, and LOD; bounded path
  scheduling and squad coordination.
- **Dialogue & quests** — directed-graph dialogue runtime and full editor
  workflow (node/edge editing, delete controls, per-node speaker + sound,
  START_QUEST actions); exactly-once, stale-safe choices; six quest repeat
  modes with cooldowns; objectives, dependencies, rewards; shared-party
  teams; quest mail with overflow delivery.
- **Factions, roles & economy** — inter-faction relationship matrix;
  healer/bard roles; transporter role with locations and unlock tracking;
  all 11 job handlers; companion lifecycle (wages, stages, talents,
  inventory); transactional trader with fail-closed purchase execution;
  banker with the target's six-tab ceiling and durable restock.
- **Creator tools** — persistent templates with capture and anchored
  spawners; movement and utility tools; scriptable world tools; recipes
  and carpentry; linked NPCs, scenes, transforms, timers, and natural
  spawning; custom GUI layouts, model presets, session overlays; NBT book
  tool, chair mount, and fake-living support entities; schematic reader,
  store, and bounded build pipeline with all 27 bundled schematics.
- **Scripting & API** — typed public extension API with server-owned
  capability sessions; bounded Rhino 1.9.1 script host (class shutter,
  instruction/memory budgets, quarantine); command and suggestion parity
  across all 70 classified target leaves; remote, player-data, and config
  administration.
- **Authoring UI** — unified authoring hub; trade/bank admin GUIs;
  per-NPC behavior-rules editor; player-facing screen suite (quest log,
  factions, mail, transport); canonical AI patch-plan apply path with
  snapshot rollback; creator docs, examples, and migration guidance.
- **Migration** — CustomNPCs import contract: plan / dry-run / apply with
  FAIL·SKIP·RENAME·REPLACE conflict policies, per-document quarantine,
  and full rollback. Unsupported formats fail closed rather than guessing.
- **Beta surface** — `/storynpcs beta report [note]` writes a
  self-contained diagnostic bundle to `world/storynpcs/beta/reports/`;
  `/storynpcs beta feedback <text>` appends to `beta/feedback.log`.
- **Player commands** — `quickstart` demo, `me`, `team`, `transport`,
  `mail`, `follower`, plus full `npc`/`dialogue`/`quest`/`faction`/
  `template`/`spawner`/`worldtool` authoring grammars.

### Changed

- `/noppes`-style grammar replaced by the typed `/storynpcs` grammar;
  unified authoring hub instead of 149 target GUI classes; directed-graph
  dialogue instead of fixed option arrays; typed-hook scripting instead of
  arbitrary script source; modernized network protocol. All recorded as
  intentional deviations in the compatibility map.
- Simulation tiers are now live-configurable via `RuntimeTunables`.

### Fixed (notable)

- Panel-action replay could double-charge carpentry/hire commits — the
  admission result is now consumed; a late `closePanel` can no longer
  invalidate a newer screen's session token.
- Dialogue-condition quest-state reads made non-mutating.
- Durable-store recovery hardened after adversarial review; exactly-once
  semantics for faction/transport/mail request ids.
- YAML boundary strictness: unknown fields fail closed; alias-resolution
  drift corrected.

### Verification & evidence

- 146 suites / 1,440 JUnit tests / 0 failures; 41/41 parity fixtures
  observed; 2,836/2,836 compatibility-report rows in terminal states;
  headless + live-GameTest benchmark artifacts; fingerprint-bound fixture
  reports; truth-gate and feature-status contradiction checking.

### Known limitations

- **Target-runtime parity: uncertified.** No CustomNPCs runtime probe
  exists; behavioral rows are `UNVERIFIED_TARGET_RUNTIME` and the release
  gate stays `BLOCKED` by design. Tracked in #192/#193/#194.
- Live-server MSPT and rendered-screen behavior are unverified; GUI logic
  is tested headlessly via ScreenModel contracts.
- CustomNPCs world/NBT import is `UNSUPPORTED_NEEDS_EVIDENCE` until a real
  export sample exists (#194).

## [0.10.0] — 2026-09-18

Authoring-tools release: five authoring wands and a creative tab;
`NpcEditorScreen`; `/storynpcs npc create` scaffolding; in-game YAML
validation diagnostics; `/storynpcs quickstart` guided demo; dialogue
speaker/sound/consequence editor fields; live-server test suite.

## Earlier

v0.1.0 – v0.9.0 were internal platform bring-up (entities, YAML loading,
dialogue engine, persistence groundwork). See git history for detail.

# Settings for servers and modpacks

Everything here can be changed without code, by the owner of a server, a modpack maker or the
player of a single world. NPCs, quests, shops and conversations have their own files and editors:
see the [quickstart](creator/QUICKSTART.md).

## Where the settings are

| File | What it is for |
| --- | --- |
| `config/storynpcs-server.toml` | The rules of the server, or of your single player worlds. |
| `<world>/serverconfig/storynpcs-server.toml` | A copy of that file for one world. It wins over the one in `config/`. |
| `config/storynpcs-client.toml` | What one player sees, such as the quest tracker. |

StoryNPCs writes `storynpcs-server.toml` when a world starts for the first time. To ship your own
rules in a modpack, put the file in `config/`. You can leave lines out: they get their default.

A number that is too low or too high becomes the nearest one that is allowed. Any other value that is
not allowed goes back to its default. The log says when a file was corrected. The game sends this file
to every player who joins, so it holds nothing secret.

## Change a setting while the server runs

These commands need operator level 2 or the [permission](#permissions) `storynpcs.admin`. They also work from the console and from command blocks.

| Command | What it does |
| --- | --- |
| `/storynpcs config` | Lists the settings in groups. What you changed is yellow, with its default beside it. |
| `/storynpcs config list <group>` | Lists every setting of one group. |
| `/storynpcs config get <setting>` | Explains one setting: its value, what it does, what it takes. |
| `/storynpcs config set <setting> <value>` | Changes it. |
| `/storynpcs config add <setting> <entry>` | Adds something to a list. `remove` takes it out. |
| `/storynpcs config reset <setting>` | Back to the default. |

A change applies at once and is saved in the file. You can also edit the file while the server runs:
the game notices when you save it. In single player there is a screen for it as well:
**Mods > StoryNPCs > Config > Rules of this world**.

StoryNPCs 1.5 and older saved changes in the world, in `storynpcs/admin/runtime_tunables.json`. They
still count for that world, over the file, until you set or reset the same setting.

## Permissions

Operators of level 2 may use everything. With a permission mod such as LuckPerms you can also give
somebody only a part of it, or take a part away from an operator:

| Permission | What it allows |
| --- | --- |
| `storynpcs.admin` | Everything below, and alone: settings, `/storynpcs reload`, imports, earlier versions, scripts, screen layouts, the NBT book. |
| `storynpcs.npcs` | To make, change, place and remove NPCs, with commands, the editor and the NPC tools. This includes their shops, animations, templates and links. |
| `storynpcs.dialogues` | To write conversations. |
| `storynpcs.quests` | To write quests. |
| `storynpcs.factions` | To make and change factions. |
| `storynpcs.scenes` | To make and play scenes, and to use timers. |
| `storynpcs.spawns` | Spawners and wild NPCs. |
| `storynpcs.recipes` | Recipes of the carpentry bench. |
| `storynpcs.travel` | Travel places. They can also travel without the NPC that sells the trip. |
| `storynpcs.regions` | Regions. They can also enter every region and do what it forbids, see `regions.staffBypass`. |
| `storynpcs.events` | World events: to make and change them, and to begin and end them by hand. |
| `storynpcs.boards` | Making quest boards, opening them for players and giving players new tasks. Everybody can use a board without it. |
| `storynpcs.dungeons` | Dungeons: to build and change them, to open them for players, and to end them by hand. Everybody can go into one that is opened for them without it. |
| `storynpcs.sites` | Changing places: to make them, build their looks and show looks to players. |
| `storynpcs.checks` | Skill checks: making the skills and their bonuses, rolling for players, and letting them try again. Putting a check on an answer needs `storynpcs.dialogues`. Everybody can see their own bonuses without it. |
| `storynpcs.titles` | Making titles, and giving them to players and taking them. Everybody can wear their own without it. |
| `storynpcs.coins` | Giving, taking and setting coins of players, and seeing how many somebody has. Everybody can see and send their own without it. |
| `storynpcs.auctions` | Seeing what everybody sells at auctioneers, taking it off the market, and opening the auctions for players anywhere. Everybody can buy and sell at an auctioneer without it. |
| `storynpcs.players` | To see and change quests, faction standing, mail and bank vaults of other players, to leave players out of ranking boards, and to give the item in a player's hand a level (`gear`). This includes the lists of all quests, conversations and factions. |
| `storynpcs.build` | `/storynpcs schema`, and changing StoryNPCs blocks. Placing such a block also needs operator level 2, as for command blocks. |
| `storynpcs.zones` | To place, take away and save whole zones with `/storynpcs zone`. A zone brings its own NPCs, quests and scripts, so give this only to people you trust with all of them. |
| `storynpcs.bosses` | To run boss fights by hand with `/storynpcs boss`: start one, choose the phase or the attack, make the boss start over. To change a fight they also need `storynpcs.npcs`. |

For example, `/lp group builder permission set storynpcs.npcs true` lets builders work on NPCs without
making them operators.

The server runs the commands inside quests, conversations, scenes, world events and dungeons with rights of its own. Only
`storynpcs.admin` can add such commands, so that nobody makes themselves an operator with a quest.

## All settings

| Setting | Default | Takes | What it does |
| --- | --- | --- | --- |
| `guide.enabled` | `true` | true or false | Whether players are guided at all. Without it the journal lists only their own quests. |
| `guide.arrows` | `true` | true or false | Arrows, distances and "Show the way" in the journal. |
| `guide.suggestRangeBlocks` | `96` | 0 to 1024 | How near a quest must start for a player without a quest to hear of it. 0 is never. |
| `guide.journalQuests` | `true` | true or false | Whether the journal lists quests that the player can start. |
| `guide.journalBosses` | `true` | true or false | Whether the journal lists bosses. |
| `guide.journalPlaces` | `true` | true or false | Whether the journal lists travel places. |
| `guide.journalEvents` | `true` | true or false | Whether the journal lists the world events that go on and when the next ones come. |
| `guide.journalDungeons` | `true` | true or false | Whether the journal of players lists the dungeons of this world, with their times. |
| `guide.trackerQuests` | `3` | 0 to 10 | The most quests that a player sees at the edge of the screen. Players can choose fewer for themselves. |
| `guide.trackerSteps` | `5` | 1 to 16 | How many steps of each quest are shown there. Open steps come first. |
| `escort.keepUpBlocks` | `32` | 8 to 128 | How far players can walk ahead of somebody they escort before that one stops and waits. |
| `escort.waitSeconds` | `60` | 5 to 3600 | How long somebody waits for the players who escort them. Then the step begins anew. |
| `escort.readySeconds` | `10` | 0 to 300 | How long players have to get ready before the first wave comes. |
| `escort.breakSeconds` | `5` | 0 to 300 | The pause between two waves. |
| `party.enabled` | `true` | true or false | Whether there are parties, also those of FTB Teams. Parties that exist are kept until you turn them on again. |
| `party.rangeBlocks` | `64` | 8 to 512 | How near members share kills, visits and talks. |
| `party.maxMembers` | `8` | 2 to 40 | The largest party made in StoryNPCs. |
| `loot.defaultRule` | `ANYONE` | ANYONE, LAST_HIT, PARTY, FIGHTERS | Who gets the drops of NPCs that do not say so themselves. |
| `loot.fighterSeconds` | `300` | 10 to 3600 | How long a hit or a heal makes somebody a fighter. |
| `loot.walkBlocks` | `16` | 0 to 64 | Players farther from the body than this find their own drops at their feet. |
| `bosses.enabled` | `true` | true or false | Whether there are boss fights. Without them a boss fights like any other NPC, and running fights end. |
| `bosses.growWithPlayers` | `true` | true or false | Whether bosses get stronger with each player who joins the fight, as their files say. |
| `bosses.healthPercent` | `100` | 10 to 1000 | Health of every boss in a fight, in percent of what its file says. Counts from the next fight on. |
| `bosses.damagePercent` | `100` | 0 to 1000 | Damage that every boss does in a fight, in percent. |
| `bosses.warningPercent` | `100` | 50 to 500 | How long bosses warn before an attack lands, in percent of what their files say. More is easier. |
| `bosses.startOver` | `true` | true or false | Whether a boss heals and starts over when no fighter is left, as its file says. |
| `bosses.hurtOnlyFromArena` | `true` | true or false | Whether only players inside the arena can hurt a boss, so that nobody shoots it from where it can't reach them. |
| `bosses.dropLog` | `true` | true or false | Whether the journal shows how often a player beat each boss, what it can drop, and what of that they have. When it is off, everything is still counted. |
| `bosses.dropLogMissing` | `ITEM` | ITEM, UNKNOWN | How the log shows a drop that the player has not got yet: the faint ITEM with its name, or UNKNOWN, a question mark. |
| `bosses.dropLogChances` | `false` | true or false | Whether the log tells how likely each drop is. |
| `bosses.dropLogAnnounce` | `true` | true or false | Whether players read in the chat when a drop is new in their log. |
| `levels.enabled` | `true` | true or false | Whether NPCs have the levels of their files. Without them each NPC has exactly the health, damage and drops that are written there. |
| `levels.maxLevel` | `100` | 1 to 1000 | The highest level of NPCs and players. |
| `levels.showOnNpcs` | `true` | true or false | Whether players see the level of an NPC next to its name. |
| `levels.announce` | `true` | true or false | Whether players are told when they reach a new level. Only in worlds where an NPC or a region has a level. |
| `levels.playerLevelFrom` | `EARNED_XP` | EARNED_XP, XP_LEVEL, LIFEPATH, SCOREBOARD | What the level of a player is. EARNED_XP: all experience ever earned, so that enchanting and dying cost no level. XP_LEVEL: the green number above the hotbar. LIFEPATH: the highest skill level in Lifepath, which is not made for this Minecraft version yet; until then it is the same as EARNED_XP. SCOREBOARD: the score in an objective, which commands and other mods can set. |
| `levels.xpNeededPercent` | `100` | 1 to 10000 | How much experience a level takes with EARNED_XP, in percent of what the game itself asks for. |
| `levels.scoreboardObjective` | `level` | a word | The name of the objective for SCOREBOARD. |
| `levels.lifepathSkills` | `[]` | ids, or modid:* for all of a mod | The skills that count for LIFEPATH. An empty list is all of them. Lifepath is not made for this Minecraft version yet, so this does nothing. |
| `levels.partyLevel` | `AVERAGE` | AVERAGE, HIGHEST | The level that a party has for NPCs who follow the level of players: that of its members nearby on AVERAGE, or that of the HIGHEST. |
| `levels.healthPerLevelPercent` | `10` | 0 to 1000 | How much health an NPC gains with each level, in percent of its health at level 1. |
| `levels.damagePerLevelPercent` | `5` | 0 to 1000 | How much damage an NPC gains with each level, in percent of its damage at level 1. |
| `levels.xpPerLevelPercent` | `10` | 0 to 1000 | How much more experience an NPC gives with each level, in percent of its experience at level 1. |
| `levels.eliteHealthPercent` | `200` | 1 to 10000 | The health of an elite, in percent of a normal NPC. |
| `levels.eliteDamagePercent` | `130` | 1 to 10000 | The damage of an elite, in percent of a normal NPC. |
| `levels.eliteXpPercent` | `200` | 0 to 10000 | The experience that an elite gives, in percent of a normal NPC. |
| `levels.bossHealthPercent` | `400` | 1 to 10000 | The health of a boss, in percent of a normal NPC. |
| `levels.bossDamagePercent` | `150` | 1 to 10000 | The damage of a boss, in percent of a normal NPC. |
| `levels.bossXpPercent` | `500` | 0 to 10000 | The experience that a boss gives, in percent of a normal NPC. |
| `levels.fullXpLevelsBelow` | `0` | 0 to 1000 | An NPC that is more levels than this below a player gives them 20 percent less experience for each further level. 0 is always all of it. |
| `regions.enabled` | `true` | true or false | Whether regions do anything. Off, the world is as if there were none; their files stay. |
| `regions.showNames` | `true` | true or false | Whether players see the name of a region when they enter it. |
| `regions.announceAgainSeconds` | `60` | 0 to 86400 | How long a player who comes back does not see the name, text and sound of the same region again. |
| `regions.music` | `true` | true or false | Whether players hear the music of a region. |
| `regions.discovery` | `true` | true or false | Whether players find regions, with the experience for it, the first time they are there. |
| `regions.enterLimits` | `true` | true or false | Whether regions can turn away players who have too low a level or do not meet the conditions. |
| `regions.rules` | `true` | true or false | Whether regions can forbid building, opening containers, fights between players and more. |
| `regions.staffBypass` | `true` | true or false | Whether players with the permission storynpcs.regions may enter every region and do everything there. |
| `events.enabled` | `true` | true or false | Whether there are world events. Turning them off ends those that run, without a result, and frees occupied places. |
| `events.startByThemselves` | `true` | true or false | Whether events begin at the times of their files and when players come near. Otherwise only commands begin them. |
| `events.maxRunning` | `5` | 1 to 100 | The most events at the same time. Occupied places do not count. |
| `events.maxEnemies` | `100` | 1 to 1000 | The most enemies of all events in the world at the same time. The others wait until there is room. |
| `events.growWithPlayers` | `true` | true or false | Whether events get stronger with each player who takes part, as their files say. |
| `events.healthPercent` | `100` | 10 to 1000 | Health of the enemies in events, in percent. NPCs with a boss fight go by bosses.healthPercent. |
| `events.damagePercent` | `100` | 0 to 1000 | Damage that the enemies in events do, in percent. NPCs with a boss fight go by bosses.damagePercent. |
| `events.rewards` | `true` | true or false | Whether events give the rewards of their files. Those already earned are still given. |
| `events.occupation` | `true` | true or false | Whether the enemies hold the place after a lost event, as its file says. Off, they leave every place they hold. |
| `events.announce` | `true` | true or false | Whether the chat tells players who are not there that an event begins and how it ends. |
| `events.showBar` | `true` | true or false | Whether those who take part see a bar with the goal at the top of the screen. |
| `events.showTitles` | `true` | true or false | Whether those who take part see the start of each stage and the result in the middle of the screen. |
| `events.glowLastEnemies` | `3` | 0 to 100 | When only so many enemies are left, they can be seen through walls. 0 is never. |
| `events.pauseWhenNobodyIsOnline` | `true` | true or false | Whether running events wait while no player is on the server, so that nobody loses a village overnight. |
| `events.timeZone` | `server` | server, or a time zone such as Europe/Bucharest | The clock for the times and days of events, such as Europe/Bucharest or America/New_York. "server" is the clock of the machine. |
| `titles.enabled` | `true` | true or false | Whether players earn and wear titles. When it is off, nobody loses what they have. |
| `titles.overHead` | `true` | true or false | Whether the title is shown above the name over the head. |
| `titles.inTabList` | `true` | true or false | Whether the title is shown behind the name in the list of players. Prefixes and colors of other mods stay. |
| `titles.inChat` | `false` | true or false | Whether the title is shown behind the name in chat, death messages and other messages. Prefixes and colors of other mods stay. |
| `titles.announce` | `PLAYER` | NOBODY, PLAYER, EVERYBODY | Who reads in the chat that a player earned a title. |
| `boards.enabled` | `true` | true or false | Whether players can use quest boards. Off, they can still finish the tasks they have begun. |
| `boards.swaps` | `true` | true or false | Whether players can swap a task for another one, as the files of the boards say. |
| `boards.chests` | `true` | true or false | Whether players can open the chest of a board. Those they have earned wait until it is on again. |
| `boards.sharing` | `true` | true or false | Whether a player can share a task from a board with the members of their party who are near. |
| `dungeons.enabled` | `true` | true or false | Whether players can go into dungeons. Turning them off ends those that run and brings everybody back. |
| `dungeons.maxCopies` | `10` | 1 to 1000 | How many copies of dungeons there can be at the same time. Other parties wait in line. Each file can set a lower number for its dungeon. |
| `dungeons.openAnywhere` | `false` | true or false | Whether players can go into every dungeon from their journal, wherever they are. Otherwise somebody has to open it for them, such as an NPC or a command block. |
| `dungeons.random` | `true` | true or false | Whether players can let the server choose a dungeon, for a bonus once a day. |
| `dungeons.readySeconds` | `45` | 10 to 600 | How long the members of a party have to say that they come along. Who does not answer stays where they are. |
| `dungeons.safeSeconds` | `4` | 0 to 60 | How long nobody can hurt players after they went into a dungeon or came back to a checkpoint. Slow computers still load the place then. |
| `dungeons.leaveSeconds` | `60` | 5 to 3600 | How long players can stay in a dungeon after they have won, to open the chest and look around. |
| `dungeons.emptySeconds` | `300` | 10 to 7200 | How long a dungeon waits for players who left or lost their connection when nobody is in it any more. |
| `dungeons.showBar` | `true` | true or false | Whether players see a bar with the goal, the time and the lives at the top of the screen. |
| `dungeons.showTitles` | `true` | true or false | Whether players see the start of each room and the result in the middle of the screen. |
| `dungeons.buildMilliseconds` | `8` | 1 to 40 | How much of each tick of 50 milliseconds goes into building copies. More is faster, but slows a busy server down. |
| `sites.enabled` | `true` | true or false | Whether players see the looks of sites. When it is off, everybody sees the world as it is. |
| `sites.fade` | `true` | true or false | Whether the screen goes black for a moment when a place changes around a player. Each site can turn it off for itself. |
| `sites.messages` | `true` | true or false | Whether players read and hear what a look says when a place changes to it. |
| `checks.enabled` | `true` | true or false | Whether answers with a skill check are rolled. Off, they all work without a roll, as if the player had succeeded. |
| `checks.dice` | `1d20` | none, or dice such as 1d20, 2d6 or 1d100 | What is rolled, unless the file of a skill check names its own dice. With none there is no luck: the bonus of the player has to reach the difficulty. |
| `checks.extremesDecide` | `true` | true or false | Whether the best roll always succeeds and the worst one always fails, such as a 20 and a 1 on 1d20. |
| `checks.show` | `CHANCE` | CHANCE, DIFFICULTY, NOTHING | What players see on an answer before they choose it. CHANCE: how likely it works, with what helps them. DIFFICULTY: the number they need, with what helps them. NOTHING: only the name of the skill. |
| `checks.showLocked` | `true` | true or false | Whether players still see an answer that they can't try again yet, in gray and with the reason. Off, it is gone until then. |
| `checks.retryMinutes` | `20` | 0 to 525600 | How many minutes of real time players wait before they can try a failed check again, unless the answer says something else. |
| `days.timeZone` | `UTC` | server, or a time zone such as Europe/Bucharest | The clock that days go by, such as Europe/Bucharest or America/New_York. "server" is the clock of the machine. |
| `days.startHour` | `0` | 0 to 23 | The hour at which a new day begins. With 4, players who are up late still finish the day before. |
| `days.weekStart` | `MONDAY` | MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY | The day on which a new week begins. |
| `rankings.enabled` | `true` | true or false | Whether ranking boards show anybody. When it is off, everything is still counted. |
| `rankings.refreshSeconds` | `60` | 5 to 3600 | How often boards bring their numbers up to date. |
| `rankings.hideOperators` | `false` | true or false | Whether operators are left out, so that tests and gifts of the staff take nobody's place. |
| `rankings.hideBanned` | `true` | true or false | Whether banned players are left out. |
| `rankings.listPlayers` | `100` | 10 to 500 | How many players the list has that opens with a click on a board. |
| `scenes.camera` | `true` | true or false | Whether scenes with a camera are cutscenes. Without it players see them with their own eyes, like any other scene. |
| `scenes.skip` | `AS_MADE` | AS_MADE, ALWAYS, NEVER | Whether players can skip cutscenes. AS_MADE is what the file of each scene says. |
| `scenes.protect` | `true` | true or false | Whether players take no damage while they see a cutscene, and no monster goes after them. |
| `coins.wallet` | `true` | true or false | Whether players have a wallet, which coins go into by themselves. Without it coins are items like any other, and what is in the wallets stays there until you turn them on again. |
| `coins.name` | empty | up to 32 characters | What your server calls coins, such as Gold or Crowns. Empty is the usual word. |
| `coins.nameOne` | empty | up to 32 characters | The same word for a single one, such as Crown. Empty is the same as coins.name. |
| `coins.starting` | `0` | 0 to 1000000000 | How many coins every player finds in the wallet on the first visit. |
| `coins.mostInWallet` | `1000000000` | 1 to 1000000000 | The most coins a wallet holds. What is more comes as items. |
| `coins.paying` | `true` | true or false | Whether players can send each other coins with /storynpcs coins pay. |
| `coins.withdrawing` | `true` | true or false | Whether players can take coins out of the wallet as an item with /storynpcs coins withdraw. |
| `coins.deathLossPercent` | `0` | 0 to 100 | How much of the wallet a player drops when they die, in percent. Nothing with the game rule keepInventory. |
| `shops.enabled` | `true` | true or false | Whether players can trade with NPCs. An NPC with another service offers that one instead. |
| `banks.enabled` | `true` | true or false | Whether players can open banks. What is inside stays there until you turn them on again. |
| `travel.enabled` | `true` | true or false | Whether players can travel to travel places. |
| `travel.withoutNpc` | `true` | true or false | Whether players can also travel with a command, to places they have unlocked and no NPC sells. |
| `travel.noticeBlocks` | `10` | 1 to 64 | How near a player must come to discover the place of an NPC that offers travel. |
| `companions.hiring` | `true` | true or false | Whether players can hire companions. Those already hired stay with their player. |
| `trainers.enabled` | `true` | true or false | Whether players can take lessons from trainers. |
| `blacksmiths.enabled` | `true` | true or false | Whether players can have gear upgraded. The levels that gear already has stay and keep working. |
| `blacksmiths.percentPerLevel` | `5` | 0 to 100 | How much stronger each level makes an item: 5 means that a sword +4 deals 20 percent more damage. 0 turns the effect off. |
| `blacksmiths.attributes` | `[minecraft:attack_damage, minecraft:armor, minecraft:armor_toughness]` | ids, or modid:* for all of a mod | Which numbers of weapons, armor and other worn items grow with the level. Attributes of other mods work too, such as irons_spellbooks:spell_power. |
| `blacksmiths.rangedDamage` | `true` | true or false | Whether shots from upgraded bows, crossbows and tridents deal more damage. |
| `blacksmiths.miningSpeed` | `true` | true or false | Whether upgraded tools dig faster. |
| `blacksmiths.announceFrom` | `9` | 0 to 99 | The whole server is told when a player gets an item to this level or a higher one. 0 = never. |
| `auctions.enabled` | `true` | true or false | Whether players can buy and sell at auctioneers. Without it they can still collect what is theirs. |
| `auctions.saleFeePercent` | `5` | 0 to 100 | How much of the price the auctioneer keeps when something is sold, in percent. An NPC can have a fee of its own. |
| `auctions.listingFeePercent` | `0` | 0 to 100 | What a player pays to offer something, in percent of the price. Nobody gets it back. An NPC can have a fee of its own. |
| `auctions.listingsPerPlayer` | `10` | 1 to 200 | How many things a player can offer at the same time. Things that came back count until they are collected. |
| `auctions.mostListings` | `2000` | 10 to 10000 | The most things on sale on the whole server. |
| `auctions.defaultHours` | `24` | 1 to 720 | How many hours something is on sale when the player does not choose. The time also passes while the server is off. |
| `auctions.maxHours` | `72` | 1 to 720 | The most hours that a player can choose. |
| `auctions.minPrice` | `1` | 1 to 1000000000 | The lowest price. |
| `auctions.maxPrice` | `1000000000` | 1 to 1000000000 | The highest price. |
| `auctions.blockedItems` | `[]` | ids, #tags, or modid:* for all of a mod | Items that nobody can sell to other players, also not inside of a box. |
| `routines.enabled` | `true` | true or false | Whether NPCs live by the daily routines in their files. Off, they go home and do the same all day. |
| `routines.spreadMinutes` | `10` | 0 to 60 | Each NPC sets out up to so many minutes of the game later than its file says, so that a village does not move all at once. 0 is on the minute. |
| `routines.catchUpBlocks` | `48` | 16 to 128 | When no player is this near to an NPC and to where it goes, it is there at once instead of walking. |
| `routines.fetchFarNpcs` | `true` | true or false | Whether NPCs also come to players from parts of the world that are not loaded, such as a home far from the tavern. Loads their chunks for ten seconds. |
| `mail.betweenPlayers` | `true` | true or false | Whether players can write to each other. Letters from quests and scripts always arrive. |
| `mail.maxLetterLength` | `2048` | 16 to 2048 | The most characters in a letter that a player writes. |
| `mail.maxFromOneSender` | `8` | 1 to 256 | How many letters of the same sender a mailbox holds. The receiver must delete some before the sender can write again. |
| `mail.mailboxSize` | `256` | 16 to 256 | How many letters a mailbox holds. When it is full, each new letter removes the oldest one. |
| `speech.fightLineSeconds` | `10` | 0 to 600 | How long an NPC waits after a battle cry before it says another one. |
| `starterContent.enabled` | `true` | true or false | Whether a world without any content gets them when it starts. /storynpcs quickstart always adds them. |
| `report.byPlayers` | `true` | true or false | Whether everybody can use /storynpcs report and feedback, which save a file on the server. Otherwise only operators and those with a StoryNPCs permission can. |
| `naturalSpawn.enabled` | `true` | true or false | Whether new wild NPCs appear. Those already there stay until they despawn. |
| `naturalSpawn.checkSeconds` | `10` | 1 to 3600 | How often a wild NPC may appear in each dimension. |
| `naturalSpawn.maxPerDimension` | `0` | 0 to 10000 | The most wild NPCs in one dimension, for all rules together. 0 is no limit besides those of the rules. |
| `naturalSpawn.blockedDimensions` | `[]` | ids, or modid:* for all of a mod | Dimensions where no wild NPCs appear, whatever the rules say. |
| `chunkLoader.enabled` | `true` | true or false | Whether NPCs with that job keep chunks loaded. When it is off, they let go of the chunks they hold. On again, one in a chunk that is not loaded starts when a player comes near. |
| `chunkLoader.maxRadiusChunks` | `3` | 0 to 4 | The most chunks in each direction that one NPC keeps loaded. 0 is only the chunk it stands in. |
| `farmer.maxRadiusBlocks` | `16` | 1 to 32 | The largest field of a farmer, in blocks from its middle. A larger radius in the file of an NPC counts as this. |
| `history.versions` | `20` | 0 to 500 | How many are kept of each file. 0 keeps none. |
| `dialogue.token.expiry.ticks` | `600` | 20 to 72000 | How long a player can take to pick an answer, in ticks (20 are a second). |
| `dialogue.token.max.pending` | `256` | 16 to 65536 | How many answers on offer the server remembers, for all players together. |
| `script.enabled` | `true` | true or false | Whether scripts run. Without them their NPCs and blocks do everything else as usual. |
| `script.commandPermission` | `2` | 0 to 4 | Operator level of the commands that scripts and scenes run. 2 is that of a command block. By command, nobody can set it higher than their own level. |
| `script.stopAfterFailures` | `3` | 1 to 1000 | A script that fails or is too slow this many times in a row is stopped. |
| `script.tick.aggregate.nanos` | `4000000` | 500000 to 100000000 | Time for all scripts together in one tick, in nanoseconds (1000000 are a millisecond). |
| `script.hook.tick.nanos` | `1000000` | 100000 to 50000000 | Time for one run of a script's tick hook, in nanoseconds. |
| `script.hook.standard.nanos` | `5000000` | 100000 to 50000000 | Time for one run of any other hook, in nanoseconds. |
| `lifepath.enabled` | `true` | true or false | Whether conversations, quests and NPCs work together with Lifepath. Without it their conditions about skills, species and specializations are not met, and skill XP is left out. Lifepath is not made for this Minecraft version yet, so this does nothing. |
| `lifepath.multiplyXp` | `false` | true or false | Whether the XP multipliers of Lifepath count for skill XP that quests and NPCs give. Without them players get exactly the amount that is shown. Lifepath is not made for this Minecraft version yet, so this does nothing. |
| `irons_spellbooks.enabled` | `true` | true or false | Whether conversations, quests and NPCs work together with Iron's Spells 'n Spellbooks. Without it NPCs cast none of its spells, conditions about spells are not met, and scrolls as a reward are left out. The mod is not made for this Minecraft version yet, so this does nothing. |
| `irons_spellbooks.npcsCast` | `true` | true or false | Whether NPCs cast the spells that their authors gave them. Without it they fight with everything else they have. |
| `irons_spellbooks.npcDamagePercent` | `100` | 0 to 1000 | Damage of the spells that NPCs cast, in percent of what the spell does by itself. |
| `irons_spellbooks.notForNpcs` | `[]` | ids, or modid:* for all of a mod | Spells that no NPC casts, whatever its author chose. |
| `farmersdelight.enabled` | `true` | true or false | Whether NPCs and quests work together with Farmer's Delight. Without it cooks rest, and meals do not count for quests. The mod is not made for this Minecraft version yet, so this does nothing. |
| `farmersdelight.cookRadiusBlocks` | `16` | 1 to 32 | How far a cook looks for its cooking pot and its chests, in blocks. A larger radius in the file of an NPC counts as this. |
| `schematic.build.enabled` | `true` | true or false | Whether anything is built, by commands, blocks, zones and NPCs. What is half done waits until you turn it on again. |
| `schematic.build.maxActive` | `4` | 1 to 64 | The most buildings going up at the same time, besides those that NPCs build by hand. |
| `schematic.build.blocks_per_tick` | `512` | 16 to 65536 | Blocks placed in one tick, for all buildings together that are not built by hand. |
| `sim.band.active` | `64` | 1 to 4096 | Up to this distance NPCs are "active". |
| `sim.band.nearby` | `128` | 1 to 4096 | Up to this distance they are "nearby". |
| `sim.band.distant` | `256` | 1 to 4096 | Up to this distance they are "distant". |
| `sim.band.dormant` | `512` | 1 to 4096 | Up to this distance they are "dormant", further away "unloaded". More than 512 is the same as 512. |
| `sim.budget.active.sensing` | `1` | -1 to 72000 | How often NPCs that are "active" look for enemies, in ticks. -1 is never. |
| `sim.budget.active.pathing` | `1` | -1 to 72000 | How often NPCs that are "active" look for a way, in ticks. -1 is never. |
| `sim.budget.active.animation` | `1` | -1 to 72000 | How often NPCs that are "active" refresh their boss bar, in ticks. -1 is never. |
| `sim.budget.active.combat` | `1` | -1 to 72000 | How often NPCs that are "active" decide what to do in a fight, in ticks. -1 is never. |
| `sim.budget.nearby.sensing` | `2` | -1 to 72000 | How often NPCs that are "nearby" look for enemies, in ticks. -1 is never. |
| `sim.budget.nearby.pathing` | `4` | -1 to 72000 | How often NPCs that are "nearby" look for a way, in ticks. -1 is never. |
| `sim.budget.nearby.animation` | `2` | -1 to 72000 | How often NPCs that are "nearby" refresh their boss bar, in ticks. -1 is never. |
| `sim.budget.nearby.combat` | `2` | -1 to 72000 | How often NPCs that are "nearby" decide what to do in a fight, in ticks. -1 is never. |
| `sim.budget.distant.sensing` | `10` | -1 to 72000 | How often NPCs that are "distant" look for enemies, in ticks. -1 is never. |
| `sim.budget.distant.pathing` | `20` | -1 to 72000 | How often NPCs that are "distant" look for a way, in ticks. -1 is never. |
| `sim.budget.distant.animation` | `-1` | -1 to 72000 | How often NPCs that are "distant" refresh their boss bar, in ticks. -1 is never. |
| `sim.budget.distant.combat` | `20` | -1 to 72000 | How often NPCs that are "distant" decide what to do in a fight, in ticks. -1 is never. |
| `sim.budget.dormant.sensing` | `-1` | -1 to 72000 | How often NPCs that are "dormant" look for enemies, in ticks. -1 is never. |
| `sim.budget.dormant.pathing` | `-1` | -1 to 72000 | How often NPCs that are "dormant" look for a way, in ticks. -1 is never. |
| `sim.budget.dormant.animation` | `-1` | -1 to 72000 | How often NPCs that are "dormant" refresh their boss bar, in ticks. -1 is never. |
| `sim.budget.dormant.combat` | `-1` | -1 to 72000 | How often NPCs that are "dormant" decide what to do in a fight, in ticks. -1 is never. |
| `sim.budget.unloaded.sensing` | `-1` | -1 to 72000 | How often NPCs that are "unloaded" look for enemies, in ticks. -1 is never. |
| `sim.budget.unloaded.pathing` | `-1` | -1 to 72000 | How often NPCs that are "unloaded" look for a way, in ticks. -1 is never. |
| `sim.budget.unloaded.animation` | `-1` | -1 to 72000 | How often NPCs that are "unloaded" refresh their boss bar, in ticks. -1 is never. |
| `sim.budget.unloaded.combat` | `-1` | -1 to 72000 | How often NPCs that are "unloaded" decide what to do in a fight, in ticks. -1 is never. |

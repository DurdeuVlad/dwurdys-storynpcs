# Coins: money for your world

A coin can be the price of anything an NPC asks for, and the reward for anything a player does. Coins go into a **wallet**, so they take no space in the inventory and are not lost in a chest somewhere.

The mining town [Karrowmoor](ZONES.md#karrowmoor-a-mining-town-for-level-16-and-up) has all of it at work: a bank, a money changer, shops, wages and rewards in coins.

- [Ask for coins](#ask-for-coins)
- [Give coins](#give-coins)
- [What players do with them](#what-players-do-with-them)
- [Coins as items](#coins-as-items)
- [Conversations and scripts](#conversations-and-scripts)
- [Keep money worth something](#keep-money-worth-something)
- [Commands](#commands)
- [Settings](#settings)

Nothing changes by itself: NPCs that take emeralds go on taking emeralds until you change their price.

## Ask for coins

Wherever a price can be an item, choose **Coin**. It is the first one in the list of items:

- offers of a shop, as the price, as the second price, or as what the shop gives, so that a merchant can buy wheat for coins
- a new page in a bank vault, a trip to a travel place, the wage of a companion, a lesson of a trainer, an upgrade by a [blacksmith](BLACKSMITH.md)
- new tasks and swaps on a [quest board](BOARDS.md)
- what players sell to each other at an [auctioneer](AUCTIONS.md)
- the postage that a mail NPC asks for a letter

A price in coins can be any number up to 1,000,000,000. Every other item ends at a stack of 64 in a shop. In files the item is `storynpcs:coin`.

## Give coins

- **Quests**, [boards](BOARDS.md), [events](EVENTS.md): the reward **Item**, with the item Coin and any amount.
- **NPCs that are defeated**: in the editor under **Items**, **Coins, min** and **Coins, max**. They grow with the [level](LEVELS.md) of the NPC like its XP. With [loot for each player](PARTIES.md) everybody gets their own.
- **Conversations**: the action **Give item**.
- **Letters that a quest sends**: with coins as the item inside.
- **New players**: the setting `coins.starting`.

## What players do with them

Coins that are picked up, earned or given go into the wallet at once, also when the inventory is full. When something is paid, the wallet pays first, then coins in the inventory, then pouches.

The journal, shops, trainers, travel and mail show in the top right corner how much the player has. `/storynpcs coins` says it too. `/storynpcs coins pay <player> <amount>` sends coins to somebody who is online.

A player who dies keeps the wallet. To make dying cost something, set `coins.deathLossPercent`: with 10, a tenth of the wallet falls to the ground, and whoever finds it may keep it.

## Coins as items

`/storynpcs coins withdraw <amount>` takes coins out as an item, to leave in a chest, to hang in an item frame or to trade by hand. Up to 64 are loose coins, more come in a **coin pouch** that says how many are inside. A right-click puts them back into the wallet, and so does `/storynpcs coins deposit` for all of them.

Do you want to use the coin of another mod, or no wallets at all? Turn off `coins.wallet`: then coins are items like any other, or choose the item of the other mod as the price.

## Conversations and scripts

- An answer that only shows when the player can pay: the condition **Has item**, with Coin and the amount. It counts the wallet.
- To take the money, run the command `storynpcs coins take @s 50` as the action of that answer. It takes nothing from a player who has too little.
- In a script, the answer of the same command says whether the player paid:

```js
if (storynpcs.runCommand("storynpcs coins take %player% 50") >= 1) {
  storynpcs.sayTo(context.playerUuid(), "The gate is open.");
}
```

A [ranking board](BLOCKS.md) can list the richest players, with **Coins** as what it counts.

## Keep money worth something

When players earn more than they spend, prices lose their meaning. What works on large servers:

- **Let things cost money again and again**: travel, wages, postage, new tasks on a board, lessons. An [auctioneer](AUCTIONS.md) keeps a part of every sale.
- **Give coins for what takes time**, such as a daily task, and little for monsters that a farm can kill by the hundred.
- **Pay less than you charge**: a merchant who sells bread for 5 buys it for 1.

## Commands

| Command | Who | What it does |
| --- | --- | --- |
| `/storynpcs coins` | everybody | How many coins you have. |
| `/storynpcs coins pay <player> <amount>` | everybody | Sends coins to somebody who is online. |
| `/storynpcs coins withdraw <amount>` | everybody | Takes coins out of the wallet, as an item. |
| `/storynpcs coins deposit` | everybody | Puts all coins of the inventory into the wallet. |
| `/storynpcs coins of <player>` | staff | How many somebody has, also when they are away. |
| `/storynpcs coins give <players> <amount>` | staff | Gives coins. Somebody who is away gets them on the next visit. |
| `/storynpcs coins take <players> <amount>` | staff | Takes coins from everybody who has that many. |
| `/storynpcs coins set <players> <amount>` | staff | Sets what is in the wallet. |

Staff are operators of level 2, or players with the permission `storynpcs.coins`. All of them work from the console and from command blocks, except those that are about yourself.

## Settings

They are in the section `coins` of the [settings](../CONFIGURATION.md): the name of the coin on your server, coins for new players, the most a wallet holds, what the dead lose, and whether players can send coins or take them out. To change the picture of the coin, put `assets/storynpcs/textures/item/coin.png` into a resource pack.

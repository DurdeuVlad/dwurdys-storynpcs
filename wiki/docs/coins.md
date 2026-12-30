---
title: Coins
keywords: [money, wallet, currency, economy, coin pouch, pay a player]
---
Coins go into your wallet by themselves, also when the inventory is full. You keep them when you die, unless the server sets `coins.deathLossPercent`.

{{ shot("karrowmoor", "Karrowmoor has a bank, a money changer and shops that take coins.", "The main street of a mining town with market stalls, ranking boards and a forge below a rock face") }}

## Use your coins

| Command | What it does |
|---|---|
| `/storynpcs coins` | Shows how many you have |
| `/storynpcs coins pay <player> <amount>` | Sends coins to a player who is online |
| `/storynpcs coins withdraw <amount>` | Takes coins out as an item. More than 64 come as a pouch |
| `/storynpcs coins deposit` | Puts all coins from the inventory into the wallet |

A right-click on a coin or a pouch also puts it into the wallet.

## Take coins as a price

NPCs keep their old prices until you change them. Wherever you pick the item for a price, choose **Coin**: [shops](trade.md), bank pages, travel, wages, lessons, [upgrades](smith.md), postage and new tasks on a [board](boards.md). In files the item is `storynpcs:coin`.

A merchant can also buy: put the coin into what the shop gives, and the goods into the price.

## Give coins

- **Quests, boards and events:** the reward **Item** with the item Coin.
- **Defeated NPCs:** **Coins, min** and **Coins, max** under **Items** in the [NPC editor](npc.md). The amount grows with the level of the NPC.
- **Conversations:** the action `GIVE_ITEM`.
- **New players:** the setting `coins.starting`.

## Sell something in a conversation

Give the answer the condition `HAS_ITEM` with the coin and the amount: it counts the wallet. Let its action run `storynpcs coins take @s 50`.

## For staff

Operators, or players with the permission `storynpcs.coins`:

| Command | What it does |
|---|---|
| `/storynpcs coins of <player>` | Shows a wallet, also of a player who is away |
| `/storynpcs coins give <players> <amount>` | Gives coins. Who is away gets them on the next visit |
| `/storynpcs coins take <players> <amount>` | Takes coins from those who have that many |
| `/storynpcs coins set <players> <amount>` | Sets the wallet |

`coins.name` changes what coins are called. To use the coins of another mod, turn off `coins.wallet` or choose that item as the price. All settings: [coins](settings.md#coins).

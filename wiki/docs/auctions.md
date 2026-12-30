---
title: Auctions
keywords: [auctioneer, sell to players, market, auction house, listing fee]
---
At an auctioneer players sell things to each other for a fixed price. There are no bids.

## Sell

1. Right-click the auctioneer, open **Sell** and click an item.
2. Set how many, the price for all of them together, and the time.
3. The window shows what you get and what others ask. Click **Put up for sale**.

**My sales** lets you take it back until somebody buys it. What nobody bought waits there too.

You get coins at once, or on your next visit. Other money waits under **My sales**. The time also passes while the server is off.

## Buy

The search in **Buy** also finds sellers and enchantments, such as "mending". Click an item, then **Buy** twice. A red price is more than you have.

## Make an auctioneer

Turn on **Auctions** under **Role & job** of an [NPC](npc.md). Every auctioneer shows the same market. These fields change that:

- **Market:** a word such as `harbour` gives a market of its own. Auctioneers with the same word share it.
- **Paid in:** another item instead of [coins](coins.md).
- **Only takes:** such as `#minecraft:swords, minecraft:bow`, or `othermod:*` for a whole mod.
- **Fee when sold** and **Fee to offer:** in percent. Empty is the setting of the server, 5% and 0%.

If you remove an auctioneer, nothing is lost. Players find their things at any other.

## For staff

| Command | What it does |
|---|---|
| `/storynpcs auction list` | Shows what is on sale on all markets |
| `/storynpcs auction return <id>` | Takes a thing off the market. The owner can collect it |
| `/storynpcs auction open <players>` | Opens the auctions without an NPC |

They need the permission `storynpcs.auctions`. `auctions.blockedItems` keeps items off all markets, also inside shulker boxes. All settings: [auctions](settings.md#auctions).

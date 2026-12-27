# Auctioneers: players sell to each other

At an auctioneer players sell what they found and made to other players, for a price and a time that they choose. The auctioneer keeps a small part of the price, so money leaves your world again.

The mining town [Karrowmoor](ZONES.md#karrowmoor-a-mining-town-for-level-16-and-up) has an auction hall that you can use at once.

- [Make an auctioneer](#make-an-auctioneer)
- [Sell something](#sell-something)
- [Buy something](#buy-something)
- [Money and things that wait](#money-and-things-that-wait)
- [More than one market](#more-than-one-market)
- [What can be sold](#what-can-be-sold)
- [For the staff](#for-the-staff)
- [In the file of the NPC](#in-the-file-of-the-npc)
- [Settings](#settings)

## Make an auctioneer

Open the editor of an NPC, page **Role**, and turn on **Auctions**. That is all: a right-click on the NPC opens the auctions. In a conversation, use the action **Opens a service** with **Auctions**.

All auctioneers of your world show the same things, so you can put one into every town.

Things cost [coins](COINS.md). With **Paid in** you choose another item instead, such as emeralds or the money of another mod.

## Sell something

1. Open the page **Sell** and click something in your inventory.
2. Write how many, the price for all of them together, and choose how long.
3. The window says what you get and what the auctioneer keeps, and what others ask for the same thing right now. Click **Put up for sale**.

The thing leaves your inventory at once and stays with the auctioneer. On the page **My sales** you can take it back at any time before somebody buys it.

A price is fixed: whoever pays it first gets the thing. There are no bids.

## Buy something

The page **Buy** lists everything that is on sale. The search looks through names, sellers and everything that the tooltip says, so "mending" finds the books and the tools with Mending. The button beside it sorts by newest, cheapest, cheapest for each, what ends soon, and name. Click a thing, then **Buy**, and click once more to be sure.

A price in red is more than you have.

## Money and things that wait

- **Coins** go into the wallet of the seller by themselves. A seller who is away gets them on the next visit, with a line in the chat for each sale.
- **Any other money** waits on the page **My sales** of every auctioneer.
- **What nobody bought in time** waits there too. It does not disappear. It keeps one of the player's places until it is collected, so that an auctioneer is no free chest.

The time is real time and also passes while the server is off.

## More than one market

Give an auctioneer another word at **Market**, such as `harbour`, and it has a market of its own. Auctioneers with the same word share theirs. Players see their own sales at every auctioneer, whatever the market.

## What can be sold

- **Only takes** makes a special auctioneer: `#minecraft:swords, minecraft:bow` for a weapon market, or `othermod:*` for everything of one mod.
- The setting `auctions.blockedItems` keeps things off all markets, such as `minecraft:elytra`. It also finds them inside of shulker boxes and bundles.
- Items keep everything they have: names, enchantments, damage, contents. Something with very much text inside, such as a box full of written books, is refused.

## For the staff

| Command | What it does |
| --- | --- |
| `/storynpcs auction list [page]` | Everything that is on sale on all markets, the newest first. |
| `/storynpcs auction return <id>` | Takes something off the market. Its owner can collect it. |
| `/storynpcs auction open <players> [market]` | Opens the auctions for players, without an NPC. |
| `/storynpcs npc auctioneer <npc> on` or `off` | Makes an NPC an auctioneer, or not any more. |
| `/storynpcs npc auctioneer <npc> market <word>` | Its market. |
| `/storynpcs npc auctioneer <npc> price_item <item>` | What things cost there. |
| `/storynpcs npc auctioneer <npc> sale_fee <percent>` | Its fee when something is sold. `-1` is the setting of the server. `listing_fee` works the same. |
| `/storynpcs npc auctioneer <npc> accepts <items>` | What it takes. `everything` for all. |

The first three need operator level 2 or the permission `storynpcs.auctions`, the others `storynpcs.npcs`. All of them work from the console.

When an auctioneer is removed, nothing is lost: what was on sale stays on its market, and players collect it at any other auctioneer.

## In the file of the NPC

```yaml
auctioneer:
  market: main                 # auctioneers with the same word share a market
  priceItem: storynpcs:coin
  saleFeePercent: 10           # left out: the setting of the server
  listingFeePercent: 0
  accepts: ["#minecraft:swords", "minecraft:bow"]   # left out: everything
```

What is on sale is in `world/storynpcs/auctions/`, one file for each thing. Do not change these files while the server runs.

## Settings

They are in the section `auctions` of the [settings](../CONFIGURATION.md): the two fees, how many things a player can offer, the hours, the lowest and highest price, and blocked items. `auctions.enabled = false` closes all markets, and players can still collect what is theirs.

**A fee against high prices.** With `auctions.listingFeePercent` a player pays a part of the price just to offer something. That stops people from asking a million for bread, because it costs them each time.

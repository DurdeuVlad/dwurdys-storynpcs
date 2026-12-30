---
title: Shops and companions
keywords: [hire Kestrel, merchant, shop prices, bank, companion recall]
---
Talk to Old Barnaby to open his shop. The price is for the whole stack.

![Barnaby’s Cart](shots/18.jpg)

{{ trade() }}

![Kestrel on guard](shots/13.jpg)

`/storynpcs panel companions` shows who follows you. `/storynpcs follower recall` brings them back to you.

{{ picture("trade", "Kestrel steps between a player and a zombie.", "Kestrel swings an iron sword at a zombie as a player with an axe follows close behind.") }}

## Set up a shop or bank

Open the [NPC editor](npc.md). An offer in a shop has an item, a count and a payment item. `maxUses` limits how often it can be bought. A bank stores items, and players pay to unlock more tabs.

![Bank window](shots/19.jpg)

## Barnaby's file

The offers are under `trader.listings`. Each has its own `listingId`. A new merchant needs a new NPC ID.

{{ example("npcs/merchant") }}

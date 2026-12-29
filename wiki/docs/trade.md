---
title: Shops and companions
keywords: [hire Kestrel, merchant, shop prices, bank, companion recall]
---
Talk to Old Barnaby and open his shop. Each price buys the whole stack. For example, one emerald buys six loaves of bread. These are his starter offers.

![Barnaby’s Cart](shots/18.jpg)

{{ trade() }}

![Kestrel on guard](shots/13.jpg)

Open `/storynpcs panel companions` to check your followers. Try `/storynpcs follower recall` to bring them back.

{{ picture("trade", "Kestrel steps between a player and a zombie.", "Kestrel swings an iron sword at a zombie as a player with an axe follows close behind.") }}

## Set up a shop or bank

Open the [NPC editor](npc.md). For a shop, set the offer item, its count and the payment item. Test a purchase as a player. Use `maxUses` on a listing to limit trades. A bank is a separate service for storing items. Check the price before unlocking another storage tab.

![Bank window](shots/19.jpg)

## Barnaby's definition

Look under `trader.listings`. Each offer has its own `listingId`. Give a new merchant a different NPC ID.

{{ example("npcs/merchant") }}

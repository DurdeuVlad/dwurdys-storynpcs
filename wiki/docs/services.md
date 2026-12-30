---
title: Roles and services
keywords: [trainer lessons, transport, postman, bank vault, item giver]
---
A role is what opens when a player talks to the NPC. A [job](jobs.md) is work in the world. In a conversation, the action `OPEN_ROLE` opens the role.

{{ values("domain/role/NpcRoleKind","NpcRoleKind") }}

## Travel

Make a travel place in `/storynpcs hub`. Turn on Travel under **Role & job** of an NPC and pick the place. Players see their places with `/storynpcs panel transport`. `travel.withoutNpc` decides whether they can travel without an NPC.

## Mail and gifts

Players read mail with `/storynpcs panel mail` or at a Mailbox. `mail.betweenPlayers` and `mail.maxLetterLength` limit what they send each other. To hand out an item, use an item giver or the dialogue action `GIVE_ITEM`.

{{ picture("services", "A player checks a Mailbox by the water.", "A player in a purple hood reaches for a blue mailbox with a red flag.") }}

## Trainers

`/storynpcs npc lesson list <npc_id>` lists the lessons. A lesson has a reward type, a target, an amount and a price. Keep its ID: the game uses it to remember who bought it. Trainers need `trainers.enabled` and [the mod they teach for](install.md).

## Shops, banks and hiring

See [Barnaby and Kestrel](trade.md). The server can switch them off with `shops.enabled`, `banks.enabled` and `companions.hiring`.

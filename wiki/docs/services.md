---
title: Roles and services
keywords: [trainer lessons, transport, postman, bank vault, item giver]
---
A role determines what a player opens when talking to a character. A [job](jobs.md) controls work in the world. In a conversation, use `OPEN_ROLE` for the answer that leads to the service.

{{ values("domain/role/NpcRoleKind","NpcRoleKind") }}

## Travel

In `/storynpcs hub` make a travel place. Enable Travel under **Role & job** on the NPC and select the place. Check `/storynpcs panel transport` as a player. Server owners can restrict remote use with `travel.withoutNpc`.

## Mail and gifts

Open `/storynpcs panel mail` to check messages. A Mailbox gives players a physical place to check mail. To limit player messages, check `mail.betweenPlayers` and `mail.maxLetterLength`. For a character that hands out an item directly, use an item giver or the dialogue action `GIVE_ITEM`.

{{ picture("services", "A player checks a Mailbox by the water.", "A player in a purple hood reaches for a blue mailbox with a red flag.") }}

## Trainers

Use `/storynpcs npc lesson list <npc_id>` to inspect lessons. For a new lesson choose a custom reward type, target, amount and price. Keep the lesson ID stable. The game uses it to remember previous purchases. Check `trainers.enabled` and the required [integration](install.md) before testing.

## Shops, vaults and hiring

Follow [Barnaby and Kestrel](trade.md) for a working trader and companion. Check `shops.enabled`, `banks.enabled` and `companions.hiring` before troubleshooting the conversation.

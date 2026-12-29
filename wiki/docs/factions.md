---
title: Factions and titles
keywords: [standing, reputation, friendly, hostile, give title]
---
Open `/storynpcs panel factions` to check standing. Completing the [Goblin Bounty](quests.md) earns Town Guard points. The guards' relationship with goblins is separate from their opinion of you.

## Set a threshold

Open `/storynpcs faction gui`. Pick a starting score. A player below `hostileThreshold` is hostile. At that threshold the player becomes neutral. At or above `friendlyThreshold` the player is friendly. Test both boundaries before making a quest depend on standing.

{{ example("factions/town_guard") }}

## Award a title

Run `/storynpcs title new`. Give the saved title to a test player with `/storynpcs title give Alex <title_id>`. For a permanent quest reward use `TITLE`. For a dialogue answer use `GIVE_TITLE`.

## Wear a title

Use `/storynpcs title list` to see your titles. Run `/storynpcs title wear <title_id>` to choose one and `/storynpcs title off` to hide it. Check `showTitles` in [client settings](client.md) if names appear without titles.

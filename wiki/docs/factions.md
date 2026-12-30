---
title: Factions and titles
keywords: [standing, reputation, friendly, hostile, give title]
---
`/storynpcs panel factions` shows how each faction sees you. The [Goblin Bounty](quests.md) earns points with the Town Guard.

## Make a faction

Run `/storynpcs faction gui` and set the starting score. A player is

- hostile below `hostileThreshold`,
- neutral from there on,
- friendly from `friendlyThreshold` on.

How factions see each other is set apart from how they see players.

{{ example("factions/town_guard") }}

## Titles

- **Make one:** `/storynpcs title new`.
- **Give it:** `/storynpcs title give Alex <title_id>`, the quest reward `TITLE` or the dialogue action `GIVE_TITLE`.
- **Wear it:** `/storynpcs title list`, then `/storynpcs title wear <title_id>`. `/storynpcs title off` hides it.

If you see names without titles, check `showTitles` in the [client settings](client.md).

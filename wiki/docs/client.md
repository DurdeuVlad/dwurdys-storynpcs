---
title: Client settings
keywords: [move quest tracker, hide party, disable music, skins, warning color]
---
Edit `config/storynpcs-client.toml` in your game instance. Each heading below names a TOML section. Set `showTracker` to `false` to hide the quest list. To move it instead, change `trackerSide` to `LEFT` or `RIGHT` and adjust `trackerHeight`.

## Hide party frames

Set `showParty` to `false` under `[party]`. This changes your display. You stay in the group.

{{ client() }}

---
title: Ready villages
keywords: [Larkhill, Merrowhaven, Karrowmoor, Sorrelwick, zone find, starter village, Chief Grub, bell, stolen tools, Odo]
---
The mod brings four places with quests. [Back up the world](packs.md) first, because they change the terrain.

| Place | Name in the command | What is there |
|---|---|---|
| Larkhill, level 1 | `starter_village` | 8 quests, a goblin camp |
| Merrowhaven, level 10 | `market_town` | 8 quests, [quest boards](boards.md), [raids](events.md) |
| Karrowmoor, level 16 | `mining_town` | 8 quests, [two dungeons](dungeons.md), [blacksmiths](smith.md), [auctions](auctions.md), [coins](coins.md) |
| Sorrelwick, level 20 | `frozen_village` | 9 quests, two endings, [a village that changes](sites.md), [daily routines](routines.md), [skill checks](checks.md) |

An operator with the right for zones runs `/storynpcs zone find starter_village`, looks at the place and clicks **Build it here**. Each place works without the others.

In the last three only operators can build. `/storynpcs region rule karrowmoor:town BUILD default` lets everybody build. The others are `merrowhaven:town` and `sorrelwick:village`.

## Larkhill

Start with Elder Maren. Keep the named items from the goblin camp: ordinary pickaxes and a plain bell do not count.

{{ picture("village", "A player brings the Bell of Larkhill back to Elder Maren.", "Beside the village well, a player holds out a golden bell to Maren.") }}

{{ quests(True) }}

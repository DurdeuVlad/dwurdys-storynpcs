---
title: Zones and regions
keywords: [region wand, pvp, save zone, protect village]
---
A zone places content in a world. A region applies rules to an area. You can protect a village with a region without placing another copy.

## Place a zone

Run `/storynpcs zone list` and inspect `/storynpcs zone info starter_village`. Use [Larkhill](village.md) for a first placement. Use `/storynpcs zone goto <name>` for a placed zone. Before saving a build with `/storynpcs zone save`, back up your world and use Tab for the corner arguments.

## Protect a region

{{ picture("zones", "A player aims the Region Wand at one corner of a farm.", "A red-hooded player points a purple wand at the grass beside wheat and a wooden dock.") }}

Get the Region Wand with `/storynpcs region wand`. Mark opposite corners. Choose `/storynpcs region wand height whole` for the full height or `/storynpcs region wand height exact` for just the selection. Open `/storynpcs region new`. Check the result with `/storynpcs region here` as staff and test access with a regular player.

Rule keys include {{ values("domain/region/RegionRule","RegionRule") }}. Check `regions.staffBypass` if staff can still build.

---
title: Zones and regions
keywords: [region wand, pvp, save zone, protect village]
---
A zone is a piece of world with its NPCs that you can place again. A region is an area with rules.

## Place a zone

- `/storynpcs zone list` shows all zones, `/storynpcs zone info starter_village` one of them, [Larkhill](village.md).
- `/storynpcs zone goto <name>` takes you to a placed zone.
- `/storynpcs zone save` saves your own build. Tab helps with the corners. Back up the world first.

## Protect a region

{{ picture("zones", "A player aims the Region Wand at one corner of a farm.", "A red-hooded player points a purple wand at the grass beside wheat and a wooden dock.") }}

1. `/storynpcs region wand` gives you the Region Wand. Mark two opposite corners.
2. `/storynpcs region wand height whole` takes the full height, `/storynpcs region wand height exact` only what you marked.
3. `/storynpcs region new` makes the region.
4. `/storynpcs region here` shows the rules where you stand.

If staff can still build there, that is `regions.staffBypass`.

**Rules:** {{ values("domain/region/RegionRule","RegionRule") }}

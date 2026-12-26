# Buildings that come with the mod

StoryNPCs brings 28 buildings. An NPC with the job `BUILDER` puts them up block by block, a
[Building Site](BLOCKS.md#building-site) does it for you, and so does the command
`/storynpcs schema build <name> <position> [rotation]`.

The building starts at the corner where the NPC stands and grows to the east (+x) and the south (+z). Its
front looks north. The lowest layer lies on the ground, so leave a free, level place of this size:

| Name | East x south, height | What it is |
|---|---|---|
| `house_small` | 11 x 11, 9 | cottage with one room |
| `house` | 20 x 19, 17 | farmer's house in the shape of an L |
| `tier_house1`, `tier_house2`, `tier_house3` | 13 x 8, 9; 14 x 11, 15; 15 x 10, 15 | the homes of a family that does better and better |
| `inn` | 27 x 18, 18 | taproom below, guest rooms above |
| `guild_house` | 35 x 27, 23 | hall for a guild |
| `library` | 23 x 19, 18 | books on two floors |
| `shop` | 15 x 14, 13 | shop with a flat roof and a big sign |
| `bakery` | 17 x 11, 16 | oven, counter and the baker's bed |
| `stall`, `stall2`, `stall3` | 7 x 5, 5 | market stalls: fruit, cloth, pots |
| `barn` | 20 x 18, 14 | animals below, hay above |
| `mill` | 17 x 12, 19 | round windmill, grain on two floors |
| `glassworks` | 17 x 19, 20 | furnaces and colored glass |
| `archery_range` | 23 x 27, 9 | targets and a place to shoot from |
| `building_site` | 21 x 15, 16 | a house that is not finished |
| `chapel`, `church` | 13 x 19, 21; 19 x 31, 27 | with pews and a bell; the church has colored windows |
| `lighthouse` | 19 x 17, 37 | with the keeper's house |
| `observatory` | 15 x 21, 18 | dome with a telescope |
| `tower` | 15 x 15, 31 | the lonely tower of a wizard |
| `guard_tower` | 13 x 13, 27 | watchtower |
| `wall`, `wall_corner`, `gate` | 15 x 7, 9; 13 x 13, 12; 29 x 13, 17 | a town wall with a walkway, see below |
| `ship` | 17 x 40, 34 | merchant ship on trestles, the bow in front |

To place a whole village with its NPCs and quests, or to save your own as one file, see [zones](ZONES.md).

## A town wall

The parts fit together, and you can walk along the top. Give `wall_corner` a place, then count from it:

- first `wall`: 12 to the east and 3 to the south of the corner,
- the next `wall`, or a `gate`: 14 to the east of the wall before it, at the same z,
- a `wall` after a `gate`: 28 to the east of the gate,
- the corner at the other end: `wall_corner` with rotation 1, 14 to the east of the last wall.

## Other buildings

Files in `config/storynpcs/schematics/` (`.schem` or `.schematic`) can be built too, and they win over a
building of the mod with the same name. The [Building Copier](BLOCKS.md#building-copier) makes them in the
game. A data pack can replace `data/storynpcs/schematics/<name>.schematic`.

## Worlds from before 1.5.0

Until 1.4.2 these names stood for other buildings, which came from CustomNPCs. Since 1.5.0 all 28 are our
own. The names are the same, the buildings are new.

- What stands in your world stays as it is.
- A builder that was halfway through an old building, or keeps one in repair, stops and leaves it alone.
  Otherwise it would mix two houses. The server log says so once.
- Clear the place, and it puts up the new building. Or choose another building for it.
- To have it finish the old one, take the old file out of the mod file of your last version: open the jar as a zip,
  copy `data/storynpcs/schematics/<name>.schematic` to `config/storynpcs/schematics/` and restart the server. These
  files are by Noppes, under CC BY-NC: name the author, no commercial use.
- `/storynpcs schema build` with one of the names always puts up the new building.

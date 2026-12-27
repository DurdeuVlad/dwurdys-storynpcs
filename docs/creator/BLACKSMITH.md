# Blacksmiths: gear from +1 to +9

A blacksmith is an NPC that makes the weapons, tools and armor of players better, level by level, for a price and materials. A sword becomes a sword +1, then +2, and so on. Each level makes it 5 percent stronger. You say what a level costs, how often it works, and what happens when it does not.

The mining town [Karrowmoor](ZONES.md#karrowmoor-a-mining-town-for-level-16-and-up) has two blacksmiths to try: one who never fails, and one with a risk.

- [Make a blacksmith](#make-a-blacksmith)
- [What players see](#what-players-see)
- [Steps: chance, price and risk](#steps-chance-price-and-risk)
- [Luck and protection](#luck-and-protection)
- [What a level is worth](#what-a-level-is-worth)
- [Which items can have a level](#which-items-can-have-a-level)
- [Use levels in your story](#use-levels-in-your-story)
- [The file](#the-file)
- [Commands](#commands)
- [Settings](#settings)

## Make a blacksmith

1. Make a new NPC and choose the start **Blacksmith**. Or open an NPC that you have, go to **Role & job** and turn on **Upgrades**.
2. That is all: it works. A new blacksmith makes levels +1 to +9, and a failed try never harms an item.
3. Change the steps, prices and chances on the same page.

Players right click the NPC to open its window. If it has a conversation, give one of the answers the action **Opens a service** with **Upgrades**.

## What players see

The window lists the gear that the player carries and wears, what is in the hands first. For the chosen item it shows

- the next level and what it makes better, such as "Attack Damage: 8.2 > 8.5",
- the chance, and what a failed try does to the item,
- the price, green for what the player has and red for what is missing.

When an item can break, the button asks once more before it does anything. If you change a price or a chance while the window is open, the next click does nothing but show the new offer: players only ever pay for what they saw.

The level stands in front of the name of the item, "+4 Diamond Sword". It is not part of the name, so it does not get in the way on an anvil.

## Steps: chance, price and risk

A step says how an item gets to a level. It counts for that level and all after it, until the next step begins. A new blacksmith has three:

| To level | Chance | Price | Material |
|---|---|---|---|
| +1 to +3 | 100% | 2 emeralds | 2 iron ingots |
| +4 to +6 | 70% | 4 emeralds | 2 gold ingots |
| +7 to +9 | 40% | 8 emeralds | 1 diamond |

**If it fails** has three answers:

- **Nothing**: the item stays as it is. This is what you get if you change nothing.
- **One level lost**: a sword +6 goes back to +5. It never goes below 0.
- **It breaks**: the item is gone, with its enchantments and its name.

The price can be [coins](COINS.md) or any item. The price and the materials are gone after every try, whether it worked or not.

A step can have conditions, such as a finished quest or level 20, and then only players who meet them get it. Others see what is missing.

You can also spread the levels over the world. A smith whose first step begins at +4 does not touch a plain sword: players go to the village smith first and to the master in the mountains later.

## Luck and protection

**Luck per fail** keeps players from failing forever. Each failed try at an item adds 10 percent to its next chance, and a try that works sets that back. At a chance of 40 percent the seventh try works for sure. The item remembers its failed tries, also at another blacksmith. Set it to 0 to turn it off.

**Protection** is an item of your choice that players can add when a try could harm their gear. The button in the window turns it on. It is used up with the try, and if the try fails, nothing happens to the item. Make it rare, for example a drop of a boss or the reward of a weekly quest: then a dangerous smith is a reason to go there.

## What a level is worth

That is a rule of the server and not of the blacksmith, so that +5 means the same everywhere. See [settings](#settings).

- **Weapons**: attack damage. The game counts 1 damage of the bare hand, which does not grow.
- **Armor**: armor and armor toughness.
- **Bows, crossbows and tridents**: the damage of their shots.
- **Tools**: digging speed, on the blocks that they are made for.
- **Items of other mods**: every number in the setting `blacksmiths.attributes`. Add `irons_spellbooks:spell_power`, for example, and upgraded spell books get stronger too.

What holds a player back, such as the slow swing of an axe, never grows.

At 5 percent a full set of netherite +9 has 29 armor. The game counts at most 30.

## Which items can have a level

Everything that a level makes better and that does not stack. A datapack can change that with two item tags:

- `storynpcs:upgradable`: items that blacksmiths take too, although a level does nothing by itself, such as a shield or an amulet for a quest.
- `storynpcs:not_upgradable`: items that no blacksmith takes.

Under **Works on** one blacksmith can be limited to weapons and tools, to armor, or to items and tags that you choose.

Items with a level can come from anywhere, not only from a blacksmith. In rewards, shops, drops and loot tables, give the item the data `{"storynpcs:upgrade":{"level":3}}`. In the editor, hold such an item and take it from your hand.

Nobody pays with good gear by accident: when a blacksmith asks for an iron sword, it takes neither the one that it works on nor any other that has a level.

## Use levels in your story

**A quest step**: **Upgrade items**, `UPGRADE_ITEM`. The target is an item, a tag such as `#minecraft:swords`, or `*` for anything. Each upgrade that works counts. It works on [quest boards](BOARDS.md) too: `upgrade * 1-3`.

**A condition**: **Gear level**, `GEAR_LEVEL`. It asks for the highest level among what the player carries and wears.

```yaml
conditions:
  - {type: GEAR_LEVEL, target: "#minecraft:swords", operator: ">=", value: "5"}
```

With it a title "Bearer of the +9" or a gate that only opens for well armed players needs no script. Other mods can listen to `GearUpgradeEvent` in the API.

## The file

`blacksmith` is a part of the file of an NPC. `blacksmith: {}` is a whole blacksmith with the three usual steps. A longer one is in [examples/blacksmith_npc.yaml](examples/blacksmith_npc.yaml).

| Field | Default | |
|---|---|---|
| `maxLevel` | `9` | the highest level that it makes, 1 to 99 |
| `takes` | `EVERYTHING` | `EVERYTHING`, `WEAPONS` (and tools), `ARMOR` or `CHOSEN` |
| `items` | | with `CHOSEN`: item ids and tags, up to 32 |
| `failBonus` | `10` | percent that each failed try adds to the next, 0 to 100 |
| `protection` | | `{item, count}` that keeps the gear from harm |
| `steps` | see above | up to 20 |

Each step:

| Field | Default | |
|---|---|---|
| `from` | `1` | the first level that is made this way |
| `chance` | `100` | percent, 1 to 100 |
| `onFail` | `NOTHING` | `NOTHING`, `LEVEL_LOST` or `BREAKS` |
| `price` | `1` | how many of `priceItem`, 0 for none |
| `priceItem` | `minecraft:emerald` | what players pay with |
| `materials` | | up to 4 of `{item, count}` |
| `conditions` | | who can have it, up to 8 |

## Commands

You need operator level 2 or the permission `storynpcs.npcs`. All of it works from the console and from command blocks.

| Command | |
|---|---|
| `/storynpcs npc smith on <npc>`, `off <npc>` | makes an NPC a blacksmith, or takes that away |
| `/storynpcs npc smith show <npc>` | lists its steps |
| `/storynpcs npc smith set <npc> <path> <value>` | such as `set storynpcs:brunna steps.3.onFail level_lost` |
| `/storynpcs npc smith add <npc> <path> <value>` | such as `add storynpcs:brunna steps 8 25` for a step from +8 with 25 percent, or `add storynpcs:brunna steps.4.materials minecraft:diamond 3` |
| `/storynpcs npc smith remove <npc> <path>` | such as `remove storynpcs:brunna steps.4` |

The paths are the names of the file, and the game completes them with the tab key.

For the item in a player's hand, with the permission `storynpcs.players`:

| Command | |
|---|---|
| `/storynpcs gear get [player]` | its level and failed tries |
| `/storynpcs gear set <players> <level>` | gives it a level, 0 takes it away |

## Settings

In `config/storynpcs-server.toml` or with `/storynpcs config`, see [settings](../CONFIGURATION.md):

| Setting | Default | |
|---|---|---|
| `blacksmiths.enabled` | `true` | turns the windows of all blacksmiths off. Gear keeps its levels |
| `blacksmiths.percentPerLevel` | `5` | how much stronger each level makes an item. 0 turns the effect off |
| `blacksmiths.attributes` | attack damage, armor, armor toughness | which numbers of items grow |
| `blacksmiths.rangedDamage` | `true` | whether shots get stronger |
| `blacksmiths.miningSpeed` | `true` | whether tools get faster |
| `blacksmiths.announceFrom` | `9` | from which level on the whole server hears about it. 0 = never |

A change counts at once, also for gear that somebody is wearing.

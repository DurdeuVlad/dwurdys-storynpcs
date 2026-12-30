---
title: Blacksmiths
keywords: [upgrade gear, plus nine, sword level, repair, protection, forge, break]
---
A blacksmith improves weapons, tools and armor from +1 to +9. Each level makes an item 5% stronger, unless the server changed `blacksmiths.percentPerLevel`.

{{ shot("smith", "The window shows the chance, the price and what a failed try does.", "A blacksmith window with a list of gear, a chance of 40 percent, a price in coins and two missing materials in red") }}

## Before you click

- Price and materials are gone after every try, also a failed one.
- Read the line below the chance. A failed try does nothing, takes one level, or **breaks the item for good**.
- With most blacksmiths each failed try adds 10% to the next one for that item. This also counts at another blacksmith.
- Some blacksmiths take an item for protection. Turn it on with the button. A failed try then does no harm.

## Make a blacksmith

1. Make an [NPC](npc.md) and choose the start **Blacksmith**. For an NPC you have, turn on **Upgrades** under **Role & job**.
2. Change the steps on the same page.

If the NPC has a conversation, open the window with the action `OPEN_ROLE`.

A step counts from its level until the next step begins. A new blacksmith has these:

| To level | It works | Each try costs |
|---|---|---|
| +1 to +3 | 100% chance | 2 emeralds and 2 iron ingots |
| +4 to +6 | 70% chance | 4 emeralds and 2 gold ingots |
| +7 to +9 | 40% chance | 8 emeralds and 1 diamond |

A failed try does nothing until you choose otherwise. The price can be [coins](coins.md) or any item. A step can have conditions, such as a finished quest.

## Which items work

Weapons, tools and armor that don't stack. **Works on** limits one blacksmith. A data pack can add items with the tag `storynpcs:upgradable` and block them with `storynpcs:not_upgradable`.

For items of other mods, add their attribute to `blacksmiths.attributes`, such as `irons_spellbooks:spell_power`.

## Commands

| Command | What it does |
|---|---|
| `/storynpcs npc smith on <npc>` | Makes an NPC a blacksmith. `off` ends it |
| `/storynpcs npc smith show <npc>` | Lists the steps |
| `/storynpcs npc smith set <npc> steps.3.onFail level_lost` | Changes one value. Tab completes the path |
| `/storynpcs gear get` | Shows the level of the item in your hand |
| `/storynpcs gear set <players> <level>` | Gives it a level. 0 takes it away |

Quests can ask for upgrades with `UPGRADE_ITEM`, conditions for a level with `GEAR_LEVEL`. All settings: [blacksmiths](settings.md#blacksmiths).

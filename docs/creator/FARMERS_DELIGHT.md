# Farmer's Delight: cooks, inns and kitchen gardens

> **Not on Minecraft 26.1.2 yet.** Farmer's Delight has no version for it, so nothing on this page works there today. It works on Minecraft 1.21.1. Files that use it load on 26.1.2 and are kept as they are.

With [Farmer's Delight](https://www.curseforge.com/minecraft/mc-mods/farmers-delight) 1.2.4 or newer on the server, NPCs stand at a cooking pot and cook, an inn sells what its innkeeper has cooked, quests ask for a meal, and farmers look after tomatoes and rice.

You need no extra file. `/storynpcs integrations` shows whether Farmer's Delight works, and a click on its line lists all meals with their ids.

## A cook in two minutes

1. Put a cooking pot on something hot: a lit campfire, a lit stove, a fire, lava or a magma block. A cold pot is left alone.
2. Place an NPC beside it and choose **Innkeeper**, or open any NPC and choose **Job: Cook**.
3. Watch it. It adds the ingredients one by one, stirs until the meal is done, and serves it.

| Row in the editor | In the file, under `job` | Default | What it does |
| --- | --- | --- | --- |
| Cooks | `cookMeals` | empty | The meals, one after the other. Up to 16. Empty: what its shop sells if it cooks for the shop, else every meal in turn. |
| Ingredients | `cookSupplies` | `OWN` | `OWN`: it cooks for show, uses nothing up and leaves no meal lying around. `CHEST`: see below. |
| Fills up its shop | `cookForShop` | `false` | Each cooked meal puts back one that the shop has sold. |
| Works within | `workRadiusBlocks` | `8` | How far it looks for its pot and its chests. The server allows 16 at most, see `farmersdelight.cookRadiusBlocks`. |
| Rests between | `cookPauseTicks` | `200` | The pause after each dish, in ticks. 20 are a second. |
| Stirs every | `tickPeriod` | `20` | The time from one stir to the next, at least 10 ticks. |
| Walks to its work | `walkToWork` | `true` | Off: it cooks from where it stands. |

### A cook who really cooks

With **Ingredients: From chests** an NPC is a worker for your base. It takes ingredients and bowls out of chests, trapped chests, barrels and cabinets within its radius, cooks in the real pot, and puts the meals and the empty buckets back there.

- It begins a dish only when everything for it is there, bowls too, and a slot is free for the meal.
- It uses only a pot that is empty. What you cook yourself is safe.
- When the fire goes out or the bowls are gone, the meal waits in the pot until the cook can go on, also after a restart.

It takes from **every** chest in its radius. Keep the radius small, or keep other things elsewhere.

## An inn that sells what it cooks

Give the NPC a shop with a limited stock, and switch **Fills up its shop** on. A meal that a player buys is cooked again before anything else. The complete example is [farmers_delight_innkeeper.yaml](examples/farmers_delight_innkeeper.yaml).

- Only offers with a limited stock can be filled up (`maxUses` above 0), and only for plain items, without a name or other data of their own.
- An offer of four meals at once needs four cooked meals.
- The shop still fills up with time, too (`restockIntervalTicks`, a day by default). Set it to `0`, and cooking is the only way.
- With **From chests**, meals that the shop does not need go into the chests.

## Quests

| `customType` | Use it as | `target` | The number |
| --- | --- | --- | --- |
| `farmersdelight:cook` | quest step | a meal, such as `farmersdelight:beef_stew`, a tag such as `#farmersdelight:meals`, or `*` for any meal | the portions |

In the quest editor the step is called **Farmer's Delight: cook a meal**. By command:

```
/storynpcs quest objective add storynpcs:soup_for_the_guard mod farmersdelight:cook farmersdelight:vegetable_soup 2
```

In a file: [farmers_delight_quest.yaml](examples/farmers_delight_quest.yaml).

A portion counts for the player who takes it out of the pot, with a bowl in the hand or in the window of the pot. What a hopper takes out counts for nobody.

## Farmers

The job **Farmer** looks after the crops of Farmer's Delight like all others: cabbages, onions, tomatoes and rice.

- Tomatoes that climb a rope are picked up to three blocks high, and the rope stays.
- Rice grows in water. The farmer works on it from the bank, up to 4 blocks away, so leave a dry path beside wide fields.
- The harvest also goes into cabinets.

### Plants of other mods

Farmers know every crop that is built like wheat. For other plants, a data pack can add blocks to these tags, in `data/storynpcs/tags/block/`:

| Tag | For |
| --- | --- |
| `farmer_grows.json` | plants that are no crops for the game, but that grow with bone meal |
| `farmer_picks.json` | crops that go on growing after the harvest, so that no seed is taken from it |
| `worker_storage.json` | more blocks that farmers and cooks use as a chest |

## Good to know

- Farmer's Delight can be switched off for StoryNPCs with `/storynpcs config set farmersdelight.enabled false`. It applies at once: cooks rest, meals do not count, and farmers do not know the cabinets any more. A farmer without another chest then drops the harvest.
- Without Farmer's Delight, cooks stand still and the steps do not count. Your files stay as they are and work again when it is back. Offers of its meals can't be bought in the meantime.
- Shops can sell and take meals like any other item. The editor lists them by name.

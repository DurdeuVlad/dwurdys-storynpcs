# Changing places: a world that remembers

A burned village that is rebuilt for the player who saved it, while a new player beside them still sees the ruins. StoryNPCs calls such a place a **changing place**, and each version of it a **look**. World of Warcraft calls the same idea phasing.

Both players stand in the same world and always see each other. What differs are the blocks, and the NPCs that belong to one look. The blocks are real for whoever sees them: players walk on the floors, bump into the walls, open the doors and shoot arrows against them.

The village [Sorrelwick](ZONES.md#sorrelwick-a-frozen-village-for-level-20-and-up) has one to walk through and to copy from: winter for some players, spring for others.

- [Make a changing place](#make-a-changing-place)
- [Which version should stand in the world?](#which-version-should-stand-in-the-world)
- [Who sees which look](#who-sees-which-look)
- [Other people in each look](#other-people-in-each-look)
- [Build a look](#build-a-look)
- [Try it out](#try-it-out)
- [What works in a look, and what does not](#what-works-in-a-look-and-what-does-not)
- [The file](#the-file)
- [Commands](#commands)
- [Settings](#settings)

You need operator level 2, or the permission `storynpcs.sites`.

## Make a changing place

This makes a ruin that is rebuilt after a quest:

1. Take the region wand (`/storynpcs region wand`) and click two opposite corners around the building. Click **[Changing place]** in the chat. Without the wand, `/storynpcs site new` starts with a box around you.
2. Give it a name. Under **Looks**, click **Add a look**, name it "Rebuilt", and add the condition **Quest**, your quest, **completed**.
3. Save. The chat now shows the look with **[Build]**. Click it.
4. You are in the building place: a copy of the box and 16 blocks of land around it, at the same coordinates, in a dimension of its own. Rebuild the house in creative mode, then click **[Save and close]**.

That is all. Players who have finished the quest see the rebuilt house from now on. If they stand near it when they finish the quest, the screen goes black for a moment and the house is there.

A box has at most 1,048,576 blocks, such as 128 x 64 x 128, and at most 512 to each side. A place can have up to 16 looks.

## Which version should stand in the world?

One version always stands in the real world, and players who meet no conditions see it. The others are looks.

**Let the version with working chests, beds, furnaces and quest boards stand in the world.** In a look these blocks are only decoration, see [below](#what-works-in-a-look-and-what-does-not). For a village that ends up rebuilt that usually means: the rebuilt village stands in the world, and the ruins are a look for everybody whose quest is **not** completed.

You have built the village already and want ruins before it? Add the look "Ruins" with the condition **Quest**, **is not**, **completed**, click **[Build]** and tear it down there. The village in the world stays as it is.

You want to change the world itself later, and keep what stands there now as a look? Use **[Take what stands there now]** first, or `/storynpcs site look take <place> <look>`.

## Who sees which look

The looks are asked from the top to the bottom, and a player sees the first one whose conditions they **all** meet. Every condition of conversations works here: quests, factions, levels, titles, items, the time of day, days of the year, dungeons, Lifepath classes and so on. It is looked at twice a second.

A look **without conditions** is only seen by those who are given it:

- in a conversation, with the action **Changes a place** (`SHOW_LOOK`),
- by command: `/storynpcs site show <players> <place> <look>`, which also works in quests, scenes and world events.

What a player was given stays, also after a restart, and wins over the conditions. `world` in place of a look gives them the place as it stands, `auto` lets the conditions decide again.

**Parties see the same** lets everybody in a party see what its leader sees while they are together. Turn it on where friends should play a story side by side.

## Other people in each look

NPCs who only live in one look get a condition in **Edit NPC, Who can see it**: **Sees a place as**, your place, and the word of the look (`rebuilt`, or `world` for the place as it stands). Then:

- players who see another look do not see that NPC at all,
- the NPC sees the look it belongs to: it walks through doors and over floors that are not in the world,
- it comes and goes in the same moment as the walls.

For a village with two lives, make two sets of NPCs: the mourners for the ruins, the baker and the smith for the rebuilt village.

The same condition works for answers in conversations ("Your new house looks wonderful!"), for shops, lessons, regions and everywhere else with conditions.

## Build a look

`/storynpcs site build <place> <look>` or **[Build]** brings you to the building place. The first time it starts with the world as it is now, later with what you saved. `/storynpcs site build <place> <look> from <other look>` starts with another look.

- Only the box is saved. The land around is there so that streets and walls fit together, and cannot be changed.
- **[Save]** writes the look and you stay. **[Save and close]** also clears the building place. **[Go back]** brings you home, and everything stays there for later, also after a restart. **[Throw the changes away]** clears it without saving.
- Blocks that are the same as in the world are not kept in the look: they follow the world. A tree that grows beside the house grows in every look. If you want to change the world later and keep the look exactly as it is, use `/storynpcs site save all`.
- Several people can build together. Two looks of the same place cannot be open at the same time.

You can also save a look without a building place: build it anywhere, in the same size, and use `/storynpcs site look take <place> <look> <lowest corner>`. Or put a `.schem` file of exactly that size, such as one from WorldEdit, into the folder of the looks, see [the file](#the-file).

When you change the corners of the box later, the blocks of the looks stay where they are in the world.

Every version you saved can be brought back, see **Earlier versions** in `/storynpcs hub`.

## Try it out

`/storynpcs site see <place> <look>` shows you a look at once, whatever you have done, and only you. `/storynpcs site see <place> auto` shows you what is meant for you again. `/storynpcs site here` says where you are and what you see.

## What works in a look, and what does not

Works for whoever sees the look: walls, floors, stairs, ladders, water to swim in, wooden doors, trapdoors and gates, crafting tables and other work tables without storage, signs and banners, light and shade, arrows, NPCs who walk there. NPCs of a look with a [daily routine](ROUTINES.md) also sit on its chairs and sleep in its beds.

Does not work in a look:

- **Chests, furnaces, beds, buttons, levers, redstone and the blocks of StoryNPCs.** They can be seen, but do nothing for players. Where the look has the same block as the world, the block of the world shows through and works.
- **Item frames, paintings, armor stands and animals** of the building place are not saved.
- **Animals, monsters and pets** walk in the world as it is. So do NPCs without the condition above. To players who see another look they may seem to walk through a wall or in the air. Keep wild monsters away with a [region](REGIONS.md).
- **Breaking and placing blocks** inside the box, for players who see a look. In the world as it stands, everything is as usual.

Players who stand where a wall appears are put on top of it. Whoever loses the floor under their feet is put on the ground below, unhurt.

## The file

`world/storynpcs/definitions/sites/burned_mill.yaml`, also as a [finished file to copy](examples/burned_mill.yaml):

```yaml
id: "storynpcs:burned_mill"
name: "The Old Mill"
dimension: "minecraft:overworld"
area: {x1: 100, y1: 60, z1: 200, x2: 131, y2: 85, z2: 231}
looks:
  - key: rebuilt
    name: "Rebuilt mill"
    conditions:
      - {type: QUEST_STATUS, target: "storynpcs:help_the_miller", operator: "==", value: COMPLETED}
    message: "The wheel turns again."
    sound: "minecraft:block.bell.use"
```

| Field | Meaning |
| --- | --- |
| `area` | Two opposite corners. Both belong to it. |
| `looks[].key` | The word for the look: 1 to 32 small letters, digits, `_` and `-`. Not `world` or `auto`. |
| `looks[].conditions` | Up to 16, all of them must be true. They cannot ask how a place looks. |
| `looks[].message`, `looks[].sound` | What players read and hear when the place changes to this look around them. |
| `followLeader` | `true`: members of a party see what the leader sees. Normally `false`. |
| `fade` | `false`: no black screen. Normally `true`. |
| `enabled` | `false`: everybody sees the world as it is. |

The blocks of a look are beside it, in `definitions/sites/<namespace>/<path>/<look>.schem`: here `world/storynpcs/definitions/sites/storynpcs/burned_mill/rebuilt.schem`. It is a normal Sponge schematic. `minecraft:structure_void` in it means: the block of the world. After you have put a file there, use `/storynpcs reload`.

A condition and an action in other files:

```yaml
conditions:
  - {type: SITE_LOOK, target: "storynpcs:burned_mill", operator: "==", value: rebuilt}
```

```yaml
actions:
  - {type: SHOW_LOOK, target: "storynpcs:burned_mill", value: rebuilt}
```

Changing places inside a [zone](ZONES.md) are saved with it, with all their looks, and are turned with it.

## Commands

| Command | What it does |
| --- | --- |
| `/storynpcs site list`, `here`, `info <place>` | All places, the one where you stand, and the looks of one. |
| `/storynpcs site new` | Opens the form, with the box marked by the region wand. |
| `/storynpcs site create marked <name>` | Makes one from what is marked, without the form. |
| `/storynpcs site create <from> <to> <name>` | The same with two corners, also from the console. |
| `/storynpcs site edit <place>`, `tp <place>`, `delete <place>` | Changes it, goes there, deletes it. |
| `/storynpcs site set <place> <field> <value>` | `name`, `enabled`, `fade` or `followLeader`. |
| `/storynpcs site look add <place> <look> [name]`, `look remove` | Adds and removes a look. |
| `/storynpcs site look take <place> <look> [corner]` | Saves what stands in the world now as the look, or a box of the same size at another corner. |
| `/storynpcs site build <place> <look> [from <look>]` | Goes to the building place. |
| `/storynpcs site save [all]`, `close`, `discard`, `leave` | For the building place where you are. |
| `/storynpcs site show <players> <place> <look>` | Gives players a look; `world` and `auto` work too. |
| `/storynpcs site see <place> <look>` | Shows you a look. |

## Settings

In `config/storynpcs-server.toml` or with `/storynpcs config set`, see [settings](../CONFIGURATION.md):

| Setting | Normal | Meaning |
| --- | --- | --- |
| `sites.enabled` | `true` | Whether players see the looks. Off: everybody sees the world as it is. |
| `sites.fade` | `true` | The black screen while a place changes. |
| `sites.messages` | `true` | Whether players read and hear what a look says. |

The building places are made at the speed of `dungeons.buildMilliseconds`.

# Titles: what players are called

A title is a word or two that a player earns and wears above their name, such as "Goblinbane" or "Friend of Larkhill". Everybody nearby sees it. A player can have many titles and wears one of them, or none.

- [Make a title](#make-a-title)
- [How players earn it](#how-players-earn-it)
- [How players wear it](#how-players-wear-it)
- [Titles and rank prefixes](#titles-and-rank-prefixes)
- [Use titles elsewhere](#use-titles-elsewhere)
- [The file](#the-file)
- [Commands](#commands)
- [Settings](#settings)

You need operator level 2, or the permission `storynpcs.titles`.

## Make a title

1. Open `/storynpcs hub`, choose **Titles** and click **New title**. `/storynpcs title new` opens the same form.
2. Write the title and pick a color.
3. Under **How to earn it**, write a sentence for the players. They read it in their journal.
4. Say how it is earned, see below, and save.

## How players earn it

There are four ways, and one title can use all of them:

- **By itself.** Under **Earned by players who**, add conditions: a finished quest, a level, a region they found, their standing with a faction, a score, an item, how often they beat an NPC ("Goblinbane" for 100 goblins), or how many [drops of a boss](BOSSES.md#the-log-of-drops) they have. Whoever meets all of them earns the title within two seconds. Players who met them before you made the title earn it too, as soon as they are online.
- **As a quest reward.** Choose the reward **Title**.
- **In a conversation.** An answer or a line can do **Gives a title**.
- **By command.** `/storynpcs title give <players> <title>`, also from the console, command blocks and other mods.

A title is earned **for good**. Turn that off for a title that should go away with its reason, such as "Baron" for whoever is level 30 *now*, or "Bearer of the Crown" for whoever carries the crown. This works only with conditions, and for this kind of title they are the only thing that counts: one that was given by command goes away too while they are not met.

A **secret** title is not in the journal until the player has it.

## How players wear it

- In the journal, on the page **Titles**: click a title and then **Wear it**. The page also shows what they can still earn, and how.
- With **[Wear it]** in the chat, right after they earned it.
- With `/storynpcs title wear <title>` and `/storynpcs title off`. `/storynpcs title list` shows them all.

## Titles and rank prefixes

A title never changes the name of a player. It is a line of its own above the name over the head, and it is added *behind* the name in the player list, and in the chat if you turn that on. So the prefix, the color and the nickname that a team, LuckPerms or a chat mod gives a player stay as they are: `[Admin] Ana [Goblinbane]`. Tried with LuckPerms 5.4.150 together with LuckPerms Chat Prefix, Better Chat and PlayerName Styler. A mod that writes the whole chat line itself, as the first two do, leaves the title out of the chat; the prefix always stays. A mod that puts its own floating text in place of the name over the head keeps that text, and the title stands above it.

When the name over the head is hidden, by a team, by sneaking behind a wall or by another mod, the title is hidden with it.

## Use titles elsewhere

The condition `TITLE` asks whether a player has earned a title. They need not wear it. It works for answers in conversations, for NPCs that only some players see, for regions, lessons and everywhere else with conditions:

```yaml
conditions:
  - {type: TITLE, target: "storynpcs:goblinbane", operator: "=="}
```

`!=` asks for players without it. Other mods can listen to `TitleEvent` in the API.

## The file

Titles are files in `world/storynpcs/definitions/titles/`. Only `id` and `name` are needed.

```yaml
schemaVersion: 1
id: "storynpcs:goblinbane"
name: "Goblinbane"
color: 10216298
about: "Finish the goblin bounty of Captain Valerie."
conditions:
  - {type: QUEST_STATUS, target: "storynpcs:bounty_goblins", operator: "==", value: COMPLETED}
```

| Field | Default | |
|---|---|---|
| `name` | | what others see, up to 48 characters |
| `color` | gold | a whole number, as in the example. The form and the command `set` take `#9BE36A` |
| `about` | | how to earn it, for the journal |
| `conditions` | | whoever meets all of them earns it, up to 16 |
| `keep` | `true` | whether it stays when the conditions no longer hold |
| `hidden` | `false` | whether it is a secret until it is earned |
| `enabled` | `true` | `false` hides it from everybody. Nobody loses it |

A quest gives it with this reward, and a conversation with this action:

```yaml
rewards:
  - {type: TITLE, target: "storynpcs:goblinbane"}
```

```yaml
actions:
  - {type: GIVE_TITLE, target: "storynpcs:goblinbane"}
```

If you delete a title, players stop wearing it. Make one with the same id again, and those who had earned it have it again.

## Commands

| Command | What it does |
|---|---|
| `/storynpcs title list` | your titles and those you can earn. On the console: all titles |
| `/storynpcs title wear <title>`, `/storynpcs title off` | puts one on, or takes it off |
| `/storynpcs title give <players> <title>` | gives it |
| `/storynpcs title take <players> <title>` | takes it away |
| `/storynpcs title new` | opens the editor for a new title |
| `/storynpcs title create <name>` | makes one without the editor, also from the console |
| `/storynpcs title edit <title>` | opens the editor |
| `/storynpcs title set <title> <field> <value>` | changes `name`, `color`, `about`, `keep`, `hidden` or `enabled` |
| `/storynpcs title info <title>` | one title, and how many players online wear it |
| `/storynpcs title delete <title>` | deletes it |

The first two work for every player.

## Settings

The section `titles` of the [settings](../CONFIGURATION.md) says where titles are shown: over the head and in the player list at first, not in the chat. `titles.announce` says who reads that somebody earned one: the player, everybody or nobody. `titles.enabled` turns titles off for the whole server, and nobody loses what they earned.

Each player can turn off the titles over other players' heads for themselves, in the settings of the mod.

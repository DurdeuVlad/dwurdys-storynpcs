# Boss fights

Any NPC can be a boss: with attacks that players see coming, phases, helpers, and a fight that is fair for one player and for twenty. NPCs that you don't turn into bosses fight as they always did.

## The quickest way: copy one that is finished

Open the NPC Wand, choose a new NPC and start from **Boss**. You get a bandit chief with three phases: he fights alone, calls two archers at 65 percent health, and grows and drops rocks from 30 percent on. Fight him once, then change what you like on the **Boss** page of the editor.

The same boss is the file [bandit_chief.yaml](examples/bandit_chief.yaml), with a comment on every important line.

## What players see

1. The boss gets ready and a mark appears on the ground. The mark fills up. When it is full, the blow lands.
2. Whoever stands outside the mark by then is not hit. Marks lie on stairs and slopes, and nobody on another floor is hit.
3. A new phase begins with a roar and a short shield, so everybody notices that something changed.
4. When the last fighter is defeated or leaves, the boss waits a few seconds, goes back to its place and has full health again.

Players can choose another color for the marks and how strong they are in **Mods > StoryNPCs > Config**, for example when they can't tell red from green. The server doesn't change that.

## Make your own

In the editor, open **Boss** and turn on **Is a boss**. That already gives a fight with two phases. An attack or a phase is one line: click it to open it. **All** at the top shows the rarer options.

### Attacks

| Type | What happens | Uses, and what counts when you leave it out |
| --- | --- | --- |
| `CIRCLE` | Hits everybody in a circle. | `aim` SELF, `radius` 5, `damage` 8 |
| `CONE` | Hits everybody in front of the boss. | `aim` TARGET, `radius` 8, `angle` 90, `damage` 8 |
| `CHARGE` | The boss runs along a line and hits everybody in its way. | `aim` TARGET, `length` 14, `width` 3, `damage` 10 |
| `ROCKS` | Rocks fall on the fighters and around them. | `count` 8, `radius` 2, `length` 12, `damage` 6, `block` minecraft:cobblestone |
| `HELPERS` | Calls NPCs or mobs. They leave when the fight is over. | `helper`, `count` 2, `maxAlive` 4, `length` 6 |
| `SHIELD` | Nothing hurts the boss for a while. | `durationTicks` 120, `shieldHealth` 0 (damage that breaks it), `whileHelpersLive` |
| `SPELL` | Casts a spell of [Iron's Spells](IRONS_SPELLS.md), when that mod is on the server. | `spell` such as `irons_spellbooks:fireball`, `spellLevel` 1, `aim` TARGET |

`aim` is `SELF`, `TARGET` (who it fights), `RANDOM` or `FARTHEST`. Every attack can also have `warningTicks`, `cooldownTicks`, `weight` (how often, 10 is normal), `minDistance`, `maxDistance`, `line`, `animation` and `sound`. Attacks that hit can have `knockback`, `effect`, `effectTicks`, `effectLevel` and `color`.

**Spells.** A spell has no mark on the ground. The boss gets ready for `warningTicks`, then stands still and casts, and Counterspell breaks it off. It needs a clear line to its target. How hard it hits is up to the spell and its level; `damagePercent` of the phase and `bosses.damagePercent` count too. Without the mod the boss leaves its spells out and does its other attacks. In the editor the type **Spell** is there only with the mod. Iron's Spells has no version for Minecraft 26.1.2 yet.

**How long to warn.** 20 ticks are one second. Half a second is for the quick, one second is fair, two seconds suit a blow that nearly kills. Attacks with a big mark need more, because players have farther to walk.

**How hard to hit.** Plain blows of the boss are its **Damage** under **Fight** plus that of its weapon: 1 and an iron sword are 6. Keep the attacks with a mark above that, so that stepping out is worth it.

### Phases

Phases come one after the other. The first begins with the fight. Each later one begins at `belowHealthPercent` of its health or `afterSeconds` after the phase before it, whichever comes first. A phase can change:

- **What it does**: `attacks` of its own beside those in every phase, `pauseTicks` between attacks (40), `damagePercent`, `damageTakenPercent`.
- **How it looks**: `look` with `modelSize`, `skinTexture`, `glowTexture`, `modelId` (any mob), `tint`, `bossBarColor`, `movementSpeed`, `equipment`, `name` and `title`. What you leave out stays as it was in the file.
- **What it says and plays**: `line`, `animation`, `sound`, `music`.
- **Who helps**: `helper` and `helperCount`.
- **How safe it is at the start**: `shieldSeconds` (2).

One huge blow stops where the next phase begins, so that nobody misses a phase. `skipPhases: true` turns that off.

### A fair fight

| Value | Usual | What it does |
| --- | --- | --- |
| `arenaRadius` | 32 | The fight goes this many blocks from the place of the boss. Who is outside can't hurt it, and it doesn't follow. 0 is no limit. |
| `startRadius` | 0 | The fight begins when a player comes this near. With 0 it begins with the first blow, or on sight of players its faction is hostile to. |
| `resetSeconds` | 8 | So long after the last fighter is gone the boss starts over. 0 is never. |
| `healthPerPlayerPercent` | 50 | More health for each fighter after the first. Two fighters: one and a half times. |
| `damagePerPlayerPercent` | 5 | More damage for each fighter after the first. |
| `maxCountedPlayers` | 20 | Further fighters make it no stronger. |
| `startLine`, `resetLine`, `music` | | What it says when the fight begins and when it wins, and what fighters hear. |

Only players who fight count: who hit the boss, were hit by it or healed a fighter. Marks don't hurt those who only watch. The health bar keeps its share when somebody joins, and the boss doesn't shrink when somebody falls.

**Drops.** Bosses use the same rule as every NPC, see [who gets the drops](PARTIES.md#for-owners-who-gets-the-drops). With `lootFor: "FIGHTERS"`, everybody who fought gets drops of their own and the kill counts for their quests.

**Levels.** The level of a boss counts for these attacks too, and helpers who are NPCs without a level of their own come with the level of the boss.

## The log of drops

The journal has a page **Bosses**. For each boss it shows how often the player beat it, and a slot for everything it can drop: green with the item once the player has picked one up, faint until then. A boss that nobody finds now, such as one from a world event, stays in the journal of those who beat it. A **secret boss** comes into the journal with the first victory over it.

- Every NPC with a boss bar or a boss fight has a log. It is made from its drops, and there is nothing to set up. When you change the drops, the log changes with them, and nobody loses what they have.
- An item counts for whoever picks it up from the boss. Traded items and things that somebody threw away do not count.
- A victory counts for everybody whose quests it counts for, see [who gets the drops](PARTIES.md#for-owners-who-gets-the-drops).
- Counting starts with version 1.8.0.

Two conditions use the log, in conversations, [titles](TITLES.md), regions and everywhere else. The first one works for every NPC, not only for bosses:

```yaml
conditions:
  - {type: NPC_DEFEATS, target: "storynpcs:goblin", operator: ">=", value: "100"}
  - {type: BOSS_DROPS, target: "storynpcs:bandit_chief", operator: ">=", value: "3"}
```

`BOSS_DROPS` counts different items, not how many of each.

## Commands

| Command | What it does |
| --- | --- |
| `/storynpcs boss list` | Bosses that are loaded, with place, health and phase. |
| `/storynpcs boss attacks <npc>` | Its attacks with their numbers. |
| `/storynpcs boss start <npc>`, `reset <npc>` | Begins the fight with the nearest player whom the boss sees in its arena, up to 32 blocks away, or makes the boss start over. |
| `/storynpcs boss phase <npc> <number>` | Goes to a phase. Good for trying out the last one without fighting through the others. |
| `/storynpcs boss attack <npc> <number>` | Makes it do one attack now. |
| `/storynpcs boss edit <npc> on`, `off` | Turns the fight on or off. What you set up is kept. |
| `/storynpcs boss edit <npc> set <path> <value>` | Changes any value of the file. `none` gives back the usual value. |
| `/storynpcs boss edit <npc> add <path> <value>` | Adds an attack (`attacks circle`, `phases.2.attacks helpers minecraft:zombie`, `attacks spell irons_spellbooks:fireball`) or a phase (`phases 50`, begins at 50 percent health). |
| `/storynpcs boss edit <npc> remove <path>` | Takes out an attack, a phase or a value. |

| `/storynpcs boss log <player>` | Every NPC the player has beaten, how often, and how many drops of each boss they have. |
| `/storynpcs boss log <player> <npc>` | One of them with all its drops and their chances. |
| `/storynpcs boss log <player> <npc> defeats <times>`, `found <item>`, `found all`, `clear` | Changes the log of a player, for example to make up for a lost item. |

A path is made of the names in the file, and entries count from 1: `phases.2.attacks.1.radius`. The Tab key completes paths and values. All of it works from the console and command blocks.

To start, reset and steer fights a player needs the permission `storynpcs.bosses`, to change them `storynpcs.npcs`.

## Settings of the server

In `config/storynpcs-server.toml` or with `/storynpcs config`: turn all boss fights off, make every boss easier or harder at once (`bosses.healthPercent`, `bosses.damagePercent`, `bosses.warningPercent`), and turn off growing, starting over or the arena rule. `bosses.dropLog` turns the log of drops off, `bosses.dropLogMissing` hides what players have not found yet behind a question mark, `bosses.dropLogChances` shows how likely each drop is, and `bosses.dropLogAnnounce` tells players in the chat about each new one. All of them are in [settings](../CONFIGURATION.md#all-settings).

## For mods

`com.storynpcs.api.event.NpcBossFightEvent` tells when a fight starts, a phase begins, the boss starts over or is defeated. `BossDropEvent` tells when a player picks up a drop of a boss, and whether it was the last one missing.

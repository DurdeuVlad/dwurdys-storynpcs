# Iron's Spells: mages, scrolls and spell quests

> **Not on Minecraft 26.1.2 yet.** Iron's Spells has no version for it, so nothing on this page works there today. It works on Minecraft 1.21.1. Files that use it load on 26.1.2 and are kept as they are.

With [Iron's Spells 'n Spellbooks](https://www.curseforge.com/minecraft/mc-mods/irons-spells-n-spellbooks) 3.11.0 or newer on the server, your NPCs cast its spells in a fight, sell its scrolls, and give quests about magic.

You need no extra file. `/storynpcs integrations` shows whether Iron's Spells works here, and a click on a line lists all spells with their ids.

## A mage in the editor

1. Open the NPC and go to the **Fight** page. Below **Special abilities** is the list **Spells**. It is there only with Iron's Spells on the server.
2. Press **Add a spell** and choose one. The list shows the school and the highest level that players reach.
3. Set the **Level** (1 to 20), **When** it is cast and the **Pause** until the next time.
4. **Health at most** makes the spell wait until the NPC has only this much of its health left. 40% suits healing.
5. Set **Fights by** to **Staying back**. The NPC then keeps about the distance of **Tactic range** and backs off when somebody comes near.

With **All** switched on, each spell also has:

| Row | What it does |
| --- | --- |
| **Chance** | How likely it is each time the spell is due. |
| **Range** | How near the target must be. Only for spells with **When** set to **During a fight**. |

An NPC can have up to 16 spells from the editor, and mix them with a sword, a bow and the other abilities.

## How an NPC casts

- One spell at a time, with a second of rest after each. Of the spells that are due, the one that was cast the longest ago comes first.
- It needs no mana, no spellbook and no scroll.
- While it casts, it stands still and does not strike. That is the moment to attack it.
- Counterspell breaks off its spell. Hits do not.
- It casts only when it sees its target. A spell for **When it is hit** goes to whoever hit it.
- Short spells wait until the target is close enough: breaths, for example, need 8 blocks, and Divine Smite needs 3. So a mage who stays back at 12 blocks never uses them.
- Spells deal no damage to bystanders, to NPCs of its own faction and to the player who hired it. Effects such as slowness, and a fire that is already burning, can reach them.
- Healing and strengthening spells work on the NPC itself or its friends, as the text of the spell says.
- Creatures that a spell calls fight the target of the NPC.

16 spells are not in the list, because they do nothing for an NPC, such as Recall, Portal, Evasion and Summon Ender Chest.

## Bosses that cast

In a [boss fight](BOSSES.md#attacks) a spell can be one of the attacks, also in one phase only: choose the type **Spell** on the **Boss** page.

## Sell scrolls

In the shop editor, click the item that an offer gives and search for `scroll`. Every spell is there at every level, like in the creative inventory. The same list works for prices, gifts and wages.

The shop needs no setting: it also sells scrolls when the integration is switched off.

## Teach spells for a price

An NPC can be a trainer who teaches eldritch spells, or gives scrolls as lessons that a player can take only once or once a day. In the editor, open **Role & job**, switch on **Lessons** and choose **Iron's Spells: teach** or **Iron's Spells: scroll**. With a command, for 20 echo shards:

```
/storynpcs npc lesson add storynpcs:ember_mage mod irons_spellbooks:learn irons_spellbooks:sculk_tentacles 1 minecraft:echo_shard 20
```

Nobody pays for a spell that they know already. [More about trainers](LIFEPATH.md#trainers).

## Quests, conditions and rewards

| `customType` | Use it as | `target` | The number |
| --- | --- | --- | --- |
| `irons_spellbooks:cast` | quest step | a spell, a school such as `#irons_spellbooks:fire`, or `any` | how often |
| `irons_spellbooks:spell_level` | condition, quest step | a spell | the level in the spellbook or the gear that the player wears or holds |
| `irons_spellbooks:learned` | condition, quest step | a spell that has to be learned | |
| `irons_spellbooks:learn` | quest reward, action of an answer, lesson | a spell that has to be learned | |
| `irons_spellbooks:scroll` | quest reward, action of an answer, lesson | a spell | the level |

In Iron's Spells only the eldritch spells have to be learned. All others work as soon as a player has a scroll or has put them into a spellbook, so for "learn Fireball" use `spell_level` with the number 1.

These kinds are in the type lists of the quest editor, the conversation editor and the conditions of an NPC, as **Iron's Spells: ...**. Spells of add-ons for Iron's Spells are in the lists too. If an add-on was made for another version of Iron's Spells, one of its spells can fail. NPCs then stop casting that spell, the log names it, and all others go on.

## With commands

```
/storynpcs npc ability spell storynpcs:ember_mage irons_spellbooks:fireball 2 update 200
/storynpcs npc ability set storynpcs:ember_mage 1 below_health_percent 50
/storynpcs npc ability list storynpcs:ember_mage
/storynpcs quest objective add storynpcs:first_sparks mod irons_spellbooks:cast #irons_spellbooks:fire 10
/storynpcs quest reward add storynpcs:first_sparks mod irons_spellbooks:scroll irons_spellbooks:fireball 2
/storynpcs quest reward add storynpcs:first_sparks mod irons_spellbooks:learn irons_spellbooks:sculk_tentacles
```

## In files

A complete mage who also sells a scroll: [mage_npc.yaml](examples/mage_npc.yaml). A quest: [spell_quest.yaml](examples/spell_quest.yaml).

```yaml
abilities:
  - type: SPELL
    trigger: UPDATE          # UPDATE during a fight, ATTACK when it hits, DAMAGED when it is hit
    spell: "irons_spellbooks:heal"
    level: 3
    cooldownTicks: 300       # 20 ticks are a second, 1200 at most
    belowHealthPercent: 50   # works for every type of ability
```

An answer that teaches a spell:

```yaml
actions:
  - { type: "CUSTOM", customType: "irons_spellbooks:learn", target: "irons_spellbooks:sculk_tentacles" }
```

## Settings

All of them work at once with `/storynpcs config set <setting> <value>`:

| Setting | Default | What it does |
| --- | --- | --- |
| `irons_spellbooks.enabled` | `true` | The whole integration. |
| `irons_spellbooks.npcsCast` | `true` | Only the casting of NPCs. |
| `irons_spellbooks.npcDamagePercent` | `100` | Damage of the spells of NPCs. Creatures that they call are not included. |
| `irons_spellbooks.notForNpcs` | `[]` | Spells that no NPC casts, such as `irons_spellbooks:black_hole`. |

Spells of NPCs leave your blocks alone unless you allow it in the settings of Iron's Spells (`spellGriefing`). A spell that is disabled there is not cast by NPCs either.

## Without Iron's Spells

NPCs fight with everything else they have. A mage who stays back and has no bow comes closer and strikes instead. Conditions about spells are not met, and rewards about spells are left out, while all others are given. An offer whose item does not exist is not for sale. Your files stay as they are and work again when Iron's Spells is back.

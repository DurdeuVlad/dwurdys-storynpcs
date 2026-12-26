# Parties and shared loot

Players do quests together, and you decide per NPC who gets the drops.

## For players

- **Invite**: sneak and right-click a player with an empty hand, then press **Invite**. The key **O** and `/storynpcs party` open the same window.
- **Answer**: click **[Accept]** in the chat, or press **O** within five minutes.
- **On your screen**, each other member has a small frame with their health and their next step of the quest you share. It is gray when they are away or dead. Side, height and size are in **Mods > StoryNPCs > Config**.

What counts for all members within 64 blocks who have the quest:

| Step | Counts for the party |
| --- | --- |
| Defeat something | yes |
| Talk to an NPC | yes, for members who are done with the steps before it |
| Visit a place | yes |
| Collect or hand over items | no, everyone brings their own |

Everyone keeps their own quests, counts and rewards. Members who do not have the quest get nothing for it, so accept it first. Whoever leads the party invites, removes and picks the next leader. While the leader is offline, any member can take over by doing one of these.

Commands: `/storynpcs party invite|accept|decline|remove|leader <player>` and `/storynpcs party leave`. The older `/storynpcs team` still works.

## FTB Teams

When FTB Teams is installed, its parties are used by themselves. Players in one invite and remove members there. Everyone else can still make a party in StoryNPCs.

## For owners: who gets the drops

In the NPC editor, open **Items** and set **Drops go to**. In a file it is `lootFor`:

```yaml
inventory:
  lootFor: "FIGHTERS"
  drops:
    - item: { itemId: "minecraft:emerald", count: 3 }
      chancePercent: 50
```

| `lootFor` | Who gets drops and experience |
| --- | --- |
| `DEFAULT` | What your server set, see [settings](#settings). Every NPC starts with this. |
| `ANYONE` | One set of drops for whoever picks it up. Every NPC did this before 1.6, and it is the server setting until you change it. |
| `LAST_HIT` | The player who landed the last hit. |
| `PARTY` | That player and the party members nearby. |
| `FIGHTERS` | Everyone who hurt the NPC, was hurt by it or healed one of them in the last five minutes, and the party members near them. |

Except for `ANYONE`, each of these players gets their own roll of the drops. Nobody else sees those items or can pick them up. Whoever stands more than 16 blocks from the body finds them at their feet. With `FIGHTERS`, the kill also counts for the quests of all of them: use it for bosses that many strangers fight together.

## Settings

Change them in the game or the console with `/storynpcs config set <key> <value>`. They apply at once and are saved with the world. `/storynpcs config get` shows all.

| Key | Default | Range | What it does |
| --- | --- | --- | --- |
| `party.enabled` | 1 | 0 or 1 | 0 turns parties off, also those of FTB Teams. Parties that exist are kept until you turn them on again. |
| `party.range` | 64 | 8 to 512 | How near, in blocks, members share kills, visits and talks. |
| `party.max.members` | 8 | 2 to 40 | The largest party made in StoryNPCs. |
| `loot.default.rule` | 0 | 0 to 3 | Who gets the drops of NPCs with the rule `DEFAULT`: 0 `ANYONE`, 1 `LAST_HIT`, 2 `PARTY`, 3 `FIGHTERS`. |
| `loot.fighter.seconds` | 300 | 10 to 3600 | How long a hit or a heal makes somebody a fighter. |
| `loot.walk.blocks` | 16 | 0 to 64 | Players farther from the body find their drops at their feet. |

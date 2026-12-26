# Scenes: NPCs that act together

A scene is a list of things that NPCs do, each at its second. Players near them watch it like a
short play: a guard walks to the gate, a merchant calls out, both turn to the player.

Put a file into `world/storynpcs/definitions/scenes/`, for example `arrest.yaml`:

```yaml
schemaVersion: 1
id: "mypack:arrest"
maxDurationTicks: 1200
steps:
  - { atSeconds: 0, npc: "mypack:guard", do: SAY, value: "Stop, thief!" }
  - { atSeconds: 1, npc: "mypack:guard", do: WALK, value: "120 64 -35" }
  - { atSeconds: 1, npc: "mypack:thief", do: LOOK, value: "mypack:guard" }
  - { atSeconds: 5, npc: "mypack:thief", do: POSE, value: SNEAKING }
  - { atSeconds: 6, npc: "mypack:guard", do: ANIMATE, value: "point 3" }
```

Then `/storynpcs reload` and `/storynpcs scene start mypack:arrest`. The NPCs must stand in a loaded
part of the world. A conversation can start a scene with the same command.

| `do` | `value` |
|---|---|
| `SAY` | The line. `@player` and `@npc` become names |
| `WALK`, `TELEPORT` | A place, `120 64 -35`, or counted from the NPC, `~3 ~ ~`. This is its place from then on |
| `LOOK` | A direction from -180 to 180, a place, the id of an NPC, or `player` |
| `ANIMATE` | Name of an animation, and how many seconds: `wave 3` |
| `POSE` | `NORMAL`, `SITTING`, `LYING`, `SNEAKING`, `DANCING` or `AIMING` |
| `EQUIP` | An item id or `none`, with `slot`, for example `slot: RIGHT_HAND` |
| `FACTION` | Id of a faction |
| `SPEED` | Walking speed; 0.25 is normal |
| `SIZE` | 1 to 30; 5 is normal |
| `FOLLOW`, `ATTACK` | Id of an NPC, `player`, or `none` to stop |
| `COMMAND` | A command that the NPC runs from where it stands |
| `RESET` | Nothing. The NPC is as it was before the scene |

- `player` is the player nearest to the NPC.
- What a scene changes stays afterwards, also after a restart.
  `/storynpcs scene cancel mypack:arrest` stops the scene and undoes it.
- `/storynpcs scene info mypack:arrest` lists the steps in order.
- A scene can have 512 steps in up to an hour. `maxDurationTicks` ends it; 20 ticks are a second.

Scenes from CustomNPCs come over with the [import](MIGRATION_GUIDE.md).

You can also write a scene in the game: right-click the air with the NPC Wand, choose **Scenes** and
press **New**. **Play here** starts it in front of you, and starts it over when you press it again.

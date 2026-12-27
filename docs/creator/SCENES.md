# Scenes: NPCs that act together

A scene is a list of things that NPCs do, each at its second. Players near them watch it like a
short play: a guard walks to the gate, a merchant calls out, both turn to the player.

The village [Sorrelwick](ZONES.md#sorrelwick-a-frozen-village-for-level-20-and-up) has two cutscenes to copy from.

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
| `COMMAND` | A command that the NPC runs from where it stands. `%player%` is the player for whom the scene was started, however far away; without one, the nearest. For several players it runs once for each |
| `RESET` | Nothing. The NPC is as it was before the scene |

- `player` is the player who started the scene, while they are within 64 blocks; otherwise the player nearest to the NPC.
- What a scene changes stays afterwards, also after a restart. So an NPC with a [daily routine](ROUTINES.md) that the
  scene sent somewhere or gave a pose stays like that. Let its last step be `RESET`, and its day goes on.
  `/storynpcs scene cancel mypack:arrest` stops the scene and undoes it.
- `/storynpcs scene info mypack:arrest` lists the steps in order.
- A scene can have 512 steps in up to an hour. `maxDurationTicks` ends it; 20 ticks are a second.

## A camera: scenes as cutscenes

With a `camera` in its file, players see a scene from other places than their own eyes:

```yaml
schemaVersion: 1
id: "mypack:rebuilt"
name: "The village stands again"
steps:
  - { atSeconds: 5, npc: "mypack:mara", do: SAY, value: "Look, @player. We did it." }
camera:
  watchers: STARTER
  shots:
    - { atSeconds: 0, x: 120.5, y: 90, z: -60.5, yaw: 0, pitch: 40, move: CUT, text: "One month later" }
    - { atSeconds: 4, x: 120.5, y: 70, z: -42.5, yaw: 0, pitch: 15, move: SMOOTH, text: "-" }
    - { atSeconds: 5, x: 118.5, y: 65.6, z: -37.5, lookAt: "mypack:mara", move: CUT }
```

You do not have to write numbers. Fly to where the camera should be, look the way it should look, and use
`/storynpcs scene camera mypack:rebuilt add`, or open the scene in the hub and click
**Add a shot from where I stand**. The first shot is at 0 seconds and each next one 4 seconds later, until you change it.

| Of a shot | What it is |
|---|---|
| `atSeconds` | When the camera is there, counted from the start of the scene |
| `x`, `y`, `z` | Where the camera is |
| `yaw`, `pitch` | Where it looks. `yaw` 0 is south, 90 west, 180 north, -90 east; `pitch` -90 is up, 90 down |
| `lookAt` | Id of an NPC, or `player`: the camera turns to them wherever they go. Without them it looks along `yaw` and `pitch` |
| `move` | How it gets there from the shot before: `SMOOTH` flies and starts and stops gently, `LINEAR` flies at one speed, `CUT` is there at once |
| `text` | Is read below the picture until another shot has a text. `-` ends it |

| Of the camera | Default | What it is |
|---|---|---|
| `watchers` | `NEAR` | `NEAR`: every player within `radius`. `STARTER`: who started it. `PARTY`: that player and the members of their party within `radius` |
| `radius` | 32 | Blocks from where the scene starts, 1 to 128 |
| `seconds` | 0 | When the camera lets go. 0 is three seconds after the last shot |
| `skippable` | `true` | Players hold the key for jumping to skip. The scene goes on for everybody else |
| `bars` | `true` | Black bars above and below the picture |
| `fade` | `true` | The screen goes black for a moment at the start and at the end |

- What NPCs say in the scene is read below the picture, with their name.
- While a player sees a cutscene, they cannot move, nothing hurts them and no monster goes after them. For the others
  they stand where they are.
- **Keep the camera near the players.** The game only has the blocks and NPCs around a player, so a camera farther away
  than their view distance shows nothing.
- To start it for one player, such as from an answer in a conversation:
  `/storynpcs scene start mypack:rebuilt for %player%`. The conversation waits and goes on after the scene. Players for whom it is
  started while it plays already, such as the friends of a party, see the rest of it, and the commands for `%player%` that they have missed run for them at once. If the
  steps of the scene are all `SAY`, they see it from the start. Whoever leaves the game gets the remaining commands for `%player%` right away.
- Combine it with a [changing place](SITES.md): let the answer change the place first, and start the scene after it.
- A scene can have a camera and no steps at all, to show a place.

| Command | What it does |
|---|---|
| `/storynpcs scene camera <scene>` | Lists the shots with their numbers |
| `... add [seconds] [move]` | A new shot from where you stand |
| `... shot <number> here` | Takes that shot again from where you stand |
| `... shot <number> go` | Puts you where the camera is |
| `... shot <number> at`, `move`, `look`, `text` | Changes one thing of it; `none` for no NPC or no text |
| `... shot <number> remove`, `... clear` | Removes one shot, or the whole camera |
| `... set <field> <value>` | `watchers`, `radius`, `seconds`, `skippable`, `bars` or `fade` |
| `... test` | Shows only the camera, only to you |
| `/storynpcs scene skip <players>` | Gives players their own eyes back |

Players can turn cutscenes off for themselves with **Cutscenes** in the settings of the mod. For the whole server,
see `scenes` in the [settings](../CONFIGURATION.md).

Scenes from CustomNPCs come over with the [import](MIGRATION_GUIDE.md).

You can also write a scene in the game: right-click the air with the NPC Wand, choose **Scenes** and
press **New**. **Play here** starts it in front of you, and starts it over when you press it again.

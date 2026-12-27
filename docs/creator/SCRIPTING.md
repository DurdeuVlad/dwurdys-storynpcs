# Scripting: make an NPC or a block do what you want

For server owners and pack makers who want an NPC to react in ways the editors do
not offer: talk when something happens, walk somewhere, start a fight, run a
command. You need to be able to edit a text file and read a little JavaScript.

## 1. Your first script

A script is one YAML file in your world's `storynpcs/definitions/scripts/` folder:

```yaml
schemaVersion: 1
id: "storynpcs:hello"
hooks: [interact]
capabilities: [npc.say]
source: |
  function interact() {
    storynpcs.say("Hello, @player!");
  }
```

Tell the NPC to use it, in its file in `definitions/npcs/` or in the editor under
Rules (up to eight scripts for one NPC):

```yaml
scripts: ["storynpcs:hello"]
```

Run `/storynpcs reload`, then click the NPC.

- **hooks** are the moments when the game calls your script. Each is a function
  of the same name in `source`.
- **capabilities** are what the script may do. If one is missing, the action does
  nothing and the server log says which one to add.
- `storynpcs` does things, `context` tells what happened.

`examples/guide_script.yaml` with `examples/guide_npc.yaml` is a complete NPC: a
guide who greets you, walks ahead, gives you bread and goes back to her post.

## 2. When a script runs

| Hook | When |
|---|---|
| `init` | the NPC is loaded. It also runs once without an NPC when the script itself is loaded; `context.npcUuid()` is null then |
| `interact` | a player clicks the NPC |
| `damaged` | something hurts the NPC. An NPC that cannot be hurt never gets it |
| `killed` | the NPC dies |
| `target` | the NPC picks somebody to fight |
| `target_lost` | the NPC stops fighting somebody |
| `arrived` | a walk that this script started has ended |
| `timer` | a timer that this script started is due |
| `redstone` | the redstone signal at a scripted block or door has changed |
| `clicked` | a player in survival mode hits a scripted block or door |
| `touch` | a player stands on a scripted block, or in one that is not solid. At most twice a second |
| `door` | a scripted door was opened or closed, by whomever |
| `tick` | 20 times a second. Prefer a timer |
| `dialog` | a player opens **any** conversation or picks an answer, also with other NPCs. Check `context.dialogueId()` |
| `quest` | a player starts, finishes or fails **any** quest. Check `context.questId()`, and `questStatus` for which of these it was |

## 3. What happened: `context`

Each of these is a function, so write the brackets. What does not apply is null.

| | |
|---|---|
| `block()` | the scripted block or door the hook is about, as `"x y z"`. Otherwise null |
| `npcId()`, `npcUuid()` | the NPC's file id, and this one NPC in the world |
| `playerUuid()`, `playerName()` | the player who clicked, hit, talks and so on |
| `levelKey()` | the world, such as `minecraft:overworld` |
| `dialogueId()`, `dialogueNode()` | the conversation, and the line it is at now |
| `dialogueFrom()`, `dialogueOption()` | the line that was answered and the number of the answer, from 0. When the conversation has just opened: null and -1 |
| `questId()` | the quest, in `quest` |
| `walkName()`, `arrived()` | which walk ended, and whether the NPC got there, in `arrived` |
| `timerName()` | which timer, in `timer` |
| `args()` | the text after `/storynpcs script trigger <script> <hook>` |

`arrived` and `timer` still know the player from the hook that started them.

## 4. What an NPC can do: `storynpcs`

Actions return `true` when they worked. `player` is a UUID, usually
`context.playerUuid()`. Parts in brackets can be left out.

### Talk: `npc.say`

| | |
|---|---|
| `say(text)` | a speech bubble for everybody near. `@player` and `@npc` become names. `false` if nobody is near enough |
| `sayTo(player, text)` | the same for one player |
| `openDialogue(player, dialogueId)` | opens a conversation with this NPC |

How far it is heard, and whether the line also goes to the chat, comes from the
NPC's `voice` settings; 16 blocks if there are none. A line holds up to 1,024 characters.

### Walk: `npc.walk`

| | |
|---|---|
| `walkTo(x, y, z [, name] [, speed])` | walks to a place, up to 512 blocks away |
| `walkToPlayer(player [, name [, speed]])` | walks up to a player and follows if they move |
| `walkHome([name [, speed]])` | walks back to where the NPC was placed |
| `stopWalking()` | ends the walk, without `arrived` |
| `isWalking()` | whether such a walk is going on |
| `npcX()`, `npcY()`, `npcZ()`, `distanceTo(player)` | where the NPC is. The distance is -1 if the player is in another world |

- The call returns at once. Put what comes next into `arrived`, and use the name to
  tell walks apart.
- Speed 1 is normal, 2 is twice as fast.
- The NPC stops to fight, or when a player talks to it, and then goes on.
- Its own work, patrol and wandering wait until it has arrived.
- An NPC that a player has hired follows that player and takes no such orders.
- A walk ends when the server stops. It is not taken up again.

### Fight: `npc.attack`

| | |
|---|---|
| `attack(uuid)` | attacks this player or mob. Not players in creative mode |
| `stopAttacking()` | forgets everybody it is angry with |

### Animations: `npc.animate`

| | |
|---|---|
| `animate(name [, ticks])` | plays one that comes with the mod, such as `wave`, `bow`, `clap` or `dance`, or your own by its id. `/storynpcs animation` shows all of them. With `ticks` it goes on for that long. Without, one that repeats or stays goes on until you stop it |
| `stopAnimation()` | ends it |

### Commands: `npc.command`

| | |
|---|---|
| `runCommand(command)` | runs any command and returns its number, 0 if it failed |
| `commandOutput()` | what the last command answered |

- The NPC runs it: `@s` is the NPC and `~ ~ ~` is where it stands.
- It has the rights of a command block (permission level 2), unless the server sets
  `script.commandPermission` to another level. It works even if
  `enable-command-block` is off, so give `npc.command` only to scripts you trust.
- `%player%` becomes the name of the player the hook is about. Commands that change
  players do not take a UUID, so use the name.
- The number tells how much was done, which makes prices easy:

```js
if (storynpcs.runCommand("clear %player% emerald 0") >= 5) {
  storynpcs.runCommand("clear %player% emerald 5");
  storynpcs.runCommand("give %player% diamond_sword");
} else {
  storynpcs.sayTo(context.playerUuid(), "That is five emeralds.");
}
```

### Change a block: `block.change`

Scripts of a [Scripted Block or a Story Door](BLOCKS.md) act on that block.

| | |
|---|---|
| `setLook(block)` | looks like another block, such as `minecraft:oak_log[axis=x]`. A door can look like other doors |
| `setPower(signal)` | gives a redstone signal from 0 to 15. Not for doors |
| `setLight(light)` | shines, from 0 to 15. Not for doors |
| `setSolid(true or false)` | `false`: players walk through it. Not for doors |
| `openDoor(true or false)`, `isDoorOpen()` | moves the door, whoever may open it by hand |
| `receivedPower()` | the redstone signal the block gets. Needs no capability |
| `power()`, `light()`, `isSolid()` | what the three actions above have set. Need no capability. Not for doors |

The hooks `init`, `interact`, `timer` and `tick` work for blocks too. `say` and `sayTo` write
into the chat of players within 16 blocks, `runCommand` runs from the middle of the block, and
`setData` saves with the block. A lamp that a click turns on and off:

```yaml
id: "storynpcs:lamp"
hooks: [interact]
capabilities: [block.change]
source: |
  function interact() {
    var on = !storynpcs.getData("on");
    storynpcs.setData("on", on);
    storynpcs.setLight(on ? 15 : 0);
    storynpcs.setLook(on ? "minecraft:sea_lantern" : "minecraft:stone");
  }
```

Saving the settings of the block in the game puts its look, light and signal back to what
the settings say.

### Remember things: nothing needed

| | |
|---|---|
| `setData(key, value)`, `getData(key)` | text (up to 1,024 characters), a number or true/false, saved with this NPC |
| `setTemp(key, value)`, `getTemp(key)` | the same, but forgotten when the NPC is defeated or unloaded or the server stops |

Use these and not a `var` outside of your functions: such a variable is shared by all
NPCs with the script and is lost on every reload. For lists use `JSON.stringify` and
`JSON.parse`. `null` forgets a key. One NPC can have 128 keys of each kind.

| | |
|---|---|
| `setPlayerData(player, key, value)`, `getPlayerData(player, key)` | the same about a player, for all scripts and NPCs |
| `setWorldData(key, value)`, `getWorldData(key)` | the same about the world, up to 1,024 keys |

### Timers: nothing needed

| | |
|---|---|
| `startTimer(name, ticks)` | runs `timer` once after that time; 20 ticks are a second |
| `cancelTimer(name)` | |

Each NPC has its own timers, up to eight for each script. They end when the server stops.

### Players: quests, factions, mail

| Function | Capability |
|---|---|
| `questStart(player, quest)` | `quest.start` |
| `questProgress(player, quest, objective, amount)` | `quest.progress` |
| `questComplete(player, quest)` | `quest.complete` |
| `questReset(player, quest)` | `quest.reset` |
| `factionSet(player, faction, points)` | `faction.progress.set` |
| `factionAdjust(player, faction, points)` | `faction.progress.adjust` |
| `factionRemove(player, faction)` | `faction.progress.remove` |
| `markDialogueRead(player, dialogue)` | `dialogue.mark.read` |
| `clearDialogueReadMarkers(player, dialogue)` | `dialogue.mark.clear` |
| `unlockTransport(player, location)` | `transport.unlock` |
| `sendMail(player, recipient, sender, subject, text)` | `mail.send` |

These only tell you something and need nothing: `questStatus(player, quest)` is `NOT_STARTED`,
`IN_PROGRESS`, `COMPLETED` or `FAILED`; `factionPoints(player, faction)` is a number;
`hasReadDialogue(player, dialogue)` is true or false.

`storynpcs.log(text)` writes a line to the server log; `storynpcs.hint(text)` writes the same line
only once.

## 5. An answer in a conversation that sends the NPC off

```yaml
hooks: [dialog]
capabilities: [npc.walk]
source: |
  function dialog() {
    if (context.dialogueId() == "storynpcs:gate_talk" && context.dialogueNode() == "show_me") {
      storynpcs.walkTo(120.5, 64, -30.5, "gate");
    }
  }
```

The NPC leaves when the player closes the conversation.

## 6. Test and repair

- `/storynpcs script list` shows all scripts, `/storynpcs script info <script>` one of them.
- `/execute as <npc> run storynpcs script trigger <script> <hook> [text]` runs a hook
  through that NPC. Without `execute as`, the script has no NPC to act.
- One run may do 32 actions and has 5 milliseconds (`tick`: 1). The time commands take
  does not count. A script that breaks the limits or fails three times in a row is
  stopped (`script.stopAfterFailures` changes the three), and the log says why. After the repair: `/storynpcs script reload`.
- What a script sets off in other scripts, for example by hurting an NPC, runs a tick later.
- `/storynpcs config set script.enabled false` turns all scripts of a server off, and `true` on
  again. See the [settings](../CONFIGURATION.md).

## 7. Coming from CustomNPCs

You do not have to rewrite your scripts. `/storynpcs import customnpcs` brings them over
unchanged, with the shared files they use, and marks them with `dialect: customnpcs`. You can
write that line into a script file yourself, too:

```yaml
id: "mypack:greeter"
dialect: customnpcs
hooks: [interact]
capabilities: [npc.say, npc.command]
source: |
  var count = 0;
  function interact(e) {
    count++;
    e.npc.say("Hello " + e.player.getName() + ", visit " + count);
  }
```

Such a script gets an event `e` as in CustomNPCs, and each NPC has its own variables.

- **Runs:** `init`, `tick` (twice a second), `interact`, `damaged`, `died`, `target`, `targetLost`,
  `timer`, `dialog`, `dialogOption`. Many calls are done with commands, so the script needs
  `npc.command`.
- **Never runs:** `kill`, `meleeAttack`, `rangedLaunched`, `collide`, `trigger`, `dialogClose`, `role`.
- **`e.npc`:** name, position, health, tags, effects, `say`, `sayTo`, `executeCommand`, `navigateTo`,
  `setAttackTarget`, `playAnimation`, `giveItem`, `dropItem`, timers, stored and temporary data.
- **`e.block`**, in scripts of blocks and doors: position, world, `setModel`, `setRedstonePower`, `setLight`,
  `setIsPassible`, `setOpen`, `remove`, `executeCommand`, timers, stored and temporary data. Their
  functions are `init`, `tick`, `interact`, `timer`, `redstone` with `e.power` and `e.prevPower`, `clicked`,
  `collide` (for players) and `doorToggle`. `fallenUpon`, `neighborChanged`, `broken`, `harvested`,
  `exploded` and `rainFilled` never run. The script file needs the capability `block.change`.
- **`e.player`:** name, position, health, tags, effects, `message`, `giveItem`, `removeItem`,
  `inventoryItemCount`, item in hand, level, game mode, sounds, quests, dialogs, faction points, stored data.
- **`e.npc.world`:** `broadcast`, `createItem`, time, rain, `setBlock`, sounds, particles, lightning, players, stored data.
- `e.npc.name` is the same as `e.npc.getName()`, and so on for every `get`, `is` and `set`.
- **Not here:** `setCanceled` (the script runs after it happened), how much damage a hit did, custom
  windows, `getMCEntity()` and Java classes. The import names the calls in your script that are missing.
- All limits of section 6 count. Asking for one coordinate of a player is one action.

If you write new scripts, or want to change an old one to the StoryNPCs way:

| CustomNPCs | StoryNPCs |
|---|---|
| `npc.say(text)` | `storynpcs.say(text)` |
| `npc.sayTo(player, text)` | `storynpcs.sayTo(player, text)` |
| `npc.navigateTo(x, y, z, speed)` | `storynpcs.walkTo(x, y, z, speed)` |
| `npc.clearNavigation()`, `npc.isNavigating()` | `storynpcs.stopWalking()`, `storynpcs.isWalking()` |
| `npc.executeCommand(command)` | `storynpcs.runCommand(command)`, its text is `storynpcs.commandOutput()` |
| `npc.setAttackTarget(entity)`, with `null` | `storynpcs.attack(uuid)`, `storynpcs.stopAttacking()` |
| `npc.getStoreddata()`, `npc.getTempdata()` | `setData`/`getData`, `setTemp`/`getTemp` |
| `player.getStoreddata()`, `world.getStoreddata()` | `setPlayerData`/`getPlayerData`, `setWorldData`/`getWorldData` |
| `npc.getTimers().start(id, ticks, repeat)` | `storynpcs.startTimer(name, ticks)`; start it again in `timer` to repeat |
| `block.setModel(name)`, `block.setRedstonePower(power)`, `block.setLight(light)` | `storynpcs.setLook(name)`, `setPower(power)`, `setLight(light)` |
| `block.setIsPassible(passible)`, `block.setOpen(open)` | `storynpcs.setSolid(!passible)`, `storynpcs.openDoor(open)` |
| `collide`, `doorToggle` | `touch`, `door` |
| `died`, `targetLost` | `killed`, `target_lost` |

Scripts cannot reach Java or Minecraft classes. What has no function here can often be
done with a command.

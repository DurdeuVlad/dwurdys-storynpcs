# Working together with other mods

For whoever adds the next mod to StoryNPCs. Authors of quests and conversations find what they need in the guide of each mod: [Lifepath](creator/LIFEPATH.md), [Farmer's Delight](creator/FARMERS_DELIGHT.md) and [Iron's Spells](creator/IRONS_SPELLS.md).

> **On this branch (Minecraft 26.1.2)** none of the three mods has a version yet. Their kinds are known, so files that use them load and are kept, but their classes, their game tests and `libs/` are only on `main`. In `OutsideMod` they have `null` where their class is made. Once a mod is out for 26.1.2, bring its class over from `main` and follow the steps below.

## What the hook does

StoryNPCs has one place where content can use another mod: the package `com.storynpcs.integration`. A mod brings **kinds**. A kind is one thing that the mod knows about a player or can give, with an id such as `lifepath:skill_level`.

Definitions use a kind with `type: CUSTOM`, `customType` for the kind and `target` for the thing that is meant:

```yaml
- { type: "CUSTOM", customType: "lifepath:skill_level", target: "lifepath:mining", operator: ">=", value: "20" }
```

You write the kinds, one class that talks to the mod, one setting and the texts. You get this for them without more code:

| Place | What works |
| --- | --- |
| Conditions | conversations, answers, NPCs that are hidden or refuse to talk, and the StoryNPCs blocks that look at conditions, such as doors |
| Quest steps | counted once a second, or when your class reports something; shown in the tracker, the journal and the quest window |
| Rewards | of quests, as an action of an answer, and as a lesson of a trainer |
| Editors | the kind is in the lists, and its targets are chosen by name |
| Commands | `/storynpcs integrations`, `/storynpcs quest objective add <quest> mod ...`, `/storynpcs quest reward add <quest> mod ...`, `/storynpcs npc lesson add <npc> mod ...` |
| Checks | a missing `customType` is an error, an unknown one a warning |

## What always holds

- **No other mod is required.** The jar has no classes of the other mod, and nothing loads your class when the mod is missing.
- **Nothing is met without the mod.** A condition of a missing, old or switched off mod is false, also with `!=`. So a hidden NPC stays hidden, and a locked answer stays locked.
- **A quest never gets stuck on a reward.** What nobody can give is left out, and the rest is given.
- **Content is kept.** An editor shows the kind as missing and saves it unchanged.
- **An error in the other mod stays there.** It is logged once per server start, and counts as "not met". If classes or methods are missing, the integration switches itself off until the next start.

## Add a mod in six steps

The example is Lifepath. All paths are below `src/main/java/com/storynpcs/`.

**1. Get the API to compile against.** Use `compileOnly`, so that the jar stays free of it. If the mod is on a Maven that the build can reach, name it in `build.gradle`. Else put its small API jar into `libs/` and use `compileOnly files('libs/<name>.jar')`. Look at the license of the mod first: one that reserves all rights, such as that of Iron's Spells, may not be copied into this repository. The Maven of Modrinth (`maven.modrinth:<project>:<version>`) has most mods and is set up already. The API jar of Lifepath comes from `./gradlew :common:apiJar` in its repository.

**2. Name the kinds** in `integration/<Mod>Kinds.java`, without any class of the mod, because editors and checks run without it:

| Factory of `OutsideKind` | For |
| --- | --- |
| `condition(id, YES_NO or NUMBER)` | a condition only |
| `conditionAndStep(id, YES_NO or NUMBER)` | a condition, and a step that is done when the player has it or reaches the number |
| `step(id)` | a step that counts something that happens, such as a meal or a spell |
| `reward(id)` | a reward of a quest and an action of an answer, with an amount |
| `gift(id)` | the same without an amount, such as a learned spell |
| `spell(id)` | something that NPCs cast; only one mod can have it, see `Integration.Spells` |

The id starts with the mod id. It is saved in the worlds of players, so never rename it.

**3. Write `integration/<Mod>Integration.java`**, which implements `Integration`. It is the only class that may use the mod:

- `measure` answers the number, or 1 and 0 for yes and no.
- `choices` lists the targets for the editors and for tab completion.
- `name` gives the name that players know.
- `give` hands out a reward. Leave it away when there is none.
- `canGive` says whether a player can still get something from a reward. Trainers ask before they take the price.
- Call the API once in the constructor. A version that does not fit then fails there, and the log says which version is needed.

For kinds made with `step(id)`, listen to the event of the mod in the constructor and report it. The class is made only when the mod is there:

```java
CookingIntegration(Integrations hook) {
    NeoForge.EVENT_BUS.addListener((MealEatenEvent event) -> {
        if (event.getEntity() instanceof ServerPlayer player) {
            hook.count(player, CookingKinds.EAT, target -> matches(target, event.getItem()), 1);
        }
    });
}
```

`count` finds the running steps of the player and asks your test for the target of each one. It does nothing while the integration is switched off.

**4. Add one constant to `OutsideMod`**: the mod id, the name, the oldest version that works, the kinds, the setting and how the class is made. Write `hook -> new SpellsIntegration(hook)`, never `SpellsIntegration::new`: Java loads the class for the short form at once, and without the mod the game then does not start.

**5. Add the setting** `<mod>.enabled` to `config/ServerSettings.java`, its name to `en_us.json` and its row to [the list of settings](CONFIGURATION.md#all-settings). Add the mod to `META-INF/neoforge.mods.toml` as `type="optional"` and `ordering="AFTER"`, without a version range: with one, an old version of that mod would keep the game from starting.

**6. Add the texts** to `en_us.json`. `OutsideKindTest` names every one that is missing. In the keys, `:` becomes `.`:

| Key | Needed for | Example |
| --- | --- | --- |
| `gui.storynpcs.npc_form.outside.<kind>` | all | `Lifepath: level` |
| `....target` | all | `Skill` |
| `....value` | numbers and rewards | `Level` |
| `quest.storynpcs.outside.<kind>.step` | steps; `%1$s` is the target, `%2$s` the count | `Reach level %2$s in %1$s` |
| `quest.storynpcs.outside.<kind>.reward` | rewards; `%1$s` is the amount, `%2$s` the target | `+%1$s %2$s XP` |

## When NPCs use the mod

Some mods are for the hands of NPCs, not only for conditions and quests. Farmer's Delight is the example: `Kitchen` says in the words of StoryNPCs what a cook needs from a pot, `FarmersDelightIntegration` implements it and returns itself from `kitchen()`, and the job (`runtime/job/CookWork`) asks through `Integrations.inKitchen`, which answers nothing when the mod is missing, switched off or fails. So the job has no class of the mod in it, and a game test can cook in a cauldron.

Blocks that need no code, such as crops, go into a block tag with `"required": false` instead (`runtime/job/WorkBlocks`).

## Test it

- `OutsideKindTest` and the editor tests cover your kinds by themselves.
- In a game test, put a stand-in in the place of the mod: `mod.getIntegrations().replace(OutsideMod.LIFEPATH, standIn)`. `IntegrationGameTests` shows it. Use an own batch, since this changes the whole server.
- Tests with the real mod can be in the jar too, if they succeed at once without it. Put the mod into `run/mods` to run them, see `FarmersDelightGameTests`.
- Then play it on a real server with a real client, four times: with the mod, without it, switched off, and with a version that is too old.
- Write a guide for authors in `docs/creator/`, with one complete example in `docs/creator/examples/`.

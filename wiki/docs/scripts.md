---
title: Scenes, cutscenes, scripts
keywords: [camera, cutscene, JavaScript, hooks, behavior rules, timer]
---
- **One reaction**, such as doing something at low health: **Rules** in the NPC editor.
- **Several NPCs, line by line:** **Scenes** in `/storynpcs hub`. A scene can be played where you stand.
- **Anything else:** a script.

![A script makes the villagers dance around a fire](shots/12.jpg)

## Control a scene

- `/storynpcs scene list`
- `/storynpcs scene start <scene_id>`
- `/storynpcs scene cancel <scene_id>`

What a scene changes stays afterwards. Let the last step of each NPC be `RESET`, and it goes back to its place and its [routine](routines.md). `cancel` also undoes the scene.

## Make a cutscene

{{ shot("cutscene", "A cutscene in Sorrelwick.", "Two villagers on a small pier, with black bars and the line Spring. Seven years late.") }}

1. Open the scene in the hub.
2. Fly to where the camera should be and look the right way. Click **Add a shot from where I stand**. Do this for each shot. They are 4 seconds apart until you change it.
3. `/storynpcs scene camera <scene_id> test` shows the camera only to you.

Everybody within 32 blocks sees it. `/storynpcs scene camera <scene_id> set watchers STARTER` shows it only to the player who started it, `PARTY` also to their party.

To start it from an answer, let the answer run `/storynpcs scene start <scene_id> for %player%`.

- Keep the camera near the players. Beyond their view distance it shows nothing.
- Players can hold a key to skip, and nothing hurts them meanwhile. They can turn off **Cutscenes** in their settings.
- For the whole server: [scenes](settings.md#scenes).

## A first script

1. Save this in the world as `storynpcs/definitions/scripts/hello.yaml`.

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

2. Add `scripts: ["storynpcs:hello"]` to the file of the NPC.
3. Run `/storynpcs reload` and click the NPC. If it says nothing, look at `/storynpcs script list`.

Only use scripts you trust. What they may do is under [script](settings.md#script).

## Hooks

Write them in small letters. Not every hook works on every object.

{{ values("script/ScriptHook") }}

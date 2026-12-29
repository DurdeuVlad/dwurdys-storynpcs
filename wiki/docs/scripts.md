---
title: Scenes and scripts
keywords: [JavaScript, hooks, behavior rules, timer]
---
- **One reaction**, such as doing something at low health: **Rules** in the NPC editor.
- **Several NPCs, line by line:** **Scenes** in `/storynpcs hub`. A scene can be played where you stand.
- **Anything else:** a script.

![A script makes the villagers dance around a fire](shots/12.jpg)

## Control a scene

- `/storynpcs scene list`
- `/storynpcs scene start <scene_id>`
- `/storynpcs scene cancel <scene_id>`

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

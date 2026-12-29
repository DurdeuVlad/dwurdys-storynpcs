---
title: Scenes and scripts
keywords: [JavaScript, hooks, behavior rules, timer]
---
For a simple reaction use the NPC's **Rules**. Pair a trigger such as low health with an action. For a sequence involving multiple characters, open **Scenes** in the hub. Order the lines and actions, then play the scene where you stand.

![A script makes the villagers dance around a fire](shots/12.jpg)

## Control a scene

Use `/storynpcs scene list` to find the ID. Start with `/storynpcs scene start <scene_id>` and stop with `/storynpcs scene cancel <scene_id>`.

## Speak on interaction

Save this as `storynpcs/definitions/scripts/hello.yaml` in the world.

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

Add `scripts: ["storynpcs:hello"]` to the NPC definition. Run `/storynpcs reload` and click the NPC. Check `/storynpcs script list` if it stays silent. Only install scripts you trust. Review [script permissions and limits](settings.md#script).

## Hook names

Use lowercase in YAML. Available hooks depend on the object running the script.

{{ values("script/ScriptHook") }}

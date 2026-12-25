# Release notes: StoryNPCs 1.0.0

Released 2026-12-22 for Minecraft 1.21.1 and NeoForge 21.1.x. What changed is in the [changelog](../CHANGELOG.md). This page says what 1.0.0 stands for, what was measured, and what is not claimed.

## What 1.0.0 means

- The features on the [project page](../README.md) are in, playable and usable without reading code. `/storynpcs quickstart` shows them in one scene.
- No known crash, lost save or broken core feature.
- It runs on a dedicated server with several players. It was tested in a pack with 190 other mods.
- Definition files from the 0.11 betas load unchanged.

## What was checked

- Unit tests and the Python tooling tests on every change, and 29 tests in a live server world.
- Two players at once on a dedicated server: separate quest progress, shops, companions, marks and editors.
- Memory beside 190 other mods, with NPCs fighting, dying, unloading and coming back: no growth from cycle to cycle.
- Server tick time, 400 measured ticks per scenario, on a Linux machine with NeoForge 21.1.248 and no other mods. A server keeps 20 ticks per second as long as a tick stays under 50 ms.

| Scenario | NPCs | p95 | p99 | Limits (p95 / p99) | Result |
|---|---|---|---|---|---|
| Siege, all fighting | 50 | 1.0 ms | 1.4 ms | 35 / 45 ms | pass |
| Population, half near players | 500 | 4.5 ms | 5.7 ms | 35 / 45 ms | pass |
| Stress, 600 near players | 2,500 | 36.2 ms | 49.1 ms | 45 / 50 ms | pass, without margin |

The stress scenario passes narrowly. An earlier run the same day missed both limits (48.3 / 59.6 ms). Most of that time is Minecraft's own collision check between crowded entities. Do not plan a world around thousands of NPCs in one place.

The recorded runs are in `docs/parity/reports/benchmark-live-*.json`. Numbers from real servers are welcome.

## Known limits

- **Not a verified drop-in replacement for CustomNPCs.** Its behaviour was never compared side by side with the original, so rows in the parity manifest stay `UNVERIFIED_TARGET_RUNTIME` and the parity gate stays `BLOCKED`.
- **CustomNPCs import does not bring everything.** Since 1.3.0 it reads saved clones, dialogs, quests, factions, shops and bank settings, and lists what did not come over. Before 1.3.0 the command could not read CustomNPCs files at all.
- **Some text is English only**: technical status messages in the editors, and definition diagnostics.
- **Scripts and templates are written in YAML.** The Authoring Hub names the folder for each. Jobs were YAML only until 1.1.0 added them to the NPC editor.
- **Skins from web links and player names need internet access** on the player's side. Without it, NPCs show a default skin.

## Intentional differences from CustomNPCs

Recorded in the compatibility map: one authoring hub instead of 149 screen classes, a modern network protocol, the `/storynpcs` commands instead of `/noppes`, dialogue as a graph instead of option arrays, and typed hooks instead of arbitrary script source.

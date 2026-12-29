---
title: World events
keywords: [raids, caravan, event calendar, siege]
---
![A fight at the village](shots/05.jpg)

An event gives nearby players a shared goal. Open the journal to look for events. A quest giver can also check an event's state before offering a line of dialogue.

## Build a raid

1. Open `/storynpcs event new`. Choose the place and a stage with the goal `DEFEAT`. Add an enemy group using a hostile NPC definition.
2. Set rewards and decide what happens on a loss. Test first in a copy of the world.
3. Run `/storynpcs event list` to find the ID. Use `/storynpcs event start <id> here` to test at your position.
4. Run `/storynpcs event stop <id>` to stop the test. The additional words `won` and `lost` force the corresponding outcome. Test each separately.

## Choose a stage

{{ values("domain/worldevent/EventStage","Goal") }}

Use `SURVIVE` for a timed attack and `ESCORT` for a caravan. Check [enemy and event limits](settings.md#events) if a large encounter fails to start.

## Choose a trigger

{{ values("domain/worldevent/EventStart","When") }}

Check `/storynpcs event calendar` for scheduled events. For real time, compare `events.timeZone` with the time zone players expect.

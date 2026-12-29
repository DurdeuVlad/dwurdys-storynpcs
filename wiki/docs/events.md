---
title: World events
keywords: [raids, caravan, event calendar, siege]
---
![A fight at the village](shots/05.jpg)

An event gives all players nearby one goal. The journal lists the events. A conversation can depend on the state of an event.

## Build a raid

1. Run `/storynpcs event new`. Choose the place and a stage with the goal `DEFEAT`. Add a group of hostile NPCs.
2. Set the rewards and what happens on a loss.
3. `/storynpcs event list` shows the ID. `/storynpcs event start <id> here` starts it where you stand.
4. `/storynpcs event stop <id>` ends it. Add `won` or `lost` to try either end.

## Goals of a stage

{{ values("domain/worldevent/EventStage","Goal") }}

`SURVIVE` is a timed attack, `ESCORT` is a caravan. A large event that does not start may be over the [limits](settings.md#events).

## When it starts

{{ values("domain/worldevent/EventStart","When") }}

`/storynpcs event calendar` shows the planned events. Real time follows `events.timeZone`.

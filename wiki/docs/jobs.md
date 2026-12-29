---
title: Jobs and buildings
keywords: [builder, farmer, schematics, jobs, cook]
---
![A builder at work](shots/08.jpg)

Open **Role & job** in the [NPC editor](npc.md). A job is work in the world. A role is a service for visitors, such as a shop. A guard needs a faction to know whom to fight.

{{ jobs() }}

Cook needs [Farmer's Delight](install.md).

## Put a builder to work

Place a **Building Site** and choose a building. The **Building Copier** saves your own. If a building does not start, `schematic.build.maxActive` may be reached.

**Buildings in the mod:** {{ buildings() }}

## Farm work

![Farmer among wheat](shots/09.jpg)

The field must be near the farmer: `farmer.maxRadiusBlocks` is the limit. Cooks have their own limit for pots.

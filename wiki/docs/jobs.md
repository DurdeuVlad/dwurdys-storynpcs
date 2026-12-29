---
title: Jobs and buildings
keywords: [builder, farmer, schematics, jobs, cook]
---
![A builder at work](shots/08.jpg)

Open **Role & job** in the [NPC editor](npc.md). A shop is a service for a visitor. A job tells the NPC what to do in the world. Give a guard a faction before testing which enemies it fights.

## Job types

{{ jobs() }}. Cook uses [Farmer's Delight](install.md).

## Put a builder to work

Place a **Building Site**. Choose a building and check its footprint before starting. Use a builder for a staffed site. For your own design use the **Building Copier** to save a selection. Check `schematic.build.maxActive` if another build will not start.

**Bundled schematics**

{{ buildings() }}

## Farm work

![Farmer among wheat](shots/09.jpg)

Keep the field near the farmer. The server limits work distance with `farmer.maxRadiusBlocks`. A cook uses a separate radius for cooking pots.

# Reporting a problem

## Players

Two commands, no permission needed:

| Command | What it does |
|---|---|
| `/storynpcs report <what happened>` | Saves a report with mod, Minecraft and NeoForge versions, loaded content, broken definitions, your position and quest state |
| `/storynpcs feedback <text>` | Saves a one-line note |

Run the report right where the problem happened, then tell your server owner. Add a screenshot if you can.

The old spelling, `/storynpcs beta report` and `/storynpcs beta feedback`, still works.

## Server owners

Reports land in `world/storynpcs/support/reports/`, notes in `world/storynpcs/support/feedback.log`. The folder holds at most 200 reports and the log at most 1 MB, so players cannot fill the disk. Move old ones away to make room.

Open an issue at [DurdeuVlad/dwurdys-storynpcs](https://github.com/DurdeuVlad/dwurdys-storynpcs/issues) with the report file, a screenshot, and what you expected instead. For a crash, attach the crash report too. Reports contain player names and coordinates: remove them first if you want them private.

## Known limits, no need to report

- Behaviour has not been verified side by side with CustomNPCs.
- The CustomNPCs import brings over saved clones, dialogs, quests, factions and shops. NPCs that were never saved as clones, scripts, scenes, transport locations and player progress stay behind. Something missing that the import did not list is a bug: please report it with the list from `world/storynpcs/import-reports/`.
- Some technical editor messages and definition diagnostics are English only.
- With thousands of NPCs in combat at once, the server can fall below 20 ticks per second. See the numbers in the [release notes](RELEASE-NOTES.md).

Observations of real CustomNPCs behaviour are welcome: name the version, the setup and what the NPC did.

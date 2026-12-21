# StoryNPCs 0.11.0-beta.3 capture

Captured 2026-12-21 on main `20578a7` (0.11.0-beta.3), NeoForge 21.1.248, MC 1.21.1,
1920x1080, GUI scale 3, FOV 70. World "Promo": creative, peaceful, plains village at
`/tp 221 74 297` (bell), noon, daylight/weather cycles off, mob spawning off.

The scene content is in `content/` (copy into `<world>/storynpcs/definitions/` and run
`/storynpcs reload`). NPCs were placed with `/storynpcs npc spawn <id>` east of the bell.

**World shots are not in this batch.** On beta.3 every NPC renders as a default Steve
with no nameplate, title or quest mark (client never learns the definition id). They
will be retaken on the fix build that ships as 0.11.0-beta.4.

## Shots

| File | Shows | Opened with | Problems seen |
|---|---|---|---|
| sn_02_dialogue | Captain Valerie greeting, 2 options, NPC preview | right-click Valerie, empty hand | Preview is a default Steve (render bug). Big empty area right of the text; the panel is mostly empty. |
| sn_02c_dialogue_aldric | Brother Aldric, longer text, 2 options | right-click Aldric | Same Steve preview. |
| sn_03_dialogue_choice | Bounty node, option tagged `[Quest: Bounty: Forest Goblins]` | pick option 1 | Preview head follows the mouse and twists sideways. |
| sn_03b_dialogue_accepted | "Good hunting!" end node | pick the quest option | Preview model is clipped by the left/right edge of its box. No chat or toast confirms the quest started. |
| sn_04_graph_editor | captain_dialogue graph, 4 nodes, Node Inspector on `greeting` | `/storynpcs dialogue edit storynpcs:captain_dialogue`, Zoom- x2, right-drag pan, dragged `accept_bounty` out from under the inspector | Edges render as large solid green rectangles instead of lines. Edge labels are cut off and overlap ("Sounds de…", "…aThingElse."). Node headers sit under the toolbar on open. `x:`/`y:` labels overlap their fields; the `44/2000` counter overlaps the Set Entry button. A stale "Edge connection canceled" toast stays on screen. |
| sn_04c_graph_editor_raw_open | The same editor exactly as it first opens | as above, no changes | Inspector covers the 4th node; Dialogue Inspector text overlaps ("Availability…" over "none — + adds a row"). Title truncated ("(Captain Vale"). Close with moved nodes discards them without asking. |
| sn_05_quest_log | Quest Log with both quests IN_PROGRESS, one selected | `/storynpcs panel quests` | Selecting a quest shows **no objectives or progress** (the hint disappears, the pane stays empty). Raw enum `[IN_PROGRESS]` and a debug-looking `rev 2` footer. |
| sn_05b_quest_log_list | Same, nothing selected | as above | |
| sn_06_quest_editor | Bread for the Garrison: repeat DAILY, objective, 3 rewards | `/storynpcs quest gui storynpcs:bread_for_garrison` | Description field shows the end of the text, not the start. Footer hint truncated. |
| sn_06b_quest_editor_list | Quest list with filter and New | `/storynpcs quest gui` | Footer hint truncated ("new quests sta…"). |
| sn_07_factions | Faction standings: Guild/Guard NEUTRAL, Bandits HOSTILE | `/storynpcs panel factions` | Sparse; authored faction colours unused; `rev 0` footer. |
| sn_08_faction_editor | Merchants' Guild editor | `/storynpcs faction gui storynpcs:merchants_guild` | Relationships and colour from the YAML are not shown or editable. Footer hint truncated. |
| sn_09_trade | Mira's Market Stall, 6 listings with item icons | right-click Mira | Limited listings read `(0/12 left)` on a fresh stall, which looks sold out; after one purchase it reads `(1/12 left)`, so the number is "used", not "left". Column headers "Trader buys / Trader sells" are confusing (left column is what the player pays). |
| sn_09b_trade_selected | Same with the iron listing selected (after one Buy) | select row, Buy | Buy worked: 3 emeralds for 4 iron, advancement toast. |
| sn_10_bank | The Iron Vault with 3 deposited stacks | right-click Goran, Deposit held x3 | No item icons (trade screen has them). Withdraw buttons are squashed and their text clipped. |
| sn_10b_bank_empty | Empty vault, Unlock tab (16 emeralds) | right-click Goran | |
| sn_11_npc_editor | NPC Editor for Goran | wand Shift+right-click | No NPC preview; left column half empty. Skin path field shows the tail of the path. |
| sn_12_display | Display, Appearance tab | Display & Render | Mostly empty panel. |
| sn_12b_display_model | Display, Model & Body tab | Model & Body tab | Fields have **no labels** (`1`, `1`, `1`, `5`, `FFFFFF`, `humanoid`, `Model ID`); impossible to tell scale X/Y/Z, size and tint apart. |
| sn_13_rules | One rule: ON_DAMAGED if actor_is_player → send_message | Rules (0) → + Add Rule → Add & Save | Rule row is cut off mid-word. Mix of UPPER and lower case for trigger vs condition. |
| sn_13b_rules_form | The rule form before saving | + Add Rule | Shows "message text is required" in red before the user typed anything. |
| sn_14_hub | Authoring Hub, page 1/2 | `/storynpcs hub` | Fine. |
| sn_15_mail | Mailbox with one message | `/storynpcs panel mail` → Compose → Send to self | |
| sn_15b_mail_compose | Compose form filled in | Compose | Body is a single-line field. |
| sn_15c_mail_read | Message opened | select → Read | Fine. |
| sn_16_tools | Creative tab "StoryNPCs" with 9 tools | E → page 2 → StoryNPCs tab | Two tools share the same book icon. |
| sn_16b_tools_tooltip | NPC Wand tooltip | hover | Tooltip says "Right-click an NPC: edit it", but the editor opens on Shift+right-click. |
| sn_17_reload_error | Broken target `ofer` in tomas_dialogue.yaml, `/storynpcs reload` | edit YAML, reload | Every error points to `:1:1`; the hint says "formatting problem near line 1" for a semantic error; one typo gives 4 errors (dangling edge, 2 unreachable nodes, and the NPC's dialogue reported missing); the wall of red covers half the screen; path printed as `.\saves\Promo\.\storynpcs\…`. |
| sn_17b_reload_fixed | "Definitions reloaded successfully: Validation PASSED (0 diagnostics)." | restore file, reload | |

Not kept: transport, companions and achievements panels (all empty for a fresh player,
nothing to sell); quickstart (world shot, retaken on the fix build).

## Other problems found while authoring

- NPCs render as unnamed default Steves on beta.3 (no skin, nameplate, title or mark);
  the dialogue preview and editor have no preview either. Fix tracked for 0.11.0-beta.4.
- Every NPC has a white glow outline that shows through walls (`overlayGlowing` defaults
  to true), which looks like a debug view in a village.
- `docs/creator/examples/shopkeeper_quest.yaml` has an `EXPERIENCE` reward with no
  `target`, but reload rejects that (`QUEST_REWARD_TARGET_MISSING`). My content uses
  `target: "experience"` as a workaround.
- Equipment slot names are `HELMET/CHESTPLATE/LEGGINGS/BOOTS/RIGHT_HAND/LEFT_HAND`;
  `CHEST` fails with a mapping error that names no line.
- The bundled starter skins (`storynpcs:textures/entity/captain.png`, `default.png`)
  do not exist in the jar; the content here uses vanilla player skins instead.
- `/storynpcs npc delete` removes the definition but leaves the entity; it tells you to
  run `npc despawn` separately.

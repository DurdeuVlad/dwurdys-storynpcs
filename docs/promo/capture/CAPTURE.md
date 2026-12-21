# StoryNPCs 0.11.0-beta.3 capture

Captured 2026-12-21 on main `20578a7` (0.11.0-beta.3), NeoForge 21.1.248, MC 1.21.1,
1920x1080, GUI scale 3, FOV 70. World "Promo": creative, peaceful, plains village at
`/tp 221 74 297` (bell), noon, daylight/weather cycles off, mob spawning off.

The scene content is in `content/` (copy into `<world>/storynpcs/definitions/` and run
`/storynpcs reload`). NPCs were placed with `/storynpcs npc spawn <id>` east of the bell.

**World shots (sn_01, sn_20, sn_21) were taken on the fix build that ships as
0.11.0-beta.4** (branch `claude/fix-npc-render-sync`, `fad3abb` + release commit `da0c49e`).
On beta.3 every NPC renders as a default Steve with no nameplate, title or quest mark.
The GUI shots below are from beta.3; nothing in them depends on the render fix except
the NPC preview in the dialogue screens (sn_02, sn_02c, sn_03, sn_03b show Steve).

How the world shots were staged: creative, invisibility (hides the hand), a throwaway
resource pack that blanks the crosshair and hotbar (F1 would also hide nameplates), NPCs
set to `NoAI:1b` and turned with `/tp @e[tag=..] x y z facing <camera>` so they face the
camera, villagers moved out of frame. All of that was reverted afterwards (NoAI back to 0,
pack deleted, effect cleared).

## Shots

| File | Shows | Opened with | Problems seen |
|---|---|---|---|
| sn_01_hero | Six NPCs at the market square with skins, names, titles and yellow `!` quest marks | camera `/tp @s 215.2 75.9 294.4 -88 14`, NPCs at Valerie 220.3 72 294.7, Mira 221.9 71.94 291.6, Goran 223.5 71.94 296.9, Tomas 223.6 73 293.3, Elsie 225.2 73 294.4, Aldric 224.6 72 291.2 | Glow outline on every NPC. A mark tints the whole nameplate yellow, title included. Goran's plate is clipped by a torch post. Plates are long (name + title) and overlap easily in groups. |
| sn_20_valerie_closeup | Captain Valerie close-up, `! Captain Valerie [Town Guard Commander]` | `/tp @s 217.4 72.4 295.4 -103 4` | Her GUARD stance raises the shield whenever a player is near, which hides her face in most angles. |
| sn_21_dialogue_preview_fixed | Old Tomas dialogue with his real skin in the preview | right-click Tomas | The NPC nameplate is drawn inside the preview box and clipped ("mas [Wheat F"). |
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
nothing to sell), quickstart and a group-at-the-bell shot (the bell sits inside a well
structure; nothing usable).

## Other problems found while authoring

- NPCs render as unnamed default Steves on beta.3 (no skin, nameplate, title or mark);
  the dialogue preview shows Steve too. Fixed in 0.11.0-beta.4 (verified below).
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

## Render fix verification (fad3abb / 0.11.0-beta.4)

Evidence is in `verify/`.

- **Singleplayer (Promo):** every NPC shows its authored skin, name and `[title]`
  nameplate (`fix_singleplayer_nameplates.png`). Editing a title in the NPC editor and
  pressing Save updates the nameplate at once, no relog (`fix_singleplayer_live_title_edit.png`).
  The dialogue preview shows the real skin (sn_21). PASS.
- **Dedicated server:** `gradlew runServer` (flat world, offline mode), client joined
  `localhost`, Promo definitions copied to `run/world/storynpcs/definitions`, loaded with
  "Validation PASSED (0 diagnostics)". Spawned guard_captain and mira_trader. On the remote
  client both render with their skins (zuri, alex), names, titles and Valerie's `!` mark
  (`fix_dedicated_remote_client.png`). Changed Mira's title to "Spice Merchant" in the
  editor; the remote nameplate updated right after Save (`fix_dedicated_live_title_edit.png`). PASS.
- **Quest marks need `marks:` (a list).** My first content used the singular `mark:` key.
  It loads and validates without a warning but never renders, because the renderer and the
  client view only read `marks`. Content here now uses `marks:`; the singular key should
  either be migrated on load or rejected.

## Retakes on beta.4 final (5370fc6)

Taken 2026-12-21 on commit `5370fc6` (branch `claude/fix-npc-render-sync`), same world,
same staging as the earlier world shots (all reverted afterwards). These files replace the
beta.3 versions, so for them the rows in the Shots table above describe the old image:
sn_01_hero, sn_02_dialogue, sn_03_dialogue_choice, sn_04_graph_editor, sn_09_trade,
sn_10_bank, sn_17b_reload_fixed, sn_21_dialogue_preview_fixed. New: sn_22_village_wide.

| Check | Result | Evidence |
|---|---|---|
| (a) Graph editor edges are thin lines with an arrow at the target, labels fit their box, no green rectangles | PASS | `verify/beta4final_a_graph_edges.png`, sn_04 |
| (b) Fresh trade listing reads `(12/12 left)` and counts down after a Buy | PASS (iron 12/12 → 11/12) | sn_09, `verify/beta4final_b_trade_after_buy.png` |
| (c) Bank rows show item icons, Withdraw text not clipped | PASS | sn_10 |
| (d) No nameplate drawn inside the dialogue portrait | PASS | sn_21, sn_02, sn_03 |
| (e) Mark glyph yellow, name and [title] white | PASS | `verify/beta4final_e_mark_colour.png`, sn_01 |
| (f) Singular `mark: {type: 1, color: 16776960, text: "!"}` renders after reload (then restored to `marks:`) | PASS | `verify/beta4final_f_singular_mark.png` |
| (g) Wand tooltip reads "Sneak + right-click an NPC: edit it" | PASS | `verify/beta4final_g_wand_tooltip.png` |

| File | Shows | How |
|---|---|---|
| sn_01_hero | Six NPCs, white names and titles, yellow `!` on Valerie and Tomas | same camera and positions as before |
| sn_02_dialogue | Valerie greeting with her real skin | right-click Valerie, mouse parked over the portrait so she faces forward |
| sn_03_dialogue_choice | bounty_info node, option 1 tagged `[Quest: Bounty: Forest Goblins]` | option 1 |
| sn_04_graph_editor | Whole captain_dialogue graph, `greeting` selected in the Node Inspector | Zoom- x2, right-drag pan, dragged `accept_bounty` out from under the inspector |
| sn_09_trade | Fresh stall, every limited listing at full stock | right-click Mira |
| sn_10_bank | 3 stacks with icons | right-click Goran |
| sn_17b_reload_fixed | Reload success message with the skinned NPCs behind it | `/storynpcs reload` |
| sn_21_dialogue_preview_fixed | Tomas, real skin, no nameplate in the portrait | right-click Tomas |
| sn_22_village_wide | Market square from above with the houses, well and farm, six NPCs with readable plates (at full resolution) | `/tp @s 215.0 77.0 290.0 -58 17` |

Still seen on 5370fc6 (not part of this fix round):
- Graph editor: long edge labels are cut to a few letters ("Sounds ..", "Just pa..", "I'll hand..").
  The greeting↔bounty_info pair draws on one line with arrowheads at both ends and only one
  label. On open, node headers still sit under the toolbar and the Dialogue Inspector still
  covers the right-hand node; its "Availability" line overlaps "none — + adds a row". In the
  Node Inspector the `x:`/`y:` labels overlap their fields and `44/2000` overlaps Set Entry.
  An edge that enters a node from the top hides its arrowhead under the node.
- Dialogue portrait: Valerie's shield is cut by the portrait edge; the head still tracks the mouse.
- Trade column headers still read "Trader buys / Trader sells".
- Valerie's GUARD stance still raises her shield when a player is close.

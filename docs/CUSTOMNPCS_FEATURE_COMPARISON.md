# CustomNPCs ↔ StoryNPCs feature comparison

Status: active readable layer over the engineering register.
Last compiled: 2026-10-05.
Companion docs: [CUSTOMNPCS_PARITY_ISSUE_REGISTER.md](CUSTOMNPCS_PARITY_ISSUE_REGISTER.md) (canonical acceptance criteria) and [CUSTOMNPCS_PARITY_GAP_INVENTORY.md](CUSTOMNPCS_PARITY_GAP_INVENTORY.md) (evidence states). This document exists because those are engineering-parity artifacts; this is the feature-level view.

## Sources and method

- **CustomNPCs side**: the verified target surface manifest (`docs/parity/target-surface-manifest.json`, generated from `CustomNPCs-Unofficial-NeoForge-1.21.1.20251230.jar`, SHA-256 `6c28d87b…`). Counts used below are exact: 1,230 classes, 149 GUI screens, 155 packets (115 server-bound / 40 client-bound), 70 command leaves, 97 API event classes, 32 containers, 11 blocks, 7 roles, 11 jobs, 3 companion jobs, 18 persistence stores, 49 data entries (19 markov name lists + 28 builder schematics + 2 misc), 972 assets.
- **StoryNPCs side**: `src/main/java` (311 files, 104 test files), `src/main/resources`, and the open GitHub issue list (#51–#126 parity issues, plus #1–#45 historical).
- Static class/field presence is **not** proof of working runtime behavior. Statuses below reflect "what exists in code today"; certification status lives in the gap inventory.

### Status legend

| Mark | Meaning |
|---|---|
| ✅ Implemented | Runtime-wired behavior exists (entity tick, screen, packet, or command path) |
| ✅ superset | Implemented and structurally exceeds the target (e.g. directed-graph dialogue) |
| 🟡 Partial | Some runtime behavior; materially narrower than the target surface |
| 🧩 Declared | Domain types/schema/vocabulary exist; no runtime behavior wired |
| 📋 Planned | Covered by an open issue; no code yet |
| ❌ Missing | No code in `src/main` |
| 🚫 deviation | Intentional deviation, recorded in `Decision.md` ADRs |

---

## Side by side in the game (2026-12-26)

StoryNPCs 1.4.1 and CustomNPCs-Unofficial for NeoForge 1.21.1 (build 20241226) ran together on one
server with a real client. The tabs of the CustomNPCs editor, its roles and jobs, its global
screens and its blocks were opened and compared with StoryNPCs. Not opened: the companion role, the
builder job, and the transport list, which came up empty. "Setting only" marks what was seen as a
setting but not tried out. A newer build (20251230) exists and was not run.

### What CustomNPCs has and StoryNPCs lacks, most important first

1. An NPC that looks like any living mob, with the right texture picked for it, and body parts
   resized one by one. Added to StoryNPCs in 1.5.0.
2. Placeable blocks. Added after this comparison: StoryNPCs has all nine now, see
   [the guide](creator/BLOCKS.md).
3. Screens for travel places, spawners, natural spawns, scenes, recipes, linked NPCs, nearby NPCs and
   player data. StoryNPCs has YAML files or commands for them.
4. NPCs that act together: timed lines spoken by several NPCs. Scenes are there since 1.5.0.
5. A second setup of the same NPC for night (setting only).
6. NPCs that fly or swim (setting only).
7. Smaller things in roles: a price for each bank tab and larger tabs, hiring for a number of days,
   and lines for being hired and for leaving. Prices in any item, several gifts, several summons,
   mobs to choose for guards and shared shops came with 1.5.0.
8. A next quest that starts by itself, one random reward out of several, and mail as a reward.
9. Skins: CustomNPCs ships 426 entity textures, StoryNPCs 5.
10. Scripts for items and players, and an editor for scripts in the game.

### What StoryNPCs does better

- One screen per NPC with a Simple / All switch and a live preview. In CustomNPCs most settings
  are in a second window behind an Edit button.
- Seven ready starting points when an NPC is made.
- Conversations written like a script with a map and a test mode, instead of one window per dialog.
- Builders and farmers walk and do the work by hand.
- Shops with restock, use limits and faction requirements.
- Definitions are readable files that can be shipped with a world or pack.

CustomNPCs labels two of its own screens as unfinished: "Recipes(Broken)" and "Natural Spawns(WIP)".

### Bugs found in StoryNPCs, fixed after 1.4.1

- The guard job ignored slimes, magma cubes, phantoms, ghasts, shulkers and hoglins.
- A wandering NPC that fell into water stayed there: after 45 seconds it had moved less than 3 blocks.

## Part 1 — Complete CustomNPCs feature list

### A. NPC entity & presentation

| # | Feature | Evidence in target |
|---|---|---|
| A1 | NPC creation wand + main editor tabs (display/stats/AI/inventory/advanced) | `ItemNpcWand`, `GuiNPCInterface`, `GuiNpcMenu`, `GuiNpcDisplay/Stats/AI/Inv/Advanced` |
| A2 | Display: name, title, skin (texture + player-skin + URL), model picker, XYZ scale, tint, cloak, glow, boss bar, hitbox, visibility, body animation | `DataDisplay`, `GuiCreationScale`, `SubGuiNpcName`, `GuiTextureSelection` |
| A3 | Entity model variants: classic player, Alex, 64x32, golem, flying, dragon, slime, crystal, pony; chair-mount entity; fake-living entity; projectile entity | `EntityNpc*` (9 classes), `EntityChairMount`, `EntityFakeLiving`, `EntityProjectile` |
| A4 | Cosmetic parts (MPM-style): beard/ears/horns/snout/tail/wings/fin/skirt/eyes with colors and behavior | `noppes.npcs.client.parts` (12), `MpmPart*` (8), `EnumParts`, `PartBehaviorType` |
| A5 | Emote animations: aim, bow, crawl, dance, hug, no, point, wave, yes, blank | `Ani*` (10), `AnimationContainer`, `EntityAIAnimation` |
| A6 | Availability gates: NPC visible/interactable by faction standing, dialog read/unread, quest state, scoreboard value, day-time | `EnumAvailability*` (5), `SubGuiNpcAvailability*` (4) |
| A7 | Editor marks: colored marks on entities with type/color/availability | `GuiNPCMarks`, `/noppes mark/*` commands, marks domain |
| A8 | Advanced: night setup, sounds menu, dimension rules, remote editor, linked NPCs | `GuiNPCNightSetup`, `GuiNPCSoundsMenu`, `GuiNpcDimension`, `GuiNpcRemoteEditor`, `GuiNPCManageLinkedNpc` |

### B. Combat, stats & AI

| # | Feature | Evidence |
|---|---|---|
| B1 | Stats: health, health regen, combat regen, XP, respawn timer/mode, defeat mode (die/hide/flee), drops profile | `DataStats`, `SubGuiNpcRespawn` |
| B2 | Melee: strength, delay, range, knockback multiplier, on-hit potion effect | `DataMelee`, `SubGuiNpcMeleeProperties` |
| B3 | Ranged: projectile type, damage, speed, size, area, trail, delay, range, fire rate, burst count, accuracy, physics/gravity, effects, sounds | `DataRanged`, `SubGuiNpcRangeProperties`, `SubGuiNpcProjectiles` |
| B4 | Resistances: 4 channels (knockback, arrow, melee, explosion); 6 immunities (potion, fall, sunlight, fire, drowning, cobweb) | `SubGuiNpcResistanceProperties` |
| B5 | Passive combat abilities: block, pull, push, smash, snare, teleport | `noppes.npcs.ability` (11), `DataAbilities`, `EntityAIAbilities` |
| B6 | Movement AI: stand/wander/moving-path, wander radius, door open/bust, water nav, find shade, move indoors, leap, return home, look, watch-closest | `EntityAI*` (26), `EntityAIWorldLines`, `NpcGroundPathNavigator` |
| B7 | Targeting & tactics: attack-on-sight, avoid, faction/target selectors, defend owner/allies, retaliation, pounce, sprint-to-target, panic, transform | `ai.target`, `NPCAttackSelector`, `NPCInteractSelector`, `CombatHandler` |
| B8 | Inventory: 4 armor + 3 weapon slots (L/R hand + projectile), 9 visible drop slots / 21 API-addressable drop indices, drop chances, XP, loot mode | `ContainerNPCInv`, `InventoryNPC`, `DataInventory` |

### C. Roles (7)

| Role | Surface |
|---|---|
| Trader | 2-input/1-output listings, setup + trade GUIs, `ContainerNPCTrader(Setup)` |
| Banker | Up to 6 vault tabs, unlock + upgrade costs, small/large containers, `GuiNpcBankSetup`, `GuiNPCBankChest` |
| Transporter | Locations, categories, unlock, cross-dimension, `GuiNpcTransporter`, `GuiNPCManageTransporters`, `GuiTransportSelection` |
| Follower (mercenary) | Hire/setup GUIs, days + rate, follow/stay/guard, `ContainerNPCFollower*` |
| Companion | Stages, talents, stats, inventory + companion jobs: farmer, guard, trader — `GuiNpcCompanion*` (4), `ContainerNPCCompanion` |
| Postman / mailman | Deliver player mail, `RolePostman`, `GuiMailmanWrite`, mailbox blocks |
| Dialog | NPC whose interact opens a dialog, `RoleDialog`, `EntityDialogNpc` |

### D. Jobs (11)

Bard (AoE buffs), Builder (builds bundled `.schematic` files), ChunkLoader, Conversation (multi-NPC), Farmer, Follower, Guard, Healer, ItemGiver, Puppet (pose/anim control), Spawner — `noppes.npcs.roles.Job*`.

### E. Dialogue

- Dialog definitions in folders/categories; title, text, options (color, availability, sound, command effect); `GuiDialogEdit`, `GuiNPCLinesEdit/Menu`, `SubGuiNpcDialogOption(s)`, `GuiNPCManageDialogs`
- Player UI: `GuiDialogInteract`, `GuiDialogSelection`
- Commands: `/noppes dialog read|unread|show|reload`
- Quest-type: dialog objective

### F. Quests

- 5 objective types: item, kill, location, dialog, manual — `GuiNpcQuestType*`, `ContainerNpcQuestTypeItem`, `ContainerNpcQuestReward`
- 6 repeat modes; rewards (items/XP/faction/commands); categories; `GuiQuestEdit`, `GuiQuestCompletion`, `GuiNPCManageQuest`, `GuiNpcQuestReward`
- Player UI: quest log (`GuiQuestLog`, `GuiQuestSelection`, `InventoryTabQuests`)
- Commands: `/noppes quest start|stop|finish|objective|remove|reload`
- API events: `QuestEvent$QuestStart/Completed/TurnedIn`

### G. Factions

- Editor (`GuiFaction`, `GuiNPCFactionSetup`, `GuiNPCManageFactions`), default points, hostile/friendly thresholds, inter-faction relation matrix, faction colors
- Player UI: `InventoryTabFactions`, `GuiNPCFactionSelection`
- Commands: `/noppes faction … add|set|reset|drop`
- Events: `PlayerEvent$FactionUpdateEvent`, `HandlerEvent$FactionsLoadedEvent`

### H. Economy & containers

32 containers incl. trader setup, bank small/large/unlock/upgrade, companion/follower inventories, carpentry bench, mail, recipe manager, merchant-add, NPC inventory, item-giver, quest reward.

### I. Creator tools (items, 12)

`ItemNpcWand`, `ItemNpcCloner` (server clone library with tabs + grid spawn), `ItemNpcMovingPath`, `ItemMounter`, `ItemNpcScripter`, `ItemTeleporter`, `ItemNbtBook`, `ItemSoulstoneEmpty/Filled` (capture mob → `GuiNpcMobSpawner*`), `ItemScripted`, `ItemScriptedDoor`, `ItemNpcBlock`.

### J. World blocks (11)

`BlockBuilder`, `BlockCopy`, `BlockBorder`, `BlockWaypoint`, `BlockNpcRedstone`, `BlockScripted`, `BlockScriptedDoor`, `BlockNpcDoorInterface`, `BlockInterface`, `BlockMailbox`, `BlockCarpentryBench` — each with tile entities (`Tile*` ×15).

### K. World/story orchestration

- **Scenes**: record/play NPC scenes (`DataScenes`, `GuiNPCScenes`, `/noppes scene pause|reset|start|time`)
- **Linked NPCs**: `GuiNPCManageLinkedNpc`, `SPacketLinked*`, `linked_npcs` store
- **Transformations**: `DataTransform`, `EntityAITransform`
- **Timers**: `DataTimers`, `NpcEvent$TimerEvent`
- **Natural spawning**: `GuiNpcNaturalSpawns`, `SPacketNaturalSpawn*`, `spawns` store
- **Recipes & carpentry**: `GuiNpcManageRecipes`, `GuiNpcCarpentryBench`, `GuiRecipes`, `RecipeCarpentry`, `RecipesDefault`, `HandlerEvent$RecipesLoadedEvent`
- **Schematics**: `Schematic`, `SchematicWrapper`, `SpongeSchem`, 28 bundled `.schematic` files, `/noppes schema build|info|list|stop`
- **Name generation**: 19 markov name lists (`nikedemos.markovnames`, 15 classes)
- **SQL player data**: `DatabaseController`, `noppes.npcs.db` (3)

### L. Scripting

Script host with per-host editors — `GuiScript`, `GuiScriptBlock`, `GuiScriptDoor`, `GuiScriptForge`, `GuiScriptGlobal`, `GuiScriptInterface`, `GuiScriptItem`, `GuiScriptList`, `GuiScriptPlayers`; `EnumScriptType`; `scripts` store; `/noppes script reload|trigger`.

### M. Custom GUI & HUD overlays

Scripted custom GUIs — `GuiCustom`, `GuiCustomComponents`, `GuiCustomScrollingPanel`, 16 component classes (`CustomGuiButton`, `CustomGuiScroll`, `CustomGuiSlider`, `CustomGuiSlot`, `CustomGuiTextArea`, `CustomGuiTextField`, `CustomGuiTexturedRect`, `CustomGuiColoredLine`, `CustomGuiEntityDisplay`, `CustomGuiItemRenderer`, `CustomGuiAssetsSelector`, `CustomGuiButtonList`), `ContainerCustomGui`, `CustomGuiEvent` (6 events); HUD overlays (`noppes.npcs.api.overlay` ×5); `GuiPresetSave`, `GuiCreation*` model/preset screens.

### N. Administration & player data

Global main menu (`GuiNPCGlobalMainMenu`), remote editor (`GuiNpcRemoteEditor` + `SPacketRemote*`), manage player data (`GuiNpcManagePlayerData` + `SPacketPlayerData*`), achievements (`GuiAchievement`), NBT book editor (`GuiNbtBook`), config toggles (`/noppes config …`: chunkloaders, debug, font, freezenpcs, icemelts, leavesdecay, scripting, vineinflateth), `/noppes slay`, `/noppes npc create|delete|home|owner|reset|visible`.

### O. API & network

97 API event classes (Block×15, CustomGui×6, Dialog×3, Forge×3, Handler×2, Item×7, Npc×13, Player×20, Projectile×2, Quest×3, Role×9, World×1); API wrappers (~66 classes incl. GUI wrappers); `api.handler` data handlers; 155 packets; 56 mixins (incl. optional-mod integration hooks).

### P. Persistence

18 stores: banks, client_presets, clones, config, database, dialogs, factions, global_data, linked_npcs, npc_entity_and_modules, player_data, quests, recipes, schematics, scripted_item_and_blocks, scripts, spawns, transport.

---

## Part 2 — StoryNPCs status vs. the target feature list

The table below is generated by `python tools/parity/check_feature_status.py --write` from `tools/parity/feature_status_map.json` and checked in CI (`--check`); edit the map, not the table.

<!-- feature-status:begin -->
| CustomNPCs feature | StoryNPCs today | Status | Owning issue(s) |
|---|---|---|---|
| NPC creation & main editor | Seven ready starting points (villager, shopkeeper, guard and so on) and one editor with 8 sections, a live preview and a Simple / All switch. CustomNPCs has 6 tabs and opens further windows for most settings. Missing: a second setup for night, and a list of nearby NPCs on a screen | 🟡 | #58 P3-1 |
| Display (name/title/skin/scale/tint/cloak/glow/bossbar/hitbox) | NpcDisplay, DisplayProjection, StoryNpcRenderer, StoryNpcHitboxHandler; name, title, skin, size, tint, cloak, glow, boss bar, pose and parts are editable in game; hitbox state 2 has no effect | 🟡 | #58 P3-1 |
| Entity model variants (9) | An NPC looks like any living mob, other mods' included, with its size, texture, sounds, movement, breeds and colors, picked from a list with search and a preview; head, body, arms and legs of a human have sizes of their own; /storynpcs npc set variant and set mob | ✅ | #58 P3-1 |
| Cosmetic parts (MPM) | NpcCosmeticPart (9 MPM parts, type/color/behavior) + NpcPartLayer clean-room cube geometry + editor part editor + /storynpcs npc set part; PARTS_VARIANT_INCOMPATIBLE diagnostic on non-humanoid variants | ✅ | #58 P3-1 (scope confirmed) |
| Emote animations (10) | NpcEmote (10 target Ani*) + NpcEmoteState server lifecycle + 3 synced data fields + NpcEmoteAnimator pose overrides + /storynpcs npc emote; emotes are runtime-only (never YAML-authored) | ✅ | #58 P3-1 / #82 P8-6 |
| Availability gates | NpcAvailability on every NPC (hide or refuse) and the same DialogueCondition types in conversations: quest state, faction standing or points, item, permission, dialogue seen, time of day, level, scoreboard; editor section Who sees it | ✅ | #58 P3-1, #88 P10-1 |
| Marks | Bounded NpcMark catalog (type/color/text/available) with first-available-glyph nameplate projection and definition-refresh resync | ✅ | #61 P3-4 |
| Advanced (night/sounds/dimension/remote/linked) | LinkedNpcGraph consumed by LinkedNpcRuntime orchestration; NPC sounds and lines (NpcVoice) editable in game; night, dimension and remote fields authored in YAML | 🟡 | #81 P8-5, #86 P9-4 |
| Stats/defeat | Bounded NpcStats + melee/ranged/defeat blocks; DefeatResolution drives die/hide/flee with events; respawn timers; XP reward hook | ✅ | #59 P3-2, #118, #122 |
| Melee | NpcMeleeAttackGoal consumes authored delay/range/knockback/potion-effect; attributes projected server-side | ✅ | #59 P3-2 |
| Ranged/projectiles | NpcRangedAttackGoal + NpcProjectileEntity consume the full ranged block: windup, fire-rate, shotCount, accuracy, gravity, size, area damage, trail, impact sound, on-hit effects | ✅ | #59 P3-2 |
| Resistances/immunities | ADR-007 target-faithful 2.0-resistance damage scale + unclamped read passthrough + StoryNpcsRev marker; 6 immunity toggles round-trip; compat-adapter type 1/4 quirk inherited by #91 | ✅ | #59 P3-2, #122 |
| Abilities (pull/push/smash/snare/teleport/block) | All six types on NpcDefinition.abilities â€” DAMAGED/ATTACK/UPDATE triggers, bounded params, rule conditions; NpcAbilityController applies velocity/snare/teleport/block/smash via entity APIs | ✅ | #147 |
| Movement AI (wander/path/door/water/indoors/shade) | Standing, wandering, a path of waypoints, doors, shade, shelter, leaping, going home. Missing: NPCs that fly or swim, and an offset to place an NPC between blocks | 🟡 | #60 P3-3 |
| Targeting & tactics (selectors/defend/pounce/panic/transform) | Full B7 vocabulary: attack-on-sight + avoidTargets (isEligibleForAvoidance), faction/target selectors, defendOwner + defend-allies, retaliation, pounce(leapAtTarget), sprintToTarget, panicOnHurt, defeatTransformId transform-on-defeat | ✅ | #60 P3-3 |
| Inventory/equipment/drops | NpcItemStack + NpcInventory (7 slots, 21 drops, loot mode, XP range) with DataComponentPatch component application, authored projectile visual, lossless ops | ✅ | #61 P3-4 |
| Role: Trader | Two prices per offer, exact item data, faction requirements, restock and use limits, which CustomNPCs does not have. Missing: one shop shared by several NPCs under a name, and a switch to ignore damage or item data | 🟡 | #75 P7-1 |
| Role: Banker | Up to 6 tabs that a player unlocks. Tabs cost emeralds only; CustomNPCs takes any item, per tab, and can upgrade a tab | 🟡 | #76 P7-2 |
| Role: Transporter | Travel with unlock conditions, a fee and a safety check of the landing place. A place can be made in the game and stay hidden until a player finds its transporter. The fee is emeralds only | 🟡 | #72 P6-3 |
| Role: Follower | Hire, follow, stay, guard, formations and a wage. Wages are emeralds only. Missing: hiring for a number of days paid with any item, and the lines for being hired and for leaving | 🟡 | #71 P6-2, #74 P6-5 |
| Role: Companion | CompanionProfile/Stage/Talent/WagePolicy/WageLedger; wage charge via canonical op + entity tick; no inventory/stats/talent GUI | 🟡 | #74 P6-5 |
| Role: Postman/mail | Players send mail to each other through the NPC or the mail screen. Missing: items in a mail, and mail as a quest reward | 🟡 | #71 P6-2, #79 P8-3 |
| Role: Dialog | dialogueId on NpcDefinition; interact opens graph dialogue (model differs by design) | ✅ superset | #65 P5-1 |
| Jobs (11) | All 11 jobs run and are set in the editor. Thinner than CustomNPCs: the item giver gives one kind of item, the summoner calls one kind of NPC, a guard cannot choose which mobs it attacks, and Conversation only runs a script, where CustomNPCs has 14 timed lines spoken by several NPCs. Better: builders and farmers walk and work by hand | 🟡 | #73 P6-4 |
| Companion jobs (3) | No companion-job classes or runtime | 📋 | #74 P6-5 |
| Dialogue engine | Directed graph (DialogueGraph/Node/Edge), conditions, actions, sessions, validators â€” structurally stronger than target | ✅ superset | #65-67 P5-1/2/3 |
| Dialogue player UI | DialogueScreen + model, choice tokens (DialogueChoiceProtocol) | 🟡 | #66 P5-2 |
| Dialogue editor | DialogueEditorScreen â€” lines and answers written like a script, a map of the graph, Try it, undo; every field of the format | ✅ superset | #67 P5-3 |
| Dialog categories/folders | Quest.category serialized in YAML + editable in QuestEditorScreen; dialogue graphs lack a category field | 🟡 | #65 P5-1 (ADR-006 parity) |
| Quests: 5 objective types | QuestObjective 5 kinds | ✅ | #68 P5-4 |
| Quests: 6 repeat modes | Once, repeatable, daily and weekly by the real clock, reset and instant. Missing: daily and weekly by Minecraft days | 🟡 | #68 P5-4 |
| Quest dependencies/team | QuestDependencyValidator wired into the service; TeamProgression declared only (no runtime consumer) | 🟡 | #68 P5-4, #69 P5-5 |
| Quest completion/rewards | Rewards: experience, items, faction points and commands; what does not fit goes to the quest mail. Missing: one random reward out of several, mail as a reward, and a next quest that starts by itself | 🟡 | #69 P5-5 |
| Quest log / player UI | All #150 surfaces shipped: quest/faction/mail/transport/companion/hire/achievement/carpentry panels + custom-GUI renderer; server-built JSON views, session-bound commits | 🟡 | #150 |
| Faction matrix & relation model | Faction, FactionStanding, FactionDeletionPlanner, FactionRelationshipProvider, editor GUI; relation matrix incomplete | 🟡 | #70 P6-1 |
| Clone library (tabs, grid) | NpcTemplate, TemplateLibrary, /storynpcs template; no tabbed clone store or grid spawn | 🟡 | #77 P8-1 |
| Spawner blocks | SpawnerRule domain exposed via API definition domain; no spawner block runtime | 🟡 | #77 P8-1 |
| Moving-path / waypoint tool | NpcPathItem, WaypointPath (domain+ai) | 🟡 | #78 P8-2 |
| Mounter / soulstone / teleporter / remover tools | NpcMounterItem, NpcRemoverItem, NpcSoulStoneItem, NpcTeleporterItem all registered | 🟡 | #78 P8-2 |
| Scripter / NBT book tools | NbtBookItem + NbtBookService â€” op-gated allowlist entity edits (CustomName/NoGravity/Invulnerable/Silent/Glowing) via session-bound payload; scripter tool absent | 🟡 | #148 |
| Creator blocks (11) | Player Detector, Border, Quest Location, Mailbox, Carpentry Bench, Building Copier, Building Site, Scripted Block, Story Door | ✅ | #79 P8-3, #80 P8-4 |
| Scripted block/door | Look like any block or door, run up to eight scripts with hooks and actions of their own; the door can be locked with conditions | ✅ | #79 P8-3, #84 P9-2 |
| Mailbox block / carpentry bench | Both blocks; the bench has 4x4 places and a list of its recipes, and can be limited to one group | ✅ | #79 P8-3, #80 P8-4 |
| Scenes | NPCs speak, walk, look, pose, dress, follow, fight and run commands at their second; what CustomNPCs scenes do except throwing things, crying and falling dead | ✅ | #81 P8-5 |
| Linked NPCs / transformations / timers / natural spawn | All four run, from YAML files and commands. No screen for any of them (CustomNPCs marks its own natural spawns as unfinished) | 🟡 | #81 P8-5 |
| Recipes/carpentry | 3x3 and 4x4 recipes made in the game or in YAML, crafted at the Carpentry Bench, on a player screen or, for 3x3, on a normal crafting table | 🟡 | #80 P8-4 |
| Schematics (28 bundled + build commands) | Bounded reader (Sponge v1-v3 + legacy MCEdit), traversal-proof store, budgeted multi-tick build pipeline + schema commands; 28 buildings of our own at data/storynpcs/schematics/ under the names that the target uses (made by tools/buildings, datapack-overridable) | ✅ | #149 |
| Markov name generation | Clean-room seeded Markov generator + 14 versioned YAML culture dictionaries covering every target culture (aztec, saami, customnpcs_classic, roman, ancient_greek, japanese, old_norse, slavic, spanish, welsh) plus extras. Creator overrides at config/storynpcs/namegen; /storynpcs npc set name <id> random <culture>; editor 🎲 button via save-payload flag; canonical replaceNpc mutation. | ✅ | #123 |
| SQL player-data store | Recorded deviation â€” ADR-006 + PersistenceStoreCatalog entry target.persistence_stores.0012 (INTENTIONAL_DEVIATION): file-first rule, no embedded SQL | 🚫 deviation | ADR-006 (intentional deviation) |
| Scripting host | Rhino JavaScript with 15 hooks for NPCs and placed blocks, time budgets and per-script capabilities; scripts make their NPC talk, walk, attack, animate, run commands and remember data, and change their block. Scripts written for CustomNPCs run unchanged on NPCs (`docs/creator/SCRIPTING.md`). No scripts on players, items or game events, and no script editor in the game | 🟡 | #84 P9-2, #125 engine pin |
| Custom GUI authoring | CustomGuiLayout served to clients via ClientboundCustomGuiOpenPayload; CustomGuiScreen renders; action payload session-bound | 🟡 | #82 P8-6 |
| HUD overlays / model presets | OverlaySession driven by WorldLifecycleHandler session open/expire; model presets authored | 🟡 | #82 P8-6 |
| Global main menu / remote editor / player-data mgmt / achievement GUI | List, teleport, freeze, reset and player data work as commands. No screens for them | 🟡 | #86 P9-4, #88 P10-1 |
| Config toggles | RuntimeTunables wired into mod lifecycle (partial set) | 🟡 | #86 P9-4 |
| Command surface (70 leaves) | Rich /storynpcs tree; CommandParityCatalog marks nearly all target leaves UNVERIFIED | 🟡 | #85 P9-3 |
| API events (97) | 22 events in api/event/ | 🟡 | #83 P9-1 |
| Public API | StoryNpcsApi read-only facade | 🟡 | #83 P9-1 |
| Optional-mod integrations (mixins) | Recorded deviation â€” P9-5 closeout enumerates the target's 7-class Pixelmon/Cobblemon surface; StoryNPCs implements no optional-mod integration; absent-check + P9-5 tests enforce it | 🚫 deviation | #87 P9-5 (closed: documented deviation) |
| Persistence (18 stores) | DurableJsonStore, ProgressionRepository, BankRepository, TradeStateRepository, ActorStateRepository, DurableOperationJournal â€” selected stores, not the 18-store crash matrix | ✅ | #56 P2-2, #57 P2-3 |
| Simulation tiers / LOD / squad / path scheduler | sim/ package wired into entity tick (SimulationScheduler); squad + path queue declared; not certified | 🟡 | #62-64, #95, #126 |
| Canonical mutation pipeline | StoryNpcsApplicationService + typed requests/results + AuthorizationPolicy + CapabilityRegistry | ✅ | #51 P1-1, #54 P1-4 |
| CustomNPCs world/data import | Everything in world/customnpcs except linked NPCs: NPCs and placed blocks in the world, clones, schematics, dialogs, quests, factions, markets, banks with their contents, transport, recipes, scenes, scripts and player progress, with a report of what was left out | ✅ | #91 P11-1 |
| Unified authoring hub | WorldScreen lists every kind of content and opens its editor, via /storynpcs hub or the NPC wand; GuiParityCatalog maps the 149 target screens | 🟡 | #88 P10-1 |

**Status counts:** ✅ 22 · ✅ superset 3 · 🟡 35 · 📋 1 · 🚫 deviation 2 — 63 rows

<!-- feature-status:end -->

## Part 3 — StoryNPCs-only capabilities (no CustomNPCs counterpart)

| Feature | Evidence | Issue |
|---|---|---|
| Directed-graph dialogue (vs. fixed option slots) | `DialogueGraph`, graph editor | done, extends target |
| YAML-first versioned definitions + diagnostics | `YamlDefinitionLoader/Writer`, `DefinitionSchema`, `CrossReferenceValidator` | #55 P2-1 |
| Behavior-rule engine (trigger/condition/action) | `domain/rule/*`, `NpcRulesScreen`, `/storynpcs npc rule` | implemented |
| Canonical service + typed ops + capability auth | `service/` package | #51, #54 |
| AI-generated content patch plans + schema bundle | `authoring/ai/*`, `/storynpcs author validate` | #89 P10-2 |
| Durable stores + operation journal (crash recovery) | `persistence/` package | #56, #57 |
| Budgeted simulation tiers + squad coordination | `sim/` package | #62–64 |
| Deterministic parity evidence harness | `tools/parity/*`, fixture catalog | #47–50 |
| Creator docs/quickstart/migration guide | `docs/creator/*`, `/storynpcs quickstart` | #90 P10-3 |

## Part 4 — Gaps and ambiguities to resolve

Items where **no open issue clearly owns the target surface**, or ownership is ambiguous. **Update 2026-10-05:** all rows resolved — see [CUSTOMNPCS_GAP_MILESTONE_PLAN.md](CUSTOMNPCS_GAP_MILESTONE_PLAN.md) and GitHub issues created under it.

| # | Target feature | Resolution |
|---|---|---|
| 1 | **Combat abilities** (`AbilityBlock/Pull/Push/Smash/Snare/Teleport`, `DataAbilities`, `EntityAIAbilities`) | #147 (M3) |
| 2 | **Markov name generation** | **Implemented** (#123): clean-room seeded generator + 14 YAML culture dictionaries covering all 10 target cultures — no target text reused (CC BY-NC) |
| 3 | **SQL database player-data store** | **Deviation recorded** (D-A1 / ADR-006): file-based YAML/TOML for admin content; managed durable stores for concurrency-sensitive state only. No SQL |
| 4 | **28 bundled `.schematic` files** | #149: 28 buildings of our own under the same names since 1.5.0 (ADR-009); until 1.4.2 the original files |
| 5 | **NBT book item/editor** | #148 (write scope restricted per file-first rule) |
| 6 | **EntityFakeLiving, EntityChairMount** | #148 (M8) |
| 7 | **Dialog/quest folders (categories)** | **Parity** (D-A2 / ADR-006): `Quest.category` already serialized in YAML + editable in `QuestEditorScreen` — remaining gap is a `category` field on dialogue graphs under #65 P5-1 |
| 8 | **Player-facing screens** | #150 → milestone `CustomNPCs parity M12` |
| 9 | **6 animation stances + emotes + MPM parts** | Resolved: P3-1 (#58) expectation amended to name them explicitly |
| 10 | **Client presets store** (`client_presets`, `GuiPresetSave`) | Covered by #82 P8-6 expectation (named target surface) — confirmed, no change |

## Part 5 — Summary counts

| Bucket | Count |
|---|---|
| CustomNPCs feature rows (Part 1 areas) | ~95 sub-features across 16 areas |
| Part 2 rows (generated) | See the generated table footer — exact per-status counts are emitted by the checker |
| StoryNPCs-only capabilities | 9 |

**Honest headline**: StoryNPCs has complete *issue coverage* for roughly 90% of the CustomNPCs feature surface, but most of that coverage is "domain types exist, runtime not wired/certified". The genuinely unowned surfaces are small but real: combat abilities, SQL store (recorded deviation), bundled schematic content, and NBT book. Dialogue-graph categories remain scoped under #65 (quest categories are already implemented). The register's certification machinery (P0/P11) is in place; the center of gravity of remaining work is M3 (core NPC capability) and M6/M7 (roles/jobs/economy runtime).

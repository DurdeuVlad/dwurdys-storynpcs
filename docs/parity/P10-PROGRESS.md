# P10 — Authoring hub, AI patch plans, creator docs (P10-1..P10-3)

Status: `IN-REVIEW` for P10-1, P10-2, and P10-3 (local implementation only; no issue is closed by this progress note).
Evidence: `P10DomainTest` and `CreatorDocsExamplesTest` exist. The full-suite result in the prior snapshot is stale; current verification is recorded separately.

## P10-1 — Unified authoring hub (#88)

Replaced after 1.4.1: `client/gui/WorldScreen` lists the content of the world and opens an
editor for each entry (`editor/world`, `network/WorldEditor`). The headless `AuthoringHub`
model and `AuthoringHubScreen` below are gone. The rest of this section is history.

`editor/hub/AuthoringHub` is the headless model; `client/gui/AuthoringHubScreen`
is the thin rendered adapter, opened by `/storynpcs hub` (permission 2) through
`ClientboundHubOpenPayload`. The hub is a navigation shell — it mutates nothing
itself; every panel routes to the canonical server-authoritative open/save
paths the domain already owns.

- 17 typed panels cover the required domains; `coversAllDomains()` is a set
  equality check so a renamed or dropped panel fails the suite.
- Deterministic case-insensitive search, bounded pagination, wrap-around
  keyboard navigation (Up/Down/Tab/PageUp/PageDown/Enter), per-panel preview
  line, and a rendered diagnostics list (`FieldError` = schema path + message +
  repair hint) all live on the model and are JUnit-tested.
- `GuiParityCatalog` maps all 149 target GUI classes to a StoryNPCs screen,
  a hub panel, an explicit improved equivalent, a #150 player surface, or a
  COMPONENT_NA widget-internals marker — verified row-for-row against
  `target-surface-manifest.json` in `GuiParityCatalogTest`.
- `npcWorkflow()` gives the canonical single-NPC authoring sequence.
- Route strings are honest: COMMAND routes name registered literals only
  (test scans `StoryNpcsCommands` for the literal), so nothing dispatches to a
  command that does not exist.

Disclosed residuals:

- The YAML-free workflow spine is identity/display/AI/combat-scalars/
  dialogue/quest/faction (screens + commands). Equipment, inventory, job,
  script, and template enrichments are YAML-family + canonical-command
  routes — the hub names the family path instead of fabricating an editor.
- Undo/redo lives inside the routed editors (e.g. the dialogue graph editor),
  not in the hub itself — the hub's only state is navigation + diagnostics.
- Minimum-resolution behaviour is verified at the layout math level
  (9 rows at the 427x240 logical viewport = 854x480 physical @ scale 2);
  no live-Minecraft render evidence exists under the no-live-runtime
  constraint.

## P10-2 — AI-generated content / patch plans (#89)

`authoring/ai/` — the contract for assistant-generated content:

- `SchemaBundle`: versioned schema + cross-reference surface handed to the
  generator (fields, enums, families, sample values) so output is grounded in
  the real format, not hallucinated keys.
- `PatchPlan`: deterministic, idempotent operation list (`opId`,
  `baseRevision`, path + value), dry-runable with zero writes.
- `PatchPlanValidator`: allowlisted operation paths only, source-location
  references on every diagnostic (`PATCH_*` codes), dependency analysis
  (creates-before-references, cycles rejected), permission-context checks.
- `author validate` = write-free dry-run; `author apply` runs the dry-run first, then applies deduplicated ops in deterministic order through the canonical boundary via `PatchPlanApplier` — per-definition expected-revision checks, capability names (`family.mutate|edit|delete`), fresh request ids, and the command actor's proven permission level.
- A failing op rolls back every op the plan already applied (pre-apply snapshots restored through the same canonical ops, reverse order); a rollback that itself fails reports `ROLLBACK_INCOMPLETE`. `create` requires absent targets (canonical exists-check), `update`/`set` require present targets, `delete` of absent is an idempotent no-op, and duplicate ops collapse on idempotency keys.
- `set` resolves logical bundle fields to scalar-leaf JSON paths per family (e.g. npc `name` → `display.name`); a field with no scalar path fails `PATCH_APPLY_FIELD` rather than writing a silently-ignored key. Whole-definition changes go through `update`.
- Apply scope is the definition spine — npc, dialogue, quest, faction. Other bundle families reject at apply with `PATCH_APPLY_SCOPE` (dry-run still validates their schema); payloads may be JSON or YAML text and normalize to canonical family JSON.
- Unsupported fields are explicit diagnostics, never silently dropped.

## P10-3 — Creator docs, examples, migration guidance (#90)

`docs/creator/`:

- `QUICKSTART.md` — 5-step walkthrough building a multi-role NPC (guard +
  trader) from YAML only.
- `MIGRATION_GUIDE.md` — accepted inputs, explicit unsupported fields, repeat
  modes, and the diagnostic codes a migrator will hit.
- `examples/` — `guard_npc.yaml`, `merchant_guard.yaml`,
  `guard_dialogue.yaml`, `shopkeeper_quest.yaml`.

`CreatorDocsExamplesTest` is intended to parse the shipped examples through the production `YamlDefinitionLoader` and validate the guard dialogue. These docs do not certify target-runtime parity; that remains blocked by the no-live-Minecraft constraint.

## Known residuals

- Hub/AI/docs are contracts + headless models; the rendered NeoForge screen
  layer is intentionally thin and not covered by GUI-rendering tests (no live
  MC testing permitted).
- CustomNPCs `.dat` import remains #91 scope (P11-1), flagged in the migration
  guide.

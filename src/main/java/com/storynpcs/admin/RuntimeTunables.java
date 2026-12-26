package com.storynpcs.admin;

import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueChoiceProtocol;
import com.storynpcs.script.ScriptScheduler;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded live runtime configuration (P9-4). This is the production consumer
 * of {@link ConfigTransaction}: every tunable change stages through the
 * transaction's validate → commit-or-rollback path under this store's lock,
 * so a multi-key update is atomic and a failed validation or stale revision
 * leaves the live map untouched.
 *
 * <p>Consumers resolve values per call, so a committed change takes effect on
 * the next use — dialogue token issuance, script dispatch budgets. Keys absent
 * from {@link #KEYS} are rejected by {@link #validate}.</p>
 */
public final class RuntimeTunables implements RuntimeTunablesView {

    /** Descriptor for one tunable: parse bound + default. */
    private record Tunable(long min, long max, long defaultValue) {}

    public static final String DIALOGUE_TOKEN_EXPIRY_TICKS = "dialogue.token.expiry.ticks";
    public static final String DIALOGUE_TOKEN_MAX_PENDING = "dialogue.token.max.pending";
    public static final String SCRIPT_TICK_AGGREGATE_NANOS = "script.tick.aggregate.nanos";
    public static final String SCRIPT_TICK_HOOK_NANOS = "script.hook.tick.nanos";
    public static final String SCRIPT_STANDARD_HOOK_NANOS = "script.hook.standard.nanos";
    public static final String SCHEMATIC_BUILD_BLOCKS_PER_TICK = "schematic.build.blocks_per_tick";

    /** The quest guide and the journal; 1 is on and 0 is off, except for the range in blocks. */
    public static final String GUIDE_ENABLED = "guide.enabled";
    public static final String GUIDE_ARROWS = "guide.arrows";
    public static final String GUIDE_SUGGEST_RANGE = "guide.suggest.range";
    public static final String GUIDE_JOURNAL_QUESTS = "guide.journal.quests";
    public static final String GUIDE_JOURNAL_BOSSES = "guide.journal.bosses";
    public static final String GUIDE_JOURNAL_PLACES = "guide.journal.places";
    /** How many earlier versions of each content file there are to go back to; 0 keeps none. */
    public static final String HISTORY_VERSIONS = "history.versions";
    /** 1: players can make parties and share quests; 0: nobody can, also not with FTB Teams. */
    public static final String PARTY_ENABLED = "party.enabled";
    /** Members this near, in blocks, share kills, visits and talks. */
    public static final String PARTY_RANGE = "party.range";
    public static final String PARTY_MAX_MEMBERS = "party.max.members";
    /** Who gets the drops of NPCs that do not say so: 0 anyone, 1 last hit, 2 party, 3 fighters. */
    public static final String LOOT_DEFAULT_RULE = "loot.default.rule";
    /** For how long somebody who hit or healed counts as a fighter. */
    public static final String LOOT_FIGHTER_SECONDS = "loot.fighter.seconds";
    /** Farther from the body than this, in blocks, players find their own drops at their feet. */
    public static final String LOOT_WALK_BLOCKS = "loot.walk.blocks";

    // P4-1 (#62): simulation-tier distance bands and per-tier capability
    // budgets — the "per-tier budgets are configurable" contract. Band keys
    // are block distances; budget keys are tick periods (-1 disables, the
    // same contract as TierBudgets.Budget).
    public static final String SIM_BAND_ACTIVE = "sim.band.active";
    public static final String SIM_BAND_NEARBY = "sim.band.nearby";
    public static final String SIM_BAND_DISTANT = "sim.band.distant";
    public static final String SIM_BAND_DORMANT = "sim.band.dormant";
    private static final String[] SIM_TIERS = {"active", "nearby", "distant", "dormant", "unloaded"};
    private static final String[] SIM_CAPABILITIES = {"sensing", "pathing", "animation", "combat", "persistence"};
    /** {@code sim.budget.<tier>.<capability>} — tick period, -1 disables. */
    public static String simBudgetKey(String tier, String capability) {
        return "sim.budget." + tier + "." + capability;
    }

    private static final Map<String, Tunable> KEYS;
    static {
        Map<String, Tunable> keys = new LinkedHashMap<>();
        keys.put(DIALOGUE_TOKEN_EXPIRY_TICKS,
                new Tunable(20L, 72_000L, DialogueChoiceProtocol.DEFAULT_EXPIRY_TICKS));
        keys.put(DIALOGUE_TOKEN_MAX_PENDING,
                new Tunable(16L, 65_536L, DialogueChoiceProtocol.DEFAULT_MAX_PENDING));
        keys.put(SCRIPT_TICK_AGGREGATE_NANOS,
                new Tunable(500_000L, 100_000_000L, ScriptScheduler.TICK_AGGREGATE_NANOS));
        keys.put(SCRIPT_TICK_HOOK_NANOS,
                new Tunable(100_000L, 50_000_000L, ScriptScheduler.TICK_HOOK_NANOS));
        keys.put(SCRIPT_STANDARD_HOOK_NANOS,
                new Tunable(100_000L, 50_000_000L, ScriptScheduler.STANDARD_HOOK_NANOS));
        keys.put(SCHEMATIC_BUILD_BLOCKS_PER_TICK, new Tunable(16L, 65_536L, 512L));
        for (String toggle : new String[]{GUIDE_ENABLED, GUIDE_ARROWS, GUIDE_JOURNAL_QUESTS,
                GUIDE_JOURNAL_BOSSES, GUIDE_JOURNAL_PLACES}) {
            keys.put(toggle, new Tunable(0L, 1L, 1L));
        }
        keys.put(GUIDE_SUGGEST_RANGE, new Tunable(0L, 1_024L, 96L));
        keys.put(HISTORY_VERSIONS, new Tunable(0L, 500L, com.storynpcs.history.FileHistory.KEEP));
        keys.put(PARTY_ENABLED, new Tunable(0L, 1L, 1L));
        keys.put(PARTY_RANGE, new Tunable(8L, 512L, 64L));
        keys.put(PARTY_MAX_MEMBERS, new Tunable(2L, 40L, 8L));
        keys.put(LOOT_DEFAULT_RULE, new Tunable(0L, 3L, 0L));
        keys.put(LOOT_FIGHTER_SECONDS, new Tunable(10L, 3_600L, 300L));
        keys.put(LOOT_WALK_BLOCKS, new Tunable(0L, 64L, 16L));
        keys.put(SIM_BAND_ACTIVE, new Tunable(1L, 4_096L, 64L));
        keys.put(SIM_BAND_NEARBY, new Tunable(1L, 4_096L, 128L));
        keys.put(SIM_BAND_DISTANT, new Tunable(1L, 4_096L, 256L));
        keys.put(SIM_BAND_DORMANT, new Tunable(1L, 4_096L, 512L));
        var defaults = com.storynpcs.sim.TierBudgets.defaults();
        for (String tier : SIM_TIERS) {
            var budget = defaults.forTier(
                    com.storynpcs.sim.SimulationTier.valueOf(tier.toUpperCase(java.util.Locale.ROOT)));
            for (String cap : SIM_CAPABILITIES) {
                long period = switch (cap) {
                    case "sensing" -> budget.sensingTicks();
                    case "pathing" -> budget.pathingTicks();
                    case "animation" -> budget.animationTicks();
                    case "combat" -> budget.combatEvalTicks();
                    default -> budget.persistenceTicks();
                };
                keys.put(simBudgetKey(tier, cap), new Tunable(-1L, 72_000L, period));
            }
        }
        KEYS = Map.copyOf(keys);
    }

    private final Map<String, String> live = new LinkedHashMap<>();
    private final RuntimeTunablesView readOnlyView = new RuntimeTunablesView() {
        @Override
        public Map<String, String> snapshot() {
            return RuntimeTunables.this.snapshot();
        }

        @Override
        public long revision() {
            return RuntimeTunables.this.revision();
        }

        @Override
        public long longValue(String key) {
            return RuntimeTunables.this.longValue(key);
        }
    };
    private long revision;

    public RuntimeTunables() {
        resetToDefaults();
    }

    /** Back to shipped defaults: each world restores its own saved values on open. */
    public synchronized void resetToDefaults() {
        live.clear();
        revision = 0;
        for (var entry : KEYS.entrySet()) {
            live.put(entry.getKey(), Long.toString(entry.getValue().defaultValue()));
        }
    }

    public RuntimeTunablesView readOnlyView() {
        return readOnlyView;
    }

    /** Immutable view of every live tunable. */
    public synchronized Map<String, String> snapshot() {
        return Map.copyOf(live);
    }

    /** Current durable-style revision — bumped once per committed transaction. */
    public synchronized long revision() {
        return revision;
    }

    /** The validation contract applied inside {@link ConfigTransaction#commit}. */
    public static ValidationResult validate(Map<String, String> candidate) {
        ValidationResult result = ValidationResult.valid();
        for (var entry : candidate.entrySet()) {
            Tunable bound = KEYS.get(entry.getKey());
            if (bound == null) {
                result.addError("UNKNOWN_TUNABLE",
                        "Unknown runtime tunable: " + entry.getKey());
                continue;
            }
            long value;
            try {
                value = Long.parseLong(entry.getValue() == null ? "" : entry.getValue().trim());
            } catch (NumberFormatException malformed) {
                result.addError("INVALID_TUNABLE_VALUE",
                        "Tunable " + entry.getKey() + " must be an integer, got '" + entry.getValue() + "'");
                continue;
            }
            if (value < bound.min() || value > bound.max()) {
                result.addError("TUNABLE_OUT_OF_RANGE",
                        "Tunable " + entry.getKey() + " must be in [" + bound.min() + "," + bound.max()
                                + "], got " + value);
            }
        }
        // Cross-key contract (P4-1): the tier bands must stay non-decreasing
        // or SimulationTierPolicy's invariant breaks. The merged candidate
        // always carries every band key, so this check runs on every commit.
        if (!result.hasErrors()) {
            long active = parse(candidate, SIM_BAND_ACTIVE);
            long nearby = parse(candidate, SIM_BAND_NEARBY);
            long distant = parse(candidate, SIM_BAND_DISTANT);
            long dormant = parse(candidate, SIM_BAND_DORMANT);
            if (active <= 0 || nearby < active || distant < nearby || dormant < distant) {
                result.addError("SIM_BANDS_NOT_ORDERED",
                        "sim.band.* must satisfy 0 < active <= nearby <= distant <= dormant"
                                + " (got " + active + "," + nearby + "," + distant + "," + dormant + ")");
            }
        }
        return result;
    }

    private static long parse(Map<String, String> candidate, String key) {
        try {
            return Long.parseLong(candidate.getOrDefault(key, "0").trim());
        } catch (NumberFormatException malformed) {
            return Long.MIN_VALUE;
        }
    }

    /**
     * Stage + commit a change set through {@link ConfigTransaction} under this
     * store's lock — the committed map swaps in only after the transaction
     * reports success, so readers never observe a partially applied update.
     */
    public synchronized ConfigTransaction.CommitOutcome applyChanges(
            Map<String, String> changes, long expectedRevision) {
        var transaction = new ConfigTransaction(live, revision, RuntimeTunables::validate);
        transaction.stage(changes == null ? Map.of() : changes);
        ConfigTransaction.CommitOutcome outcome = transaction.commit(expectedRevision);
        if (outcome.committed()) {
            live.clear();
            live.putAll(transaction.current());
            revision = transaction.revision();
        }
        return outcome;
    }

    /**
     * Durable restore (P9-4): swap in a persisted map + revision, but only
     * after the same validation a committed transaction runs. A corrupt or
     * hand-edited record fails validation and returns a diagnostic — the live
     * map keeps its defaults, so startup never poisons state.
     */
    public synchronized ValidationResult restore(
            Map<String, String> persisted, long persistedRevision) {
        if (persistedRevision < 0 || persisted == null) {
            ValidationResult rejected = ValidationResult.valid();
            rejected.addError("INVALID_PERSISTED_TUNABLES",
                    "Persisted tunable record is malformed or negatively revised");
            return rejected;
        }
        // Restore applies the persisted keys over defaults — a record written
        // before a key existed keeps the new key's default, and keys the
        // current build no longer knows (version skew) are dropped rather
        // than rejecting the whole record.
        var candidate = new LinkedHashMap<>(live);
        for (var entry : persisted.entrySet()) {
            if (KEYS.containsKey(entry.getKey())) {
                candidate.put(entry.getKey(), entry.getValue());
            }
        }
        ValidationResult result = validate(candidate);
        if (result.hasErrors()) {
            return result;
        }
        live.clear();
        live.putAll(candidate);
        revision = persistedRevision;
        return result;
    }

    /**
     * Typed live read used by consumers: resolves the current value each call
     * and falls back to the key default if the stored text cannot parse —
     * validated commits keep values in range, the fallback is a belt for
     * hand-edited or legacy state.
     */
    public long longValue(String key) {
        Tunable bound = KEYS.get(key);
        long fallback = bound != null ? bound.defaultValue() : 0L;
        String raw;
        synchronized (this) {
            raw = live.get(key);
        }
        if (raw == null) return fallback;
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException malformed) {
            return fallback;
        }
    }
}

package com.storynpcs.script;

import com.storynpcs.config.ServerSettings;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Bounded script scheduler (P9-2). Per-tick aggregate budget caps total script
 * time; a script that exceeds its budget repeatedly is quarantined — stopped
 * and observable, never crashing the server.
 */
public final class ScriptScheduler {

    /** Aggregate script budget per server tick: 4 ms. */
    public static final long TICK_AGGREGATE_NANOS = 4_000_000L;
    /** TICK hooks get 1 ms each, other hooks 5 ms. */
    public static final long TICK_HOOK_NANOS = 1_000_000L;
    public static final long STANDARD_HOOK_NANOS = 5_000_000L;
    public static final int MAX_REGISTERED_SCRIPTS = 4_096;

    /** {@link DispatchOutcome.OverBudget} metric of a hook that finished, but too late. */
    public static final String ELAPSED_METRIC = "elapsed_nanos";

    /**
     * Runs after registration in which finishing late is not a failure. After a
     * server start Java still loads and optimizes the code a script uses: a first
     * run takes 25 to 35 ms on one slow core, the next two may be late as well,
     * later ones take 0.3 ms. Without this, a good tick script was quarantined in
     * its first three ticks. All other limits hold from the first run on.
     */
    public static final int WARM_UP_RUNS = 10;

    public enum Status { ACTIVE, QUARANTINED }

    public record ScriptHandle(UUID scriptId, UUID actorId, Status status, int consecutiveFailures,
                               int warmUpRunsLeft) {}

    public sealed interface DispatchOutcome {
        record Completed() implements DispatchOutcome {}
        record Skipped(String reason) implements DispatchOutcome {}
        record OverBudget(String metric) implements DispatchOutcome {}
        /** Not run yet: this tick's window is spent, so it waits for the next tick. */
        record Deferred() implements DispatchOutcome {}
    }

    private final Map<UUID, ScriptHandle> scripts = new LinkedHashMap<>();
    private final com.storynpcs.admin.RuntimeTunablesView tunables; // nullable — live budget source
    private final java.util.function.LongSupplier clock;
    private long tickNanosUsed;
    /** Time spent in {@link #outsideBudget} so far. */
    private long outsideNanos;

    public ScriptScheduler() {
        this(null);
    }

    /** Live-budget scheduler: budget constants resolve per dispatch. */
    public ScriptScheduler(com.storynpcs.admin.RuntimeTunablesView tunables) {
        this(tunables, System::nanoTime);
    }

    /** With a clock of its own, so tests of the time limits do not depend on the machine. */
    public ScriptScheduler(com.storynpcs.admin.RuntimeTunablesView tunables,
                           java.util.function.LongSupplier nanoClock) {
        this.tunables = tunables;
        this.clock = java.util.Objects.requireNonNull(nanoClock, "nanoClock");
    }

    private long tickAggregateNanos() {
        return tunables != null
                ? tunables.longValue(com.storynpcs.admin.RuntimeTunables.SCRIPT_TICK_AGGREGATE_NANOS)
                : TICK_AGGREGATE_NANOS;
    }

    private long tickHookNanos() {
        return tunables != null
                ? tunables.longValue(com.storynpcs.admin.RuntimeTunables.SCRIPT_TICK_HOOK_NANOS)
                : TICK_HOOK_NANOS;
    }

    private long standardHookNanos() {
        return tunables != null
                ? tunables.longValue(com.storynpcs.admin.RuntimeTunables.SCRIPT_STANDARD_HOOK_NANOS)
                : STANDARD_HOOK_NANOS;
    }

    public boolean register(UUID scriptId, UUID actorId) {
        java.util.Objects.requireNonNull(scriptId, "scriptId");
        java.util.Objects.requireNonNull(actorId, "actorId");
        if (!scripts.containsKey(scriptId) && scripts.size() >= MAX_REGISTERED_SCRIPTS) {
            return false;
        }
        scripts.put(scriptId, new ScriptHandle(scriptId, actorId, Status.ACTIVE, 0, WARM_UP_RUNS));
        return true;
    }

    public boolean unregister(UUID scriptId) {
        return scripts.remove(scriptId) != null;
    }

    /** Begin a server-tick window — resets the aggregate budget. */
    public void beginTick() {
        tickNanosUsed = 0;
    }

    /** Whether this tick's aggregate budget is used up, so that no hook can start. */
    public boolean tickWindowSpent() {
        return tickNanosUsed >= tickAggregateNanos();
    }

    /**
     * Dispatch a hook with budget accounting. {@code runner} performs the actual
     * work inside a {@link ScriptBudget.Meter}; failures increment the script's
     * failure count and quarantine it after repeated over-budget runs.
     *
     * <p>The wall-clock elapsed time is measured around the dispatch: a hook
     * that never touches the meter still counts against its budget, so a
     * callback that blocks past its allocation is charged a failure and can be
     * quarantined — enforcement does not rely on callback cooperation.</p>
     */
    public DispatchOutcome dispatch(UUID scriptId, ScriptHook hook, Runnable runner) {
        if (isActive(scriptId) && tickWindowSpent()) {
            return new DispatchOutcome.Skipped("aggregate tick budget exhausted");
        }
        return run(scriptId, hook, runner, true);
    }

    /**
     * Dispatch while scripts load. The limits of the hook itself apply, but the
     * run neither needs nor uses the tick window: a load is not part of a tick,
     * and one slow script must not cost the scripts after it their {@code init}.
     */
    public DispatchOutcome dispatchAtLoad(UUID scriptId, ScriptHook hook, Runnable runner) {
        return run(scriptId, hook, runner, false);
    }

    /** Whether the script is registered and not quarantined. */
    public boolean isActive(UUID scriptId) {
        ScriptHandle handle = scripts.get(scriptId);
        return handle != null && handle.status() == Status.ACTIVE;
    }

    private DispatchOutcome run(UUID scriptId, ScriptHook hook, Runnable runner, boolean inTick) {
        ScriptHandle handle = scripts.get(scriptId);
        if (handle == null) {
            return new DispatchOutcome.Skipped("unknown script");
        }
        if (handle.status() == Status.QUARANTINED) {
            return new DispatchOutcome.Skipped("quarantined");
        }
        long hookBudget = hook.budgetClass() == ScriptHook.BudgetClass.TICK
                ? tickHookNanos() : standardHookNanos();
        // Time outside the budget is taken off by starting that much later.
        long startedNanos = clock.getAsLong() - outsideNanos;
        try {
            runner.run();
        } catch (ScriptBudget.BudgetExceeded over) {
            chargeActual(startedNanos, hookBudget, inTick);
            return recordBudgetFailure(scriptId, handle, over.metric());
        } catch (RuntimeException failure) {
            chargeActual(startedNanos, hookBudget, inTick);
            return recordRuntimeFailure(scriptId, handle, "script threw: " + failure.getMessage());
        } catch (OutOfMemoryError | StackOverflowError exhausted) {
            // A single interpreter step can grow the heap faster than the
            // instruction observer fires (e.g. string doubling), so raw JS
            // allocation cannot be hard-bounded. Catching VM exhaustion at
            // this boundary unwinds the dispatch frame — the script's garbage
            // becomes reclaimable — and routes through the failure/quarantine
            // path instead of crashing the server tick. Other Errors are real
            // bugs and still propagate.
            chargeActual(startedNanos, hookBudget, inTick);
            return recordRuntimeFailure(scriptId, handle,
                    "script exhausted vm: " + exhausted.getClass().getSimpleName());
        }
        long elapsedNanos = chargeActual(startedNanos, hookBudget, inTick);
        if (elapsedNanos > hookBudget) {
            // Wall-clock enforcement: the callback completed but consumed
            // more real time than its class allows — a budget failure even
            // though the body finished.
            if (handle.warmUpRunsLeft() > 0) {
                scripts.put(scriptId, new ScriptHandle(scriptId, handle.actorId(), Status.ACTIVE,
                        handle.consecutiveFailures(), nextWarmUp(handle)));
                return new DispatchOutcome.OverBudget(ELAPSED_METRIC);
            }
            return recordBudgetFailure(scriptId, handle, ELAPSED_METRIC);
        }
        scripts.put(scriptId, new ScriptHandle(scriptId, handle.actorId(), Status.ACTIVE, 0,
                nextWarmUp(handle)));
        return new DispatchOutcome.Completed();
    }

    /**
     * Charges the dispatch's actual wall-clock cost against the per-tick
     * aggregate — a hook that finishes in 20 µs spends 20 µs of the window,
     * not its full budget ceiling. Charging actuals (capped at the hook
     * budget) keeps many fast dispatches inside one tick.
     */
    private long chargeActual(long startedNanos, long hookBudget, boolean inTick) {
        long elapsedNanos = clock.getAsLong() - outsideNanos - startedNanos;
        if (inTick) {
            tickNanosUsed += Math.min(elapsedNanos, hookBudget);
        }
        return elapsedNanos;
    }

    /**
     * Does something for a script that is not the script's own work: a command
     * takes as long as it takes, and must not get the script stopped as too slow.
     */
    public <T> T outsideBudget(java.util.function.Supplier<T> work) {
        long outsideBefore = outsideNanos;
        long startedNanos = clock.getAsLong();
        try {
            return work.get();
        } finally {
            outsideNanos = outsideBefore + (clock.getAsLong() - startedNanos);
        }
    }

    private static int nextWarmUp(ScriptHandle handle) {
        return Math.max(0, handle.warmUpRunsLeft() - 1);
    }

    private DispatchOutcome recordRuntimeFailure(UUID scriptId, ScriptHandle handle, String reason) {
        int failures = handle.consecutiveFailures() + 1;
        Status next = failures >= ServerSettings.SCRIPT_STOP_AFTER_FAILURES.get() ? Status.QUARANTINED : Status.ACTIVE;
        scripts.put(scriptId, new ScriptHandle(scriptId, handle.actorId(), next, failures,
                nextWarmUp(handle)));
        return new DispatchOutcome.Skipped(reason);
    }

    private DispatchOutcome recordBudgetFailure(UUID scriptId, ScriptHandle handle, String metric) {
        int failures = handle.consecutiveFailures() + 1;
        Status next = failures >= ServerSettings.SCRIPT_STOP_AFTER_FAILURES.get() ? Status.QUARANTINED : Status.ACTIVE;
        scripts.put(scriptId, new ScriptHandle(scriptId, handle.actorId(), next, failures,
                nextWarmUp(handle)));
        return new DispatchOutcome.OverBudget(metric);
    }

    public ScriptHandle handleOf(UUID scriptId) {
        return scripts.get(scriptId);
    }

    public long tickNanosUsed() {
        return tickNanosUsed;
    }

    public boolean unquarantine(UUID scriptId) {
        ScriptHandle h = scripts.get(scriptId);
        if (h == null || h.status() != Status.QUARANTINED) {
            return false;
        }
        scripts.put(scriptId, new ScriptHandle(scriptId, h.actorId(), Status.ACTIVE, 0, h.warmUpRunsLeft()));
        return true;
    }
}

package com.storynpcs.script;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.script.ScriptDefinition;
import com.storynpcs.script.api.ScriptContext;
import com.storynpcs.script.api.ScriptHostApi;
import com.storynpcs.script.ScriptBudget.Meter;
import com.storynpcs.script.ScriptScheduler.DispatchOutcome;
import com.storynpcs.script.ScriptScheduler.ScriptHandle;
import com.storynpcs.service.StoryNpcsApplicationService;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The script runtime (P9-2 / #84): owns registered {@link ScriptDefinition}s,
 * dispatches hooks through the {@link ScriptScheduler}'s budgeted windows,
 * and feeds named timers. Every hook invocation gets a fresh
 * {@link Meter} sized by its hook class, a fresh {@link ScriptHostApi} bound
 * to the dispatch {@link ScriptContext}, and the definition's authored
 * grants — never the script's own claims.
 *
 * <p>Registration compiles the script and fires {@link ScriptHook#INIT}
 * under a standard-budget dispatch, so a broken source fails into the
 * scheduler's failure/quarantine path rather than the loader's.</p>
 */
public final class ScriptRuntime implements ScriptHostApi.TimerSink, ScriptHostApi.LogSink {

    /** Named timers one script may have running for each of its NPCs. */
    public static final int MAX_TIMERS_PER_NPC = 8;
    /** Named timers of one script together, timers are a resource like any other. */
    public static final int MAX_TIMERS_PER_SCRIPT = 1_024;
    /** Different hints kept to say each one only once. */
    private static final int MAX_HINTS = 256;
    /** Hook runs that may wait for a later tick; what comes on top is dropped and logged. */
    public static final int MAX_DEFERRED = 1_024;

    /** A hook that found the tick window spent. The context holds only plain strings. */
    private record DeferredDispatch(String scriptId, ScriptHook hook, ScriptContext context) {}

    /** @param owner the NPC or block it belongs to, or null */
    private record TimerKey(String owner, String name) {}

    private record Timer(long due, ScriptContext context) {}

    private final StoryNpcsApplicationService service;
    private final ScriptScheduler scheduler;
    private final ScriptHost host;
    private final ScriptHostApi.NpcSink npcs;
    private final Consumer<String> logOutput;
    private final java.util.Set<String> hinted = new java.util.HashSet<>();
    /** scriptId (namespaced) → live definition; replaced wholesale on reload. */
    private final Map<String, ScriptDefinition> registered = new LinkedHashMap<>();
    /** scriptId → timers. Timers are in-memory dispatch state. */
    private final Map<String, Map<TimerKey, Timer>> timers = new ConcurrentHashMap<>();
    /** Hooks waiting for a tick with time left, oldest first. */
    private final Deque<DeferredDispatch> deferred = new ArrayDeque<>();
    private boolean overflowLogged;
    /** What the server allowed when scripts were last loaded. */
    private boolean enabled = true;
    private long nowTick;
    /** Whether a script is running; what it sets off must wait until it is done. */
    private boolean running;

    public ScriptRuntime(StoryNpcsApplicationService service, ScriptScheduler scheduler,
                         ScriptHostApi.NpcSink npcs, Consumer<String> logOutput) {
        this(service, scheduler, new ScriptHost(), npcs, logOutput);
    }

    /** Injectable host seam — tests can substitute an instrumented sandbox. */
    public ScriptRuntime(StoryNpcsApplicationService service, ScriptScheduler scheduler,
                         ScriptHost host, ScriptHostApi.NpcSink npcs, Consumer<String> logOutput) {
        this.service = Objects.requireNonNull(service, "service");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.host = Objects.requireNonNull(host, "host");
        this.npcs = Objects.requireNonNull(npcs, "npcs");
        this.logOutput = Objects.requireNonNull(logOutput, "logOutput");
    }

    /**
     * Registers a definition: compiles it and fires {@code init} under a
     * standard-budget dispatch. Disabled definitions are retained in the
     * registry but never registered — the loader is the gate.
     */
    public synchronized boolean register(ScriptDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        String scriptId = definition.getId().toString();
        if (!ServerSettings.SCRIPT_ENABLED.get()) {
            return false;
        }
        if (registered.containsKey(scriptId)) {
            return false;
        }
        UUID uuid = ScriptHostApi.actorUuidFor(scriptId);
        if (!scheduler.register(uuid, uuid)) {
            return false;
        }
        registered.put(scriptId, definition);
        // Absorb engine/compile cost at registration (load-time), not in the
        // first dispatched hook's wall-clock window.
        host.precompile(definition);
        if (definition.isEnabled() && definition.getHooks().contains(ScriptHook.INIT.jsName())) {
            // One run cannot reach the failure count that stops a script.
            scheduler.dispatchAtLoad(uuid, ScriptHook.INIT, body(definition, ScriptHook.INIT,
                    entityContext(ScriptHook.INIT, null, null, null)));
        }
        return true;
    }

    public synchronized boolean unregister(String namespacedId) {
        boolean removed = registered.remove(namespacedId) != null;
        if (removed) {
            scheduler.unregister(ScriptHostApi.actorUuidFor(namespacedId));
            host.evict(namespacedId);
            timers.remove(namespacedId);
        }
        return removed;
    }

    /**
     * Definition reload (YAML re-read or canonical save): drops every
     * registered script, evicts compiled units, clears timers and waiting hooks, and
     * re-registers enabled definitions. Bumped {@code version}s recompile;
     * unchanged definitions reuse the host's compiled-unit cache. A server that
     * turned scripts off gets none.
     */
    public synchronized int reload(java.util.Collection<ScriptDefinition> definitions) {
        enabled = ServerSettings.SCRIPT_ENABLED.get();
        for (String scriptId : registered.keySet()) {
            scheduler.unregister(ScriptHostApi.actorUuidFor(scriptId));
        }
        registered.clear();
        host.evictAll();
        timers.clear();
        deferred.clear();
        overflowLogged = false;
        hinted.clear();
        int count = 0;
        for (ScriptDefinition definition : definitions) {
            if (definition.isEnabled() && register(definition)) {
                count++;
            }
        }
        return count;
    }

    /** Starts or stops all scripts if the server turned them on or off since they were loaded. */
    public synchronized void followSetting(java.util.Collection<ScriptDefinition> definitions) {
        if (enabled != ServerSettings.SCRIPT_ENABLED.get()) {
            reload(definitions);
        }
    }

    /** Releases every script and timer when the world closes. */
    public synchronized void shutdown() {
        reload(List.of());
    }

    /**
     * Fan-out dispatch: every enabled registered script that declares
     * {@code hook} receives one scheduler dispatch with its own meter.
     * Returns the per-script outcomes in registration order — diagnostics
     * surface deferrals, budget kills, and quarantine transitions.
     */
    public synchronized Map<String, DispatchOutcome> dispatch(
            ScriptHook hook, ScriptContext context) {
        Map<String, DispatchOutcome> outcomes = new LinkedHashMap<>();
        for (ScriptDefinition definition : List.copyOf(registered.values())) {
            if (!definition.getHooks().contains(hook.jsName()) || !concerns(definition, context)) {
                continue;
            }
            outcomes.put(definition.getId().toString(), dispatchOne(definition, hook, context));
        }
        return outcomes;
    }

    /** A script written for CustomNPCs only hears of its own NPCs. */
    private boolean concerns(ScriptDefinition definition, ScriptContext context) {
        return definition.getDialect() == ScriptDefinition.Dialect.STORYNPCS
                || context.npcId() != null && service.npcRunsScript(
                        com.storynpcs.domain.common.NamespacedId.of(context.npcId()), definition.getId());
    }

    /**
     * NPC-scoped dispatch (entity hooks): only the scripts bound in the NPC
     * definition's {@code scripts} list receive the hook. Unknown or
     * unregistered ids are skipped — a missing reference never reaches the
     * sandbox.
     */
    public synchronized Map<String, DispatchOutcome> dispatchFor(
            ScriptHook hook, ScriptContext context,
            java.util.Collection<com.storynpcs.domain.common.NamespacedId> scriptIds) {
        Map<String, DispatchOutcome> outcomes = new LinkedHashMap<>();
        if (scriptIds == null || scriptIds.isEmpty()) {
            return outcomes;
        }
        for (var scriptId : scriptIds) {
            ScriptDefinition definition = registered.get(scriptId.toString());
            if (definition == null || !definition.getHooks().contains(hook.jsName())) {
                continue;
            }
            outcomes.put(scriptId.toString(), dispatchOne(definition, hook, context));
        }
        return outcomes;
    }

    /**
     * Server-tick drain of waiting hooks, then of due timers — called from the mod's tick driver AFTER
     * {@link ScriptScheduler#beginTick()} opens the aggregate window, so due
     * timer dispatches spend against this tick's budget like any other hook.
     * Waiting hooks go first, so hooks of one script keep their order.
     */
    public synchronized void tick(long gameTime) {
        nowTick = gameTime;
        runDeferred();
        List<Map.Entry<String, ScriptContext>> due = new ArrayList<>();
        for (var perScript : timers.entrySet()) {
            perScript.getValue().values().removeIf(timer -> {
                if (timer.due() > gameTime) {
                    return false;
                }
                due.add(Map.entry(perScript.getKey(), timer.context()));
                return true;
            });
        }
        for (var fired : due) {
            ScriptDefinition definition = registered.get(fired.getKey());
            if (definition != null) {
                dispatchOne(definition, ScriptHook.TIMER, fired.getValue());
            }
        }
    }

    // ── ScriptHostApi.TimerSink ──────────────────────────────────────────────

    @Override
    public synchronized boolean startTimer(String scriptId, String name, long delayTicks, ScriptContext origin) {
        Map<TimerKey, Timer> perScript = timers.computeIfAbsent(scriptId, k -> new LinkedHashMap<>());
        TimerKey key = new TimerKey(origin.owner(), name);
        if (!perScript.containsKey(key) && (perScript.size() >= MAX_TIMERS_PER_SCRIPT
                || perScript.keySet().stream().filter(other -> Objects.equals(other.owner(), origin.owner()))
                        .count() >= MAX_TIMERS_PER_NPC)) {
            return false;
        }
        long due = nowTick + delayTicks;
        if (due < nowTick) due = Long.MAX_VALUE; // overflow guard
        perScript.put(key, new Timer(due, origin.forTimer(name)));
        return true;
    }

    @Override
    public synchronized boolean cancelTimer(String scriptId, String name, ScriptContext origin) {
        Map<TimerKey, Timer> perScript = timers.get(scriptId);
        return perScript != null && perScript.remove(new TimerKey(origin.owner(), name)) != null;
    }

    // ── ScriptHostApi.LogSink ────────────────────────────────────────────────

    @Override
    public void log(String scriptId, String line) {
        logOutput.accept("[StoryNPCs:script:" + scriptId + "] " + line);
    }

    @Override
    public synchronized void hint(String scriptId, String line) {
        if (hinted.size() < MAX_HINTS && hinted.add(scriptId + "|" + line)) {
            log(scriptId, line);
        }
    }

    // ── Observability + administration ───────────────────────────────────────

    /** Scheduler status for a registered script, or null if unknown. */
    public ScriptHandle status(String namespacedId) {
        return scheduler.handleOf(ScriptHostApi.actorUuidFor(namespacedId));
    }

    /** Operator recovery: unquarantine after a fix/reload. */
    public boolean unquarantine(String namespacedId) {
        return scheduler.unquarantine(ScriptHostApi.actorUuidFor(namespacedId));
    }

    /** Snapshot of registered script ids + scheduler status for `script list`. */
    public synchronized Map<String, ScriptScheduler.Status> statuses() {
        Map<String, ScriptScheduler.Status> out = new LinkedHashMap<>();
        for (String scriptId : registered.keySet()) {
            ScriptHandle handle = scheduler.handleOf(ScriptHostApi.actorUuidFor(scriptId));
            out.put(scriptId, handle == null ? null : handle.status());
        }
        return out;
    }

    /** Namespaced ids of registered scripts, in registration order. */
    public synchronized List<String> registeredIds() {
        return List.copyOf(registered.keySet());
    }

    public ScriptHandle handleOf(String namespacedId) {
        return scheduler.handleOf(ScriptHostApi.actorUuidFor(namespacedId));
    }

    public long tickNanosUsed() {
        return scheduler.tickNanosUsed();
    }

    // ── Internals ────────────────────────────────────────────────────────────

    private DispatchOutcome dispatchOne(ScriptDefinition definition, ScriptHook hook,
                                        ScriptContext context) {
        UUID uuid = ScriptHostApi.actorUuidFor(definition.getId().toString());
        // A hit, a kill, a talk or a timer happens once: dropping its hook would lose
        // it for good, for example behind another script's slow first run after a
        // server start. A tick hook comes again by itself, so it is not kept.
        if (hook != ScriptHook.TICK && scheduler.isActive(uuid) && scheduler.tickWindowSpent()) {
            return defer(new DeferredDispatch(definition.getId().toString(), hook, context));
        }
        // The command of a script can hit, kill or call an NPC. The script that
        // answers to that runs afterwards, or two of them could go on without end.
        if (running) {
            return hook == ScriptHook.TICK
                    ? new DispatchOutcome.Skipped("another script is running")
                    : defer(new DeferredDispatch(definition.getId().toString(), hook, context));
        }
        boolean wasActive = scheduler.isActive(uuid);
        DispatchOutcome outcome;
        running = true;
        try {
            outcome = scheduler.dispatch(uuid, hook, body(definition, hook, context));
        } finally {
            running = false;
        }
        if (wasActive && !scheduler.isActive(uuid)) {
            String reason = outcome instanceof DispatchOutcome.OverBudget over
                    ? "over the limit: " + over.metric()
                    : outcome instanceof DispatchOutcome.Skipped skipped ? skipped.reason() : outcome.toString();
            log(definition.getId().toString(), "stopped after failing several times in a row (" + reason
                    + "). Start it again with /storynpcs script unquarantine or /storynpcs script reload");
        }
        return outcome;
    }

    private DispatchOutcome defer(DeferredDispatch dispatch) {
        if (deferred.size() >= MAX_DEFERRED) {
            if (!overflowLogged) {
                overflowLogged = true;
                logOutput.accept("[StoryNPCs:script] Scripts take more time than a tick allows and "
                        + MAX_DEFERRED + " runs are waiting. Further runs are dropped, first "
                        + dispatch.hook().jsName() + " of " + dispatch.scriptId());
            }
            return new DispatchOutcome.Skipped("too many scripts are waiting");
        }
        deferred.addLast(dispatch);
        return new DispatchOutcome.Deferred();
    }

    /** Runs waiting hooks, oldest first, for as long as this tick has time left. */
    private void runDeferred() {
        // Not those that this round adds: scripts that call each other would never let it end.
        for (int left = deferred.size(); left > 0 && !scheduler.tickWindowSpent(); left--) {
            DeferredDispatch next = deferred.pollFirst();
            ScriptDefinition definition = registered.get(next.scriptId());
            if (definition != null) {
                dispatchOne(definition, next.hook(), next.context());
            }
        }
        if (deferred.isEmpty()) {
            overflowLogged = false;
        }
    }

    private Runnable body(ScriptDefinition definition, ScriptHook hook, ScriptContext context) {
        String scriptId = definition.getId().toString();
        return () -> {
            Meter meter = new Meter(ScriptBudget.forHook(hook));
            ScriptHostApi api = new ScriptHostApi(scriptId, context, meter,
                    java.util.Set.copyOf(definition.getCapabilities()),
                    service, this, this, npcs);
            host.invoke(definition, hook, api, context, meter);
        };
    }

    /** Builds a context for a hook that is about an NPC definition, a player or neither. */
    public static ScriptContext entityContext(ScriptHook hook, String npcId,
                                              String playerUuid, String levelKey) {
        return ScriptContext.of(hook.jsName(), npcId, null, playerUuid, null, levelKey);
    }

    /** Operator-triggered context: {@code script trigger} args ride here. */
    public static ScriptContext triggerContext(ScriptHook hook, String npcId, String npcUuid,
                                               String playerUuid, String playerName, String levelKey, String args) {
        return ScriptContext.of(hook.jsName(), npcId, npcUuid, playerUuid, playerName, levelKey)
                .withArgs(args != null && args.length() > 256 ? args.substring(0, 256) : args);
    }

    /**
     * Single-script dispatch — the {@code script trigger} surface. No-op with
     * a {@code Skipped} outcome when the id is unregistered, disabled, or
     * does not declare the hook.
     */
    public synchronized DispatchOutcome dispatchScript(String namespacedId,
                                                       ScriptHook hook,
                                                       ScriptContext context) {
        ScriptDefinition definition = registered.get(namespacedId);
        if (definition == null || !definition.getHooks().contains(hook.jsName())) {
            return new DispatchOutcome.Skipped(
                    definition == null ? "script not registered" : "hook not declared");
        }
        return dispatchOne(definition, hook, context);
    }
}

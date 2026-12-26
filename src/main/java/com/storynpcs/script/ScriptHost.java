package com.storynpcs.script;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.Script;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

import com.storynpcs.domain.script.ScriptDefinition;
import com.storynpcs.script.ScriptBudget.Meter;
import com.storynpcs.script.api.ScriptContext;
import com.storynpcs.script.api.ScriptHostApi;

/**
 * The Rhino-backed script sandbox (P9-2 / #84, engine pinned by #125).
 * Compiled scripts run in interpreted mode inside a per-script standard
 * scope, behind three independent containment layers:
 *
 * <ul>
 *   <li><b>Java access</b> — a {@code ClassShutter} admits only classes under
 *       {@code com.storynpcs.script.api}; every {@code JavaMembers} lookup on
 *       any other class (including {@code java.lang.Class},
 *       {@code ClassLoader}, reflection, filesystem, process) is rejected.
 *       Package roots and Java bridges are additionally deleted from each
 *       script's global scope, and E4X/XML is disabled.</li>
 *   <li><b>Execution budget</b> — the interpreter's instruction observer
 *       feeds the active {@link Meter}; exceeding the per-hook instruction
 *       budget throws {@link ScriptBudget.BudgetExceeded} mid-execution.
 *       Wall-clock time is charged by {@link ScriptScheduler} around the
 *       dispatch, so even meter-unaware blocking is bounded.</li>
 *   <li><b>Recursion</b> — the interpreter's maximum stack depth is capped at
 *       the budget's recursion bound, converting deep recursion into a
 *       catchable engine error instead of a VM stack overflow.</li>
 * </ul>
 *
 * <p>Each definition compiles against its own fresh standard scope — no
 * shared global object exists for one script to pollute another's
 * prototypes. Cache keys include the authored {@code version}, so a bumped
 * version recompiles cleanly while an unchanged reload reuses the compiled
 * unit.</p>
 */
public final class ScriptHost {

    /*
     * Rhino finds its regular expressions once, through the class loader of whichever thread
     * uses it first. In a development run of Minecraft 1.20.1 that loader does not see Rhino,
     * and then every script with a regular expression fails. Installed servers were fine.
     */
    static {
        Thread thread = Thread.currentThread();
        ClassLoader usual = thread.getContextClassLoader();
        thread.setContextClassLoader(ContextFactory.class.getClassLoader());
        try {
            new ContextFactory().call(Context::initStandardObjects);
        } finally {
            thread.setContextClassLoader(usual);
        }
    }

    /** Observer fires every this-many interpreter instructions. */
    static final int INSTRUCTION_GRANULARITY = 512;

    /**
     * Java-bridge globals deleted from every fresh script scope. With the
     * shutter rejecting non-API classes these are belt-and-suspenders —
     * defense in depth against an engine API change re-exposing them.
     */
    private static final List<String> STRIPPED_GLOBALS = List.of(
            "Packages", "java", "javax", "org", "com", "edu", "net",
            "JavaAdapter", "JavaImporter", "importPackage", "importClass",
            "getClass", "XML", "XMLList", "Namespace", "QName",
            "Continuation", "loadClass");

    private record Compiled(Script unit, ScriptableObject scope) {}

    private final ContextFactory factory = new SandboxedFactory();
    private final Map<String, Compiled> compiled = new ConcurrentHashMap<>();
    /** NPCs whose variables are kept for scripts written for CustomNPCs; the one unused for longest goes first. */
    private static final int MAX_NPC_SCOPES = 1_024;
    private static final String CUSTOMNPCS_LAYER = "/storynpcs/scripts/customnpcs.js";

    /** What that file calls the function that prepares a script. */
    private static final String LAYER_ENTRY = "__cnpc";

    /** @param shared the language and the functions of CustomNPCs, for all NPCs with this script */
    private record Foreign(Script unit, ScriptableObject shared) {}

    private final Map<String, Foreign> foreign = new ConcurrentHashMap<>();
    /** Key of the script and NPC to the variables that this NPC has in it. */
    private final Map<String, Compiled> ownScopes = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Compiled> eldest) {
                    return size() > MAX_NPC_SCOPES;
                }
            });
    private volatile Script customNpcsLayer;
    private final ThreadLocal<Meter> activeMeter = new ThreadLocal<>();

    /** Whether the named function exists and is callable on the script's scope. */
    public boolean implementsHook(ScriptDefinition definition, ScriptHook hook, Meter meter) {
        return resolve(definition, null, meter).scope().get(hook.jsName(), null) instanceof Function;
    }

    /**
     * Executes the script's top-level body (defining its hook functions)
     * under {@code meter}, then invokes the hook function if present.
     * Compilation + top-level execution are cached per id+version+source
     * hash; the first invocation pays the metered compile cost.
     */
    public void invoke(ScriptDefinition definition, ScriptHook hook,
                       ScriptHostApi api, ScriptContext context, Meter meter) {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(hook, "hook");
        Objects.requireNonNull(api, "api");
        Objects.requireNonNull(meter, "meter");
        Compiled unit = resolve(definition, context, meter);
        Object fn = unit.scope().get(hook.jsName(), unit.scope());
        if (!(fn instanceof Function function)) {
            return;
        }
        Meter outer = activeMeter.get(); // a command run by a script may load scripts
        activeMeter.set(meter);
        try {
            factory.call(cx -> {
                Scriptable scope = unit.scope();
                // The functions of CustomNPCs look for them where they were made.
                Scriptable globals = scope.getPrototype() instanceof ScriptableObject shared
                        && shared.has(LAYER_ENTRY, shared) ? shared : scope;
                globals.put("storynpcs", globals, Context.javaToJS(api, globals));
                globals.put("context", globals, Context.javaToJS(context, globals));
                function.call(cx, scope, scope, Context.emptyArgs);
                return null;
            });
        } catch (org.mozilla.javascript.WrappedException wrapped) {
            // Java exceptions crossing the JS→Java boundary arrive wrapped —
            // unwrap so a BudgetExceeded from the meter or a service-level
            // failure reaches the scheduler as its real type.
            if (wrapped.getWrappedException() instanceof RuntimeException inner) {
                throw inner;
            }
            throw wrapped;
        } finally {
            restore(outer);
        }
    }

    /**
     * Eager compile at registration: engine class-loading and script
     * compilation are load-time work, not per-hook spend — absorbing them
     * here keeps the first dispatch's wall-clock honest. Top-level source
     * still executes under a standard instruction meter, so a runaway
     * top-level loop is bounded. A failed precompile leaves the cache empty;
     * the next dispatch retries inside its own meter and fails normally.
     */
    public void precompile(ScriptDefinition definition) {
        try {
            resolve(definition, null, new Meter(ScriptBudget.standard()));
        } catch (RuntimeException deferredToDispatch) {
            // The dispatch path re-attempts compilation inside the hook's own
            // meter — a broken script fails there where it is accounted.
        }
    }

    /** Drop a compiled unit — e.g. when a definition is deleted or replaced. */
    public void evict(String namespacedId) {
        for (Map<String, ?> cache : List.of(compiled, foreign, ownScopes)) {
            cache.keySet().removeIf(k -> k.startsWith(namespacedId + "|"));
        }
    }

    public void evictAll() {
        compiled.clear();
        foreign.clear();
        ownScopes.clear();
    }

    private Compiled resolve(ScriptDefinition definition, ScriptContext context, Meter meter) {
        String key = definition.getId() + "|" + definition.getVersion()
                + "|" + definition.getSource().hashCode();
        if (definition.getDialect() == ScriptDefinition.Dialect.CUSTOMNPCS) {
            String ofOwner = key + "|" + (context == null ? null : context.owner());
            Compiled scope = ownScopes.get(ofOwner);
            if (scope == null) {
                scope = scopeForOwner(definition, foreign.computeIfAbsent(key, k -> compileForeign(definition)), meter);
                ownScopes.put(ofOwner, scope);
            }
            return scope;
        }
        return compiled.computeIfAbsent(key, k -> compile(definition, meter));
    }

    /** The language without what could reach Java. */
    private static ScriptableObject standardScope(Context cx) {
        ScriptableObject scope = cx.initStandardObjects();
        for (String global : STRIPPED_GLOBALS) {
            ScriptableObject.deleteProperty(scope, global);
        }
        return scope;
    }

    private Foreign compileForeign(ScriptDefinition definition) {
        return metered(null, cx -> {
            if (customNpcsLayer == null) customNpcsLayer = cx.compileString(layerSource(), "customnpcs.js", 1, null);
            ScriptableObject shared = standardScope(cx);
            customNpcsLayer.exec(cx, shared);
            return new Foreign(cx.compileString(definition.getSource(), definition.getId().toString(), 1, null), shared);
        });
    }

    /** Runs the script for one NPC or block, so that it has variables of its own. */
    private Compiled scopeForOwner(ScriptDefinition definition, Foreign script, Meter meter) {
        return metered(meter, cx -> {
            ScriptableObject scope = (ScriptableObject) cx.newObject(script.shared());
            scope.setPrototype(script.shared());
            scope.setParentScope(null);
            script.unit().exec(cx, scope);
            Function entry = (Function) script.shared().get(LAYER_ENTRY, script.shared());
            entry.call(cx, script.shared(), script.shared(), new Object[] {scope});
            return new Compiled(script.unit(), scope);
        });
    }

    /** The functions that scripts written for CustomNPCs can call. */
    public static String layerSource() {
        try (var file = ScriptHost.class.getResourceAsStream(CUSTOMNPCS_LAYER)) {
            return new String(Objects.requireNonNull(file, CUSTOMNPCS_LAYER).readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException unreadable) {
            throw new java.io.UncheckedIOException(unreadable);
        }
    }

    /** Why this text is no script, or null when it can be read. Nothing of it runs. */
    public static String problemWith(String source) {
        try {
            new ScriptHost().<Object>metered(null, cx -> cx.compileString(source, "script", 1, null));
            return null;
        } catch (org.mozilla.javascript.RhinoException wrong) {
            return wrong.details() + " (line " + wrong.lineNumber() + ")";
        }
    }

    private Compiled compile(ScriptDefinition definition, Meter meter) {
        return metered(meter, cx -> {
            ScriptableObject scope = standardScope(cx);
            Script unit = cx.compileString(definition.getSource(),
                    definition.getId().toString(), 1, null);
            // Top-level statements (function declarations, one-time
            // setup) execute once, inside the registration meter — a
            // runaway top-level loop is budgeted like any hook.
            unit.exec(cx, scope);
            return new Compiled(unit, scope);
        });
    }

    /** @param meter what counts the instructions, or null */
    private <T> T metered(Meter meter, org.mozilla.javascript.ContextAction<T> work) {
        Meter outer = activeMeter.get(); // a command run by a script may load scripts
        restore(meter);
        try {
            return factory.call(work);
        } catch (org.mozilla.javascript.WrappedException wrapped) {
            if (wrapped.getWrappedException() instanceof RuntimeException inner) {
                throw inner;
            }
            throw wrapped;
        } finally {
            restore(outer);
        }
    }

    private void restore(Meter outer) {
        if (outer == null) {
            activeMeter.remove();
        } else {
            activeMeter.set(outer);
        }
    }

    private final class SandboxedFactory extends ContextFactory {
        @Override
        protected Context makeContext() {
            Context cx = super.makeContext();
            cx.setClassShutter(this::classVisibleToScripts);
            // Interpreted mode is REQUIRED — the instruction observer and
            // stack-depth cap do not exist in compiled/optimizer mode.
            cx.setOptimizationLevel(-1);
            cx.setLanguageVersion(Context.VERSION_ES6);
            // Native String/Boolean/Number returns: without this, host-API
            // values come back as Java wrappers whose member access trips the
            // class shutter (e.g. context.playerUuid() → java.lang.String).
            cx.getWrapFactory().setJavaPrimitiveWrap(false);
            cx.setMaximumInterpreterStackDepth(
                    ScriptBudget.standard().maxRecursionDepth());
            cx.setInstructionObserverThreshold(INSTRUCTION_GRANULARITY);
            return cx;
        }

        private boolean classVisibleToScripts(String fullClassName) {
            return fullClassName != null
                    && fullClassName.startsWith("com.storynpcs.script.api.");
        }

        @Override
        protected void observeInstructionCount(Context cx, int instructionCount) {
            Meter meter = activeMeter.get();
            if (meter != null) {
                meter.instructions(instructionCount);
            }
        }

        @Override
        protected boolean hasFeature(Context cx, int featureIndex) {
            if (featureIndex == Context.FEATURE_E4X) {
                return false;
            }
            return super.hasFeature(cx, featureIndex);
        }
    }
}

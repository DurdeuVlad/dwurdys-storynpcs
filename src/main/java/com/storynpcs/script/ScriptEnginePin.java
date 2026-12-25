package com.storynpcs.script;

/**
 * P9-2/#125: the pinned script engine contract (ADR-008).
 *
 * The target runs JSR-223 ECMAScript on Nashorn (research/125 F3,
 * VERIFIED_TARGET_RUNTIME: {@code ECMAScript: .js}). Per ADR-007's non-Nashorn
 * direction, StoryNPCs pins <b>Rhino</b> (org.mozilla:rhino + rhino-engine,
 * v1.9.1) as an explicit artifact — never a loader-provided library. Rhino is
 * the dialect-nearest maintained engine, and its interpreted-mode instruction
 * observers ({@code ContextFactory.observeInstructionCount}) supply the
 * deterministic instruction counters P9-2's quotas require.
 *
 * Sandbox policy (P9-2) wraps the engine — isolation never relies on engine
 * internals: Rhino's ClassShutter gates Java access, instruction observers
 * bound execution, and the scheduler owns wall-clock budgets.
 */
public final class ScriptEnginePin {

    /** Pinned engine + version — the single source of truth for #125. */
    public static final String ENGINE_ID = "rhino";
    public static final String ENGINE_VERSION = "1.9.1";
    /** Target dialect recorded for parity reporting — a deviation, not parity. */
    public static final String TARGET_DIALECT = "ECMAScript (.js) via Nashorn JSR-223";

    private ScriptEnginePin() {}

    /**
     * Boot-time contract: the pinned Rhino engine must resolve. It is created
     * directly rather than looked up: on Forge 1.20.1 a mod's libraries live in
     * a class loader that {@code ScriptEngineManager} does not search, and an
     * extension lookup ({@code .js}) could return another engine anyway.
     */
    public static javax.script.ScriptEngine pinnedEngine() {
        try {
            return new org.mozilla.javascript.engine.RhinoScriptEngineFactory().getScriptEngine();
        } catch (LinkageError stripped) {
            return null;
        }
    }

    /** Fails loudly when the pinned engine artifact is absent or stripped. */
    public static void assertAvailable() {
        var engine = pinnedEngine();
        if (engine == null) {
            throw new IllegalStateException(
                    "Pinned script engine unavailable: Rhino is not packaged with the mod. "
                            + "Expected Rhino " + ENGINE_VERSION
                            + " (org.mozilla:rhino + rhino-engine) - check build.gradle "
                            + "packaging (implementation + additionalRuntimeClasspath + jarJar). "
                            + "Callers must "
                            + "obtain the engine via ScriptEnginePin.pinnedEngine().");
        }
    }
}

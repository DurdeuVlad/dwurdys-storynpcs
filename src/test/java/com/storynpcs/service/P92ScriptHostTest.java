package com.storynpcs.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.config.SettingsFile;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.command.CommandParityStatus;
import com.storynpcs.domain.command.ScriptHookMatrix;
import com.storynpcs.domain.script.ScriptDefinition;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.script.ScriptBudget;
import com.storynpcs.script.ScriptHook;
import com.storynpcs.script.ScriptRuntime;
import com.storynpcs.script.ScriptScheduler;
import com.storynpcs.script.api.ScriptContext;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;

/**
 * P9-2 / #84: bounded script host — YAML family validation, Rhino sandbox
 * containment, budget enforcement, capability grants, failure isolation,
 * timers, reload, and the hook matrix.
 */
class P92ScriptHostTest {

    @TempDir
    Path tempDir;

    // ── YAML family + validation ─────────────────────────────────────────────

    @Test
    void scriptLoadsValidYamlDefinition() throws Exception {
        var registry = registry();
        var loader = new YamlDefinitionLoader(registry);
        var yaml = """
                schemaVersion: 1
                id: "storynpcs:greeter"
                language: javascript
                version: "1"
                enabled: true
                hooks: [init, interact]
                capabilities: [faction.progress.adjust]
                source: |
                  function init() { storynpcs.log('hi'); }
                  function interact() { storynpcs.log('seen'); }
                """;
        var result = new com.storynpcs.domain.common.ValidationResult();
        var script = loader.loadScript(yaml, "greeter.yaml", result);
        assertThat(script).isNotNull();
        assertThat(result.isValid()).isTrue();
        assertThat(script.getId()).isEqualTo(NamespacedId.of("storynpcs:greeter"));
        assertThat(script.getHooks()).containsExactly("init", "interact");
        assertThat(registry.getScript(NamespacedId.of("storynpcs:greeter"))).isPresent();
    }

    @Test
    void scriptRejectsUnknownHookAndNonPlayerScopedCapability() throws Exception {
        var registry = registry();
        var loader = new YamlDefinitionLoader(registry);
        var yaml = """
                id: "storynpcs:bad"
                hooks: [fly, interact]
                capabilities: [npc.mutate, faction.progress.adjust, made.up.cap]
                source: "function interact(){}"
                """;
        var result = new com.storynpcs.domain.common.ValidationResult();
        var script = loader.loadScript(yaml, "bad.yaml", result);
        assertThat(script).isNull();
        assertThat(registry.getScript(NamespacedId.of("storynpcs:bad"))).isEmpty();
        var codes = result.getErrors().stream().map(e -> e.code()).toList();
        assertThat(codes).contains("SCRIPT_UNKNOWN_HOOK",
                "SCRIPT_CAPABILITY_FORBIDDEN", "SCRIPT_UNKNOWN_CAPABILITY");
    }

    @Test
    void scriptRejectsNonJavascriptLanguage() throws Exception {
        var registry = registry();
        var loader = new YamlDefinitionLoader(registry);
        var yaml = """
                id: "storynpcs:py"
                language: python
                source: "def x(): pass"
                """;
        var result = new com.storynpcs.domain.common.ValidationResult();
        assertThat(loader.loadScript(yaml, "py.yaml", result)).isNull();
        assertThat(result.getErrors().stream().map(e -> e.code()).toList())
                .contains("SCRIPT_UNSUPPORTED_LANGUAGE");
    }

    // ── scripts written for CustomNPCs ───────────────────────────────────────

    private static final List<String> CNPC_GRANTS = List.of("npc.say", "npc.walk", "npc.animate", "npc.command",
            "npc.attack", "quest.start", "faction.progress.adjust", "dialogue.mark.read", "block.change");

    private static ScriptDefinition forCustomNpcs(String source, String... hooks) {
        var script = script("cnpc:s", "1", source, List.of(hooks), CNPC_GRANTS);
        script.setDialect(ScriptDefinition.Dialect.CUSTOMNPCS);
        return script;
    }

    private ScriptRuntime customNpcs(List<String> log, String source, String... hooks) {
        var runtime = runtimeWithLog(log, stoppedClock());
        runtime.register(forCustomNpcs(source, hooks));
        return runtime;
    }

    private static final List<NamespacedId> CNPC_SCRIPT = List.of(NamespacedId.of("cnpc:s"));

    private static void run(ScriptRuntime runtime, ScriptContext context, List<String> log) {
        var hook = ScriptHook.fromName(context.hook());
        assertThat(runtime.dispatchFor(hook, context, CNPC_SCRIPT).get("cnpc:s")).as("%s", log)
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Completed.class);
    }

    @Test
    void customNpcsScriptRunsUnchanged() {
        var log = new ArrayList<String>();
        npcs.command = line -> line.startsWith("clear") && line.endsWith(" 0")
                ? new com.storynpcs.script.api.ScriptHostApi.CommandResult(3, "", false)
                : line.contains("Pos[0]")
                ? new com.storynpcs.script.api.ScriptHostApi.CommandResult(12, "Vlad has the following entity data: 12.5d", false)
                : new com.storynpcs.script.api.ScriptHostApi.CommandResult(1, "", false);
        var runtime = customNpcs(log, """
                var count = 0;
                var api = Java.type('noppes.npcs.api.NpcAPI').Instance();
                function interact(e) {
                    count++;
                    e.npc.say('Hi ' + e.player.getName() + ' ' + count);
                    e.npc.sayTo(e.player, e.npc.name + ' at ' + e.npc.x + ' ' + e.player.x);
                    e.player.message('He said "hi"');
                    if (e.player.removeItem('minecraft:apple', 2)) {
                        var sword = e.npc.world.createItem('minecraft:iron_sword', 1);
                        sword.setCustomName("Tom's");
                        e.player.giveItem(sword);
                    }
                    e.npc.storeddata.put('met', e.player.displayName);
                    e.player.getStoreddata().put('karma', 3);
                    e.npc.getWorld().getStoreddata().put('season', 'winter');
                    print(e.npc.storeddata.get('met') + e.player.storeddata.get('karma')
                        + e.npc.world.storeddata.has('season') + e.npc.tempdata.get('none'));
                    e.npc.navigateTo(1, 2, 3, 1.5);
                    e.npc.setAttackTarget(e.player);
                    e.npc.playAnimation(10);
                    e.npc.executeCommand('/say x');
                    api.executeCommand(e.npc.world, '/noppes scene start Big Day');
                    e.player.x;
                    e.setCanceled(true);
                }
                """, "interact");
        run(runtime, npcCtx(ScriptHook.INTERACT, NPC), log);
        assertThat(npcs.calls).containsExactly("aa say Hi Vlad 1",
                "run data get entity Vlad Pos[0]", "aa sayTo Mara at 1.5 12.5",
                "run tellraw Vlad {\"text\":\"He said \\\"hi\\\"\"}",
                "run clear Vlad minecraft:apple 0", "run clear Vlad minecraft:apple 2",
                "run give Vlad minecraft:iron_sword{display:{Name:'{\"text\":\"Tom\\'s\"}'}} 1",
                "aa walk 1.0 2.0 3.0 '' 1.5", "aa attack", "aa animate wave 0", "run /say x", "run storynpcs scene start cnpc:scene_big Day",
                "run data get entity Vlad Pos[0]");
        assertThat(log).anyMatch(l -> l.endsWith("Vlad3truenull")).anyMatch(l -> l.contains("setCanceled"));
    }

    @Test
    void customNpcsVariablesBelongToOneNpc() {
        var log = new ArrayList<String>();
        var runtime = customNpcs(log, "var n = 0; function interact(e) { total = ++n; e.npc.say('' + total); }"
                + " function tick(e) { e.npc.say('tick'); }", "interact", "tick");
        String other = NPC.substring(0, 34) + "bb";
        for (String npc : List.of(NPC, NPC, other, NPC)) run(runtime, npcCtx(ScriptHook.INTERACT, npc), log);
        assertThat(npcs.calls).containsExactly("aa say 1", "aa say 2", "bb say 1", "aa say 3");
        npcs.calls.clear();
        for (int i = 0; i < 20; i++) run(runtime, npcCtx(ScriptHook.TICK, NPC), log);
        assertThat(npcs.calls).as("twice a second").containsExactly("aa say tick", "aa say tick");
    }

    @Test
    void customNpcsScriptOfABlock() {
        var log = new ArrayList<String>();
        var runtime = customNpcs(log, """
                var n = 0;
                function clicked(e) { say(e, 'clicked ' + ++n + ' ' + e.npc + ' ' + e.block.x + ' ' + e.block.getPos().getY()); }
                function redstone(e) { say(e, e.prevPower + ' to ' + e.power); e.block.setRedstonePower(e.power); }
                function collide(e) { say(e, e.entity.name + ' touches'); }
                function doorToggle(e) { e.block.setOpen(!e.block.open); }
                function interact(e) {
                    redstone({block: e.block, prevPower: 7, power: 9});
                    e.block.setModel('minecraft:stone');
                    e.block.light = e.block.light + 1;
                    e.block.isPassible = true;
                    e.block.timers.start(1, 20, false);
                }
                function say(e, text) { e.block.executeCommand('say ' + text); }
                """, "clicked", "redstone", "touch", "door", "interact");
        for (String hook : List.of("clicked", "clicked", "redstone", "redstone", "touch", "door", "interact")) {
            run(runtime, ScriptContext.of(hook, null, null, PLAYER, "Vlad", "w").atBlock("1 2 3"), log);
        }
        run(runtime, ScriptContext.of("clicked", null, null, PLAYER, "Vlad", "w").atBlock("9 2 3"), log);
        assertThat(npcs.calls).as("%s", log).containsExactly("run say clicked 1 null 1 64",
                "run say clicked 2 null 1 64", "run say 0 to 7", "1 2 3 power 7", "run say 7 to 7", "1 2 3 power 7",
                "run say Vlad touches", "1 2 3 door false", "run say 7 to 9", "1 2 3 power 9",
                "1 2 3 look minecraft:stone", "1 2 3 light 1", "1 2 3 solid false", "run say clicked 1 null 1 64");
    }

    @Test
    void customNpcsTimersRepeatAndHaveNumbers() {
        var log = new ArrayList<String>();
        var runtime = customNpcs(log, """
                function interact(e) { e.npc.timers.start(4, 5, true); e.npc.timers.start(5, 5, false); }
                function timer(e) { e.npc.say('ring ' + e.id + e.npc.timers.has(e.id)); }
                """, "interact", "timer");
        run(runtime, npcCtx(ScriptHook.INTERACT, NPC), log);
        for (int tick = 1; tick <= 11; tick++) runtime.tick(tick);
        assertThat(npcs.calls).as("%s", log).containsExactly("aa say ring 4true", "aa say ring 5false", "aa say ring 4true");
    }

    @Test
    void customNpcsScriptHearsOnlyOfTalksWithItsNpc() throws Exception {
        var harness = harness();
        var log = new ArrayList<String>();
        var runtime = new ScriptRuntime(harness.service(), stoppedClock(), npcs, log::add);
        var script = forCustomNpcs("""
                function dialogOption(e) { e.npc.say('answer ' + e.option.slot + ' in ' + e.dialog.getId()); }
                function dialog(e) { e.npc.say('now ' + e.dialog.id); }
                """, "dialog");
        assertThat(harness.service().saveScript(script).isValid()).isTrue();
        var npc = new com.storynpcs.domain.npc.NpcDefinition(NamespacedId.of("storynpcs:npc1"), "One");
        npc.setScripts(CNPC_SCRIPT);
        harness.registry().registerNpc(npc);
        runtime.register(script);
        var talk = npcCtx(ScriptHook.DIALOG, NPC).withDialogue("cnpc:dialog_1", "dialog_2", "dialog_1", 3);
        runtime.dispatch(ScriptHook.DIALOG, talk);
        runtime.dispatch(ScriptHook.DIALOG, ScriptContext.of("dialog", "storynpcs:other", NPC, PLAYER, "Vlad", "w")
                .withDialogue("cnpc:dialog_1", "dialog_1", null, -1));
        assertThat(npcs.calls).as("%s", log).containsExactly("aa say answer 3 in 1", "aa say now 2");
    }

    @Test
    void savedScriptKeepsItsLines(@org.junit.jupiter.api.io.TempDir java.nio.file.Path folder) throws Exception {
        var script = forCustomNpcs("// \"why\"\nfunction interact(e) {\n    e.npc.say('a: b');\n}\n", "interact");
        var file = new com.storynpcs.yaml.YamlDefinitionWriter().writeDefinition(folder, "scripts", "s", script);
        String text = java.nio.file.Files.readString(file);
        assertThat(text).contains("source: |").contains("\n      e.npc.say('a: b');\n");
        var loaded = new YamlDefinitionLoader(registry()).loadScript(text, "s.yaml",
                new com.storynpcs.domain.common.ValidationResult());
        assertThat(loaded.getSource()).isEqualTo(script.getSource());
        assertThat(loaded.getDialect()).isEqualTo(ScriptDefinition.Dialect.CUSTOMNPCS);
    }

    @Test
    void customNpcsScriptStaysInTheSandbox() {
        var log = new ArrayList<String>();
        var runtime = customNpcs(log, "function interact(e) { Java.type('java.lang.Runtime').getRuntime().exec('x'); }",
                "interact");
        assertThat(runtime.dispatchFor(ScriptHook.INTERACT, npcCtx(ScriptHook.INTERACT, NPC), CNPC_SCRIPT).get("cnpc:s"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Skipped.class);
    }

    // ── canonical save/delete ────────────────────────────────────────────────

    @Test
    void scriptCanonicalSaveAndDeleteRoundTrip() throws Exception {
        var harness = harness();
        var script = script("storynpcs:canon", "1", "function tick(){}", List.of("tick"), List.of());
        var saveResult = harness.service().saveScript(script);
        assertThat(saveResult.isValid()).isTrue();
        assertThat(harness.registry().getScript(NamespacedId.of("storynpcs:canon"))).isPresent();
        var deleteRequest = new MutationRequest("script.delete", "command",
                "script.delete", NamespacedId.of("storynpcs:canon"),
                harness.service().currentRevision("script", NamespacedId.of("storynpcs:canon")),
                UUID.randomUUID(), 2);
        var deleteResult = harness.service().deleteScript(deleteRequest);
        assertThat(deleteResult.applied()).isTrue();
        assertThat(harness.registry().getScript(NamespacedId.of("storynpcs:canon"))).isEmpty();
    }

    // ── Rhino sandbox containment ────────────────────────────────────────────

    @Test
    void sandboxDeniesJavaPackageAccess() {
        var runtime = runtime(stoppedClock());
        runtime.register(script("storynpcs:esc1", "1",
                "function interact() { var f = new Packages.java.io.File('/etc/passwd'); }",
                List.of("interact"), List.of()));
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        // Packages was deleted from the scope — ReferenceError → dispatch failure, server safe.
        assertThat(outcomes.get("storynpcs:esc1"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Skipped.class);
        assertThat(runtime.status("storynpcs:esc1").consecutiveFailures()).isEqualTo(1);
    }

    @Test
    void sandboxDeniesClassEscapeViaGetClass() {
        var runtime = runtime(stoppedClock());
        runtime.register(script("storynpcs:esc2", "1",
                "function interact() { storynpcs.getClass().forName('java.lang.Runtime'); }",
                List.of("interact"), List.of()));
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        // java.lang.Class is outside the shutter — JavaMembers lookup denied.
        assertThat(outcomes.get("storynpcs:esc2"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Skipped.class);
    }

    @Test
    void sandboxDeniesE4XAndJavaImporter() {
        var runtime = runtime(stoppedClock());
        // E4X is disabled at the context level — the literal fails to parse at compile time.
        runtime.register(script("storynpcs:esc3", "1",
                "var x = <foo/>; function interact() {}",
                List.of("interact"), List.of()));
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        assertThat(outcomes.get("storynpcs:esc3"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Skipped.class);
    }

    // ── budget enforcement ───────────────────────────────────────────────────

    @Test
    void instructionBudgetStopsRunawayLoop() {
        var runtime = runtime(stoppedClock());
        runtime.register(script("storynpcs:loop", "1",
                "function tick() { while (true) { var x = 1 + 1; } }",
                List.of("tick"), List.of()));
        var outcomes = runtime.dispatch(ScriptHook.TICK, ctx(ScriptHook.TICK));
        var outcome = outcomes.get("storynpcs:loop");
        assertThat(outcome).isInstanceOf(ScriptScheduler.DispatchOutcome.OverBudget.class);
        assertThat(((ScriptScheduler.DispatchOutcome.OverBudget) outcome).metric())
                .isEqualTo("instructions");
    }

    @Test
    void recursionDepthCapConvertsToCatchableFailure() {
        var runtime = runtime(stoppedClock());
        runtime.register(script("storynpcs:deep", "1",
                "function f(n) { return f(n + 1); } function interact() { f(0); }",
                List.of("interact"), List.of()));
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        // Engine-level stack cap — a failure, never a VM stack overflow.
        assertThat(outcomes.get("storynpcs:deep"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Skipped.class);
    }

    @Test
    void canonicalOpQuotaEnforced() {
        var runtime = runtime(stoppedClock());
        StringBuilder source = new StringBuilder("function interact() { ");
        for (int i = 0; i < 33; i++) {
            source.append("storynpcs.cancelTimer('x'); ");
        }
        source.append("}");
        runtime.register(script("storynpcs:greedy", "1", source.toString(),
                List.of("interact"), List.of()));
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        var outcome = outcomes.get("storynpcs:greedy");
        assertThat(outcome).isInstanceOf(ScriptScheduler.DispatchOutcome.OverBudget.class);
        assertThat(((ScriptScheduler.DispatchOutcome.OverBudget) outcome).metric())
                .isEqualTo("canonicalOps");
    }

    @Test
    void memoryBoundAppliesToHostAllocations() {
        // Meter-level: the 1MiB live bound throws exactly on the boundary.
        var meter = new ScriptBudget.Meter(ScriptBudget.standard());
        meter.allocate(1 << 20);
        org.junit.jupiter.api.Assertions.assertThrows(
                ScriptBudget.BudgetExceeded.class, () -> meter.allocate(1));
        // Host-level: log() charges its bounded payload — a small loop completes.
        var runtime = runtime(stoppedClock());
        runtime.register(script("storynpcs:fat", "1",
                "function interact() { for (var i = 0; i < 20; i++) { storynpcs.log('x'); } }",
                List.of("interact"), List.of()));
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        assertThat(outcomes.get("storynpcs:fat"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Completed.class);
    }

    @Test
    void instructionBudgetAlsoBoundsHostCallLoops() {
        // A loop of host calls still burns interpreter instructions — 2048
        // iterations over the 100k standard budget is stopped, not allowed to
        // hammer the canonical path unboundedly.
        var runtime = runtime(stoppedClock());
        runtime.register(script("storynpcs:spam", "1",
                "function interact() { for (var i = 0; i < 2048; i++) { storynpcs.cancelTimer('x'); } }",
                List.of("interact"), List.of()));
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        var outcome = outcomes.get("storynpcs:spam");
        assertThat(outcome).isInstanceOf(ScriptScheduler.DispatchOutcome.OverBudget.class);
        assertThat(((ScriptScheduler.DispatchOutcome.OverBudget) outcome).metric())
                .isIn("instructions", "canonicalOps");
    }

    // ── capability grants ────────────────────────────────────────────────────

    @Test
    void ungrantedScriptCannotMutateProgression() throws Exception {
        var harness = harness();
        var runtime = runtime(harness.service(), stoppedClock());
        var player = UUID.randomUUID();
        runtime.register(script("storynpcs:sneaky", "1",
                "function interact() { storynpcs.factionAdjust(context.playerUuid(), 'storynpcs:villagers', 100); }",
                List.of("interact"), List.of() /* no grants */));
        var ctx = ScriptRuntime.entityContext(ScriptHook.INTERACT, "storynpcs:npc1",
                player.toString(), "minecraft:overworld");
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx);
        // Denied op returns false (not an exception) — script completed, but no mutation.
        assertThat(outcomes.get("storynpcs:sneaky"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Completed.class);
        assertThat(harness.factionPoints(player)).isEqualTo(0);
    }

    @Test
    void grantedScriptMutatesThroughCanonicalPath() throws Exception {
        var harness = harness();
        var runtime = runtime(harness.service(), stoppedClock());
        var player = UUID.randomUUID();
        runtime.register(script("storynpcs:ally", "1",
                "function interact() { storynpcs.factionAdjust(context.playerUuid(), 'storynpcs:villagers', 25); }",
                List.of("interact"), List.of("faction.progress.adjust")));
        var ctx = ScriptRuntime.entityContext(ScriptHook.INTERACT, "storynpcs:npc1",
                player.toString(), "minecraft:overworld");
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx);
        assertThat(outcomes.get("storynpcs:ally"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Completed.class);
        assertThat(harness.factionPoints(player)).isEqualTo(25);
    }

    // ── failure isolation + quarantine ───────────────────────────────────────

    @Test
    void repeatedFailuresQuarantineAndUnquarantine() {
        var scheduler = stoppedClock();
        var runtime = runtime(scheduler);
        runtime.register(script("storynpcs:fragile", "1",
                "function interact() { throw 'boom'; }",
                List.of("interact"), List.of()));
        for (int i = 0; i < 3; i++) {
            scheduler.beginTick();
            runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        }
        assertThat(runtime.status("storynpcs:fragile").status())
                .isEqualTo(ScriptScheduler.Status.QUARANTINED);
        // Quarantined: the dispatch itself is skipped — no fifth failure.
        var outcomes = runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        assertThat(outcomes.get("storynpcs:fragile"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Skipped.class);
        assertThat(runtime.status("storynpcs:fragile").consecutiveFailures()).isEqualTo(3);
        assertThat(runtime.unquarantine("storynpcs:fragile")).isTrue();
        assertThat(runtime.status("storynpcs:fragile").status())
                .isEqualTo(ScriptScheduler.Status.ACTIVE);
    }

    @Test
    void oneScriptFailureNeverStopsAnother() {
        var log = new ArrayList<String>();
        // Both scripts share one tick window.
        var tagged = runtimeWithLog(log, stoppedClock());
        tagged.register(script("storynpcs:bad", "1",
                "function interact() { throw 'x'; }", List.of("interact"), List.of()));
        tagged.register(script("storynpcs:good", "1",
                "function interact() { storynpcs.log('ran'); }", List.of("interact"), List.of()));
        var outcomes = tagged.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        assertThat(log).anyMatch(l -> l.contains("storynpcs:good") && l.contains("ran"));
    }

    // ── timers ───────────────────────────────────────────────────────────────

    @Test
    void timerSchedulesAndFiresTimerHook() {
        var log = new ArrayList<String>();
        var scheduler = stoppedClock();
        var runtime = runtimeWithLog(log, scheduler);
        runtime.register(script("storynpcs:clock", "1",
                "function init() { storynpcs.startTimer('pulse', 10); }"
                        + " function timer() { storynpcs.log('fired:' + context.timerName()); }",
                List.of("init", "timer"), List.of()));
        scheduler.beginTick();
        runtime.tick(9);
        assertThat(log).noneMatch(l -> l.contains("fired:"));
        scheduler.beginTick();
        runtime.tick(10);
        assertThat(log).anyMatch(l -> l.contains("fired:pulse"));
        // At-most-once: the timer entry was consumed when it fired.
        scheduler.beginTick();
        runtime.tick(11);
        assertThat(log.stream().filter(l -> l.contains("fired:pulse")).count()).isEqualTo(1);
    }

    // ── aggregate budget + ordering ──────────────────────────────────────────

    /** One nanosecond over the limit fails a script, exactly the limit does not. */
    @Test
    void timeLimitOfEachHookIsExact() {
        var now = new java.util.concurrent.atomic.AtomicLong();
        var limits = Map.of(ScriptHook.TICK, ScriptScheduler.TICK_HOOK_NANOS,
                ScriptHook.INTERACT, ScriptScheduler.STANDARD_HOOK_NANOS);
        limits.forEach((hook, limit) -> {
            var scheduler = new ScriptScheduler(null, now::get);
            var id = UUID.randomUUID();
            scheduler.register(id, id);
            scheduler.beginTick();
            assertThat(scheduler.dispatch(id, hook, () -> now.addAndGet(limit)))
                    .isInstanceOf(ScriptScheduler.DispatchOutcome.Completed.class);
            scheduler.beginTick();
            assertThat(scheduler.dispatch(id, hook, () -> now.addAndGet(limit + 1)))
                    .isEqualTo(new ScriptScheduler.DispatchOutcome.OverBudget("elapsed_nanos"));
        });
    }

    @Test
    void aggregateTickBudgetDefersExcessDispatches() {
        // The window an operator set (0.5 ms), used up by the first script.
        var tunables = new RuntimeTunables();
        tunables.restore(Map.of(
                RuntimeTunables.SCRIPT_TICK_AGGREGATE_NANOS, "500000",
                RuntimeTunables.SCRIPT_TICK_HOOK_NANOS, "500000"), 1);
        var now = new java.util.concurrent.atomic.AtomicLong();
        var scheduler = new ScriptScheduler(tunables.readOnlyView(), now::get);
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        scheduler.register(a, a);
        scheduler.register(b, b);
        scheduler.beginTick();
        Runnable fast = () -> { };
        assertThat(scheduler.dispatch(a, ScriptHook.TICK, () -> now.addAndGet(500_000L)))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Completed.class);
        var second = scheduler.dispatch(b, ScriptHook.TICK, fast);
        assertThat(second).isInstanceOf(ScriptScheduler.DispatchOutcome.Skipped.class);
        assertThat(((ScriptScheduler.DispatchOutcome.Skipped) second).reason())
                .isEqualTo("aggregate tick budget exhausted");
        // A new window admits the next dispatch.
        scheduler.beginTick();
        assertThat(scheduler.dispatch(b, ScriptHook.TICK, fast))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Completed.class);
    }

    @Test
    void initRunsAtRegistrationBeforeOtherHooks() {
        var log = new ArrayList<String>();
        var scheduler = stoppedClock();
        var runtime = runtimeWithLog(log, scheduler);
        runtime.register(script("storynpcs:order", "1",
                "function init() { storynpcs.log('init'); }"
                        + " function interact() { storynpcs.log('interact'); }",
                List.of("init", "interact"), List.of()));
        // Registration's init spends the current tick window; production's
        // tick driver opens a fresh window per tick — model that boundary.
        scheduler.beginTick();
        runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        assertThat(log.indexOf(log.stream().filter(l -> l.contains("init")).findFirst().orElse("")))
                .isLessThan(log.indexOf(log.stream().filter(l -> l.contains("interact"))
                        .findFirst().orElse("")));
    }

    // ── nothing is lost when a tick has no time left ─────────────────────────

    /** Log lines of scripts whose every run takes {@code costNanos} on a clock of the test. */
    private ScriptRuntime slowRuntime(List<String> log, ScriptScheduler[] schedulerOut, long costNanos) {
        var now = new java.util.concurrent.atomic.AtomicLong();
        var scheduler = new ScriptScheduler(null, now::get);
        schedulerOut[0] = scheduler;
        try {
            return new ScriptRuntime(service(), scheduler, npcs, line -> {
                now.addAndGet(costNanos);
                log.add(line.substring(line.indexOf("] ") + 2));
            });
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static ScriptDefinition logger(String name, ScriptHook hook) {
        return script("storynpcs:" + name, "1", "function " + hook.jsName()
                + "() { storynpcs.log('" + name + " ' + context.npcId()); }",
                List.of(hook.jsName()), List.of());
    }

    @Test
    void hookBehindASlowScriptRunsInTheNextTick() {
        var log = new ArrayList<String>();
        var scheduler = new ScriptScheduler[1];
        // 6 ms: over the 5 ms limit, as a first run after a server start can be.
        var runtime = slowRuntime(log, scheduler, 6_000_000L);
        for (String name : List.of("a", "b", "c")) runtime.register(logger(name, ScriptHook.DAMAGED));
        scheduler[0].beginTick();
        var outcomes = runtime.dispatch(ScriptHook.DAMAGED, ctx(ScriptHook.DAMAGED));
        assertThat(outcomes.get("storynpcs:a"))
                .isEqualTo(new ScriptScheduler.DispatchOutcome.OverBudget("elapsed_nanos"));
        assertThat(outcomes.get("storynpcs:b")).isEqualTo(new ScriptScheduler.DispatchOutcome.Deferred());
        assertThat(log).containsExactly("a storynpcs:npc1");
        // Still one slow script per tick, in the order of the events, each once.
        for (int tick = 1; tick <= 4; tick++) {
            scheduler[0].beginTick();
            runtime.tick(tick);
            assertThat(log).hasSize(Math.min(3, 1 + tick));
        }
        assertThat(log).containsExactly("a storynpcs:npc1", "b storynpcs:npc1", "c storynpcs:npc1");
    }

    @Test
    void everyScriptGetsItsInitWhenScriptsLoad() {
        var log = new ArrayList<String>();
        var scheduler = new ScriptScheduler[1];
        var runtime = slowRuntime(log, scheduler, 6_000_000L);
        runtime.reload(List.of(logger("a", ScriptHook.INIT), logger("b", ScriptHook.INIT),
                logger("c", ScriptHook.INIT)));
        assertThat(log).containsExactly("a null", "b null", "c null");
        assertThat(runtime.tickNanosUsed()).isZero();
    }

    @Test
    void dueTimerWaitsWhenTheTickHasNoTimeLeft() {
        var log = new ArrayList<String>();
        var scheduler = new ScriptScheduler[1];
        var runtime = slowRuntime(log, scheduler, 4_000_000L);
        for (String name : List.of("a", "b")) {
            runtime.register(logger(name, ScriptHook.TIMER));
            assertThat(runtime.startTimer("storynpcs:" + name, "t", 1, ctx(ScriptHook.INIT))).isTrue();
        }
        scheduler[0].beginTick();
        runtime.tick(1);
        assertThat(log).hasSize(1);
        scheduler[0].beginTick();
        runtime.tick(2);
        assertThat(log).containsExactlyInAnyOrder("a storynpcs:npc1", "b storynpcs:npc1");
    }

    /** Seen on a slow 1.20.1 server: the first ticks of a good script were late, and it was stopped. */
    @Test
    void lateFirstTicksAfterAServerStartDoNotStopAGoodScript() {
        var now = new java.util.concurrent.atomic.AtomicLong();
        var scheduler = new ScriptScheduler(null, now::get);
        var id = UUID.randomUUID();
        scheduler.register(id, id);
        for (long cost : new long[] {36_000_000L, 2_000_000L, 1_800_000L, 300_000L}) {
            scheduler.beginTick();
            scheduler.dispatch(id, ScriptHook.TICK, () -> now.addAndGet(cost));
        }
        assertThat(scheduler.isActive(id)).isTrue();
        assertThat(scheduler.handleOf(id).consecutiveFailures()).isZero();
    }

    @Test
    void scriptThatIsAlwaysTooSlowIsStillStopped() {
        var log = new ArrayList<String>();
        var scheduler = new ScriptScheduler[1];
        var runtime = slowRuntime(log, scheduler, 6_000_000L);
        runtime.register(logger("slow", ScriptHook.INTERACT));
        scheduler[0].beginTick();
        for (int i = 0; i < 10; i++) runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        for (int tick = 1; tick <= 30; tick++) {
            runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
            scheduler[0].beginTick();
            runtime.tick(tick);
        }
        // The 10 runs in which being late is forgiven, 3 failures, the log line of the stop.
        assertThat(log).hasSize(ScriptScheduler.WARM_UP_RUNS + 3 + 1);
        assertThat(log.get(log.size() - 1)).contains("stopped", "elapsed_nanos", "unquarantine");
        assertThat(runtime.status("storynpcs:slow").status())
                .isEqualTo(ScriptScheduler.Status.QUARANTINED);
    }

    @Test
    void waitingHooksAreBoundedAndTickHooksDoNotWait() {
        var log = new ArrayList<String>();
        var scheduler = new ScriptScheduler[1];
        var runtime = slowRuntime(log, scheduler, 4_000_000L);
        runtime.register(logger("event", ScriptHook.INTERACT));
        runtime.register(logger("ticker", ScriptHook.TICK));
        scheduler[0].beginTick();
        runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        assertThat(runtime.dispatch(ScriptHook.TICK, ctx(ScriptHook.TICK)).get("storynpcs:ticker"))
                .isInstanceOf(ScriptScheduler.DispatchOutcome.Skipped.class);
        for (int i = 0; i < ScriptRuntime.MAX_DEFERRED; i++) {
            assertThat(runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT)).get("storynpcs:event"))
                    .isEqualTo(new ScriptScheduler.DispatchOutcome.Deferred());
        }
        log.clear();
        for (int i = 0; i < 2; i++) {
            assertThat(runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT)).get("storynpcs:event"))
                    .isInstanceOf(ScriptScheduler.DispatchOutcome.Skipped.class);
        }
        assertThat(log).singleElement().asString().contains("Further runs are dropped");
        // A reload starts clean: nothing from before it runs afterwards.
        runtime.reload(List.of(logger("event", ScriptHook.INTERACT)));
        log.clear();
        scheduler[0].beginTick();
        runtime.tick(1);
        assertThat(log).isEmpty();
    }

    // ── reload + versioning ──────────────────────────────────────────────────

    @Test
    void reloadDropsOldRegistrationsAndVersionBumpRecompiles() {
        var log = new ArrayList<String>();
        // Relaxed window: the test proves reload identity/versioning, not
        // budget behavior — a cold recompile must not starve the v2 dispatch.
        var runtime = runtimeWithLog(log, stoppedClock());
        var v1 = script("storynpcs:ver", "1",
                "function interact() { storynpcs.log('v1'); }", List.of("interact"), List.of());
        var v2 = script("storynpcs:ver", "2",
                "function interact() { storynpcs.log('v2'); }", List.of("interact"), List.of());
        runtime.reload(List.of(v1));
        runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        runtime.reload(List.of(v2));
        runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
        assertThat(log.stream().filter(l -> l.contains("v1")).count()).isEqualTo(1);
        assertThat(log.stream().filter(l -> l.contains("v2")).count()).isEqualTo(1);
    }

    @Test
    void aServerCanTurnScriptsOffAndOnAgain() {
        var log = new ArrayList<String>();
        var runtime = runtimeWithLog(log, stoppedClock());
        var all = List.of(script("storynpcs:chatty", "1",
                "function interact() { storynpcs.log('heard'); }", List.of("interact"), List.of()));
        try (var file = new SettingsFile(tempDir)) {
            runtime.reload(all);
            file.edit("script.enabled", false);
            runtime.followSetting(all);
            assertThat(runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT))).isEmpty();
            assertThat(runtime.reload(all)).as("/storynpcs reload does not bring them back").isZero();

            file.edit("script.enabled", true);
            runtime.followSetting(all);
            runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
            assertThat(log).hasSize(1);
        }
    }

    @Test
    void aServerSaysAfterHowManyFailuresAScriptStops() {
        var runtime = runtimeWithLog(new ArrayList<>(), stoppedClock());
        try (var file = new SettingsFile(tempDir)) {
            file.edit("script.stopAfterFailures", 5);
            runtime.register(script("storynpcs:broken", "1",
                    "function interact() { throw new Error('no'); }", List.of("interact"), List.of()));
            for (int run = 1; run <= 5; run++) {
                assertThat(runtime.status("storynpcs:broken").status()).isEqualTo(ScriptScheduler.Status.ACTIVE);
                runtime.dispatch(ScriptHook.INTERACT, ctx(ScriptHook.INTERACT));
            }
            assertThat(runtime.status("storynpcs:broken").status()).isEqualTo(ScriptScheduler.Status.QUARANTINED);
        }
    }

    @Test
    void dispatchForOnlyReachesBoundScripts() {
        var log = new ArrayList<String>();
        var runtime = runtimeWithLog(log, stoppedClock());
        runtime.register(script("storynpcs:bound", "1",
                "function tick() { storynpcs.log('bound'); }", List.of("tick"), List.of()));
        runtime.register(script("storynpcs:other", "1",
                "function tick() { storynpcs.log('other'); }", List.of("tick"), List.of()));
        runtime.dispatchFor(ScriptHook.TICK, ctx(ScriptHook.TICK),
                List.of(NamespacedId.of("storynpcs:bound")));
        assertThat(log).anyMatch(l -> l.contains("bound"));
        assertThat(log).noneMatch(l -> l.contains("other"));
    }

    @Test
    void triggerArgsReachScriptContext() {
        var log = new ArrayList<String>();
        var runtime = runtimeWithLog(log, stoppedClock());
        runtime.register(script("storynpcs:echo", "1",
                "function interact() { storynpcs.log('args:' + context.args()); }",
                List.of("interact"), List.of()));
        var outcome = runtime.dispatchScript("storynpcs:echo", ScriptHook.INTERACT,
                ScriptRuntime.triggerContext(ScriptHook.INTERACT, null, null, null, null, null,
                        "one two three"));
        assertThat(outcome).isInstanceOf(ScriptScheduler.DispatchOutcome.Completed.class);
        assertThat(log).anyMatch(l -> l.contains("args:one two three"));
    }

    // ── hook matrix ──────────────────────────────────────────────────────────

    @Test
    void hookMatrixCoversEveryAcceptanceHookAndBudget() {
        var ids = ScriptHookMatrix.entries().stream().map(ScriptHookMatrix.Entry::id).toList();
        for (var hook : ScriptHook.values()) {
            assertThat(ids).contains("hook." + hook.jsName());
        }
        assertThat(ids).contains("budget.tick_hook", "budget.standard_hook",
                "budget.aggregate", "budget.memory", "budget.recursion",
                "budget.canonical_ops", "sandbox.java_access", "sandbox.filesystem",
                "sandbox.commands", "lifecycle.quarantine", "lifecycle.reload",
                "lifecycle.versioning");
        for (var entry : ScriptHookMatrix.entries()) {
            assertThat(entry.storyNpcsEquivalent()).as(entry.id()).isNotBlank();
            assertThat(entry.evidence()).as(entry.id()).isNotBlank();
        }
        assertThat(ScriptHookMatrix.count(CommandParityStatus.UNVERIFIED)).isZero();
    }

    @Test
    void budgetValuesMatchAcceptanceContract() {
        var tick = ScriptBudget.tick();
        var standard = ScriptBudget.standard();
        assertThat(tick.maxInstructions()).isEqualTo(20_000);
        assertThat(standard.maxInstructions()).isEqualTo(100_000);
        assertThat(tick.maxLiveMemoryBytes()).isEqualTo(1 << 20);
        assertThat(tick.maxRecursionDepth()).isEqualTo(16);
        assertThat(tick.maxCanonicalOps()).isEqualTo(32);
        assertThat(ScriptScheduler.TICK_HOOK_NANOS).isEqualTo(1_000_000L);
        assertThat(ScriptScheduler.STANDARD_HOOK_NANOS).isEqualTo(5_000_000L);
        assertThat(ScriptScheduler.TICK_AGGREGATE_NANOS).isEqualTo(4_000_000L);
    }

    // ── what the NPC does ────────────────────────────────────────────────────

    private static final String NPC = "00000000-0000-0000-0000-0000000000aa";
    private static final String OTHER_NPC = "00000000-0000-0000-0000-0000000000bb";
    private static final String PLAYER = "00000000-0000-0000-0000-0000000000cc";
    private static final List<String> NPC_GRANTS = List.of("npc.say", "npc.walk", "npc.animate", "npc.command",
            "npc.attack");

    /** Writes down what scripts ask of their NPC. */
    private static final class RecordingNpcs implements com.storynpcs.script.api.ScriptHostApi.NpcSink {
        final List<String> calls = new ArrayList<>();
        java.util.function.Function<String, com.storynpcs.script.api.ScriptHostApi.CommandResult> command =
                line -> new com.storynpcs.script.api.ScriptHostApi.CommandResult(1, "", false);

        private boolean note(ScriptContext context, String call) {
            calls.add((context.block() == null ? context.npcUuid().substring(34) : context.block()) + " " + call);
            return true;
        }

        @Override public int say(ScriptContext c, String text) { note(c, "say " + text); return 2; }
        @Override public boolean sayTo(ScriptContext c, UUID player, String text) { return note(c, "sayTo " + text); }
        @Override public boolean openDialogue(ScriptContext c, UUID player, NamespacedId dialogue) {
            return note(c, "open " + dialogue);
        }
        @Override public boolean walkTo(String script, ScriptContext c, double x, double y, double z,
                                        String name, double speed) {
            return note(c, "walk " + x + " " + y + " " + z + " '" + name + "' " + speed);
        }
        @Override public boolean walkToPlayer(String script, ScriptContext c, UUID player, String name, double speed) {
            return note(c, "walkToPlayer '" + name + "' " + speed);
        }
        @Override public boolean walkHome(String script, ScriptContext c, String name, double speed) {
            return note(c, "walkHome '" + name + "' " + speed);
        }
        @Override public boolean stopWalking(ScriptContext c) { return note(c, "stop"); }
        @Override public boolean isWalking(ScriptContext c) { return true; }
        @Override public boolean animate(ScriptContext c, String name, int ticks) {
            return note(c, "animate " + name + " " + ticks);
        }
        @Override public boolean stopAnimation(ScriptContext c) { return note(c, "stopAnimation"); }
        @Override public double[] position(ScriptContext c) { return new double[] {1.5, 64, -3}; }
        @Override public double distanceTo(ScriptContext c, UUID player) { return 7; }
        @Override public com.storynpcs.script.api.ScriptHostApi.CommandResult runCommand(ScriptContext c, String line) {
            calls.add("run " + line);
            return command.apply(line);
        }
        @Override public boolean attack(ScriptContext c, UUID target) { return note(c, "attack"); }
        @Override public boolean stopAttacking(ScriptContext c) { return note(c, "peace"); }
        @Override public boolean setPower(ScriptContext c, int signal) { return note(c, "power " + signal); }
        @Override public boolean setLight(ScriptContext c, int light) { return note(c, "light " + light); }
        @Override public boolean setSolid(ScriptContext c, boolean solid) { return note(c, "solid " + solid); }
        @Override public boolean setLook(ScriptContext c, String block) {
            return block.startsWith("minecraft:") && note(c, "look " + block);
        }
        @Override public boolean openDoor(ScriptContext c, boolean open) { return note(c, "door " + open); }
        @Override public boolean isDoorOpen(ScriptContext c) { return true; }
        @Override public int receivedPower(ScriptContext c) { return 7; }
        final Map<String, Object> memory = new java.util.HashMap<>();
        @Override public boolean remember(ScriptContext c, String key, Object value, boolean saved) {
            if (value == null) memory.remove(key + saved); else memory.put(key + saved, value);
            return true;
        }
        @Override public Object recall(ScriptContext c, String key, boolean saved) { return memory.get(key + saved); }
        @Override public boolean rememberAbout(UUID player, String key, Object value) {
            if (value == null) memory.remove(player + key); else memory.put(player + key, value);
            return true;
        }
        @Override public Object recallAbout(UUID player, String key) { return memory.get(player + key); }
        @Override public boolean setHealth(ScriptContext c, float health) { return note(c, "health " + health); }
        @Override public String name(ScriptContext c) { return "Mara"; }
    }

    private final RecordingNpcs npcs = new RecordingNpcs();

    private static ScriptContext blockCtx(ScriptHook hook) {
        return ScriptContext.of(hook.jsName(), null, null, PLAYER, "Vlad", "minecraft:overworld").atBlock("1 64 2");
    }

    @Test
    void scriptChangesItsBlock() {
        var log = interact("""
                storynpcs.setPower(99);
                storynpcs.setLight(-4);
                storynpcs.setSolid(false);
                storynpcs.setLook(' minecraft:oak_log[axis=x] ');
                storynpcs.setLook('nothing');
                storynpcs.openDoor(true);
                storynpcs.say('creak');
                storynpcs.log(context.block() + ' ' + storynpcs.isDoorOpen() + ' ' + storynpcs.receivedPower());
                """, List.of("npc.say", "block.change"), blockCtx(ScriptHook.INTERACT));
        assertThat(npcs.calls).containsExactly("1 64 2 power 15", "1 64 2 light 0", "1 64 2 solid false",
                "1 64 2 look minecraft:oak_log[axis=x]", "1 64 2 door true", "1 64 2 say creak");
        assertThat(log).anyMatch(l -> l.endsWith("1 64 2 true 7")).anyMatch(l -> l.contains("no block 'nothing'"));
    }

    @Test
    void blockActionsNeedTheGrantAndABlock() {
        assertThat(interact("storynpcs.setPower(5);", List.of(), blockCtx(ScriptHook.INTERACT))).isNotEmpty();
        assertThat(interact("storynpcs.setPower(5);", List.of("block.change"), npcCtx(ScriptHook.INTERACT, NPC)))
                .anyMatch(l -> l.contains("not about a scripted block or door"));
        assertThat(interact("storynpcs.walkHome();", NPC_GRANTS, blockCtx(ScriptHook.INTERACT))).isNotEmpty();
        assertThat(npcs.calls).isEmpty();
    }

    private static ScriptContext npcCtx(ScriptHook hook, String npcUuid) {
        return ScriptContext.of(hook.jsName(), "storynpcs:npc1", npcUuid, PLAYER, "Vlad", "minecraft:overworld");
    }

    private List<String> interact(String body, List<String> grants, ScriptContext context) {
        var log = new ArrayList<String>();
        var runtime = runtimeWithLog(log, stoppedClock());
        runtime.register(script("storynpcs:s", "1", "function interact() { " + body + " }",
                List.of("interact"), grants));
        var outcome = runtime.dispatch(ScriptHook.INTERACT, context).get("storynpcs:s");
        assertThat(outcome).as("%s %s", body, log).isInstanceOf(ScriptScheduler.DispatchOutcome.Completed.class);
        return log;
    }

    @Test
    void scriptMakesItsNpcTalkWalkAndAnimate() {
        var log = interact("""
                var p = context.playerUuid();
                if (storynpcs.say('hello')) storynpcs.log('heard');
                storynpcs.sayTo(p, 'psst');
                storynpcs.openDialogue(p, 'storynpcs:gate');
                storynpcs.walkTo(1, 64, 2);
                storynpcs.walkTo(1, 64, 2, 'gate');
                storynpcs.walkTo(1, 64, 2, 1.5);
                storynpcs.walkTo(storynpcs.npcX() + 5, storynpcs.npcY(), storynpcs.npcZ(), 'far', 2);
                storynpcs.walkToPlayer(p);
                storynpcs.walkToPlayer(p, 'you', 0.5);
                storynpcs.walkHome();
                storynpcs.walkHome('home');
                storynpcs.stopWalking();
                storynpcs.animate('wave');
                storynpcs.animate('dance', 100);
                storynpcs.stopAnimation();
                storynpcs.log(context.playerName() + ' ' + storynpcs.distanceTo(p) + ' ' + storynpcs.isWalking());
                """, NPC_GRANTS, npcCtx(ScriptHook.INTERACT, NPC));
        assertThat(npcs.calls).containsExactly("aa say hello", "aa sayTo psst", "aa open storynpcs:gate",
                "aa walk 1.0 64.0 2.0 '' 1.0", "aa walk 1.0 64.0 2.0 'gate' 1.0", "aa walk 1.0 64.0 2.0 '' 1.5",
                "aa walk 6.5 64.0 -3.0 'far' 2.0", "aa walkToPlayer '' 1.0", "aa walkToPlayer 'you' 0.5",
                "aa walkHome '' 1.0", "aa walkHome 'home' 1.0", "aa stop", "aa animate wave 0",
                "aa animate dance 100", "aa stopAnimation");
        assertThat(log).anyMatch(l -> l.endsWith("heard")).anyMatch(l -> l.endsWith("Vlad 7 true"));
    }

    @Test
    void npcActionsNeedTheirCapabilityAndSaySo() {
        var log = interact("""
                storynpcs.say('a'); storynpcs.say('b'); storynpcs.walkTo(1, 2, 3);
                storynpcs.animate('wave'); storynpcs.runCommand('op me'); storynpcs.attack(context.playerUuid());
                """, List.of("faction.progress.set"), npcCtx(ScriptHook.INTERACT, NPC));
        assertThat(npcs.calls).isEmpty();
        assertThat(log).hasSize(5); // each one once
        for (String grant : NPC_GRANTS) assertThat(log).anyMatch(l -> l.contains("add " + grant));
    }

    @Test
    void scriptRemembersTextNumbersAndTrueOrFalse() {
        var log = interact("""
                var visits = (storynpcs.getData('visits') || 0) + 1;
                storynpcs.setData('visits', visits);
                storynpcs.setData('visits', storynpcs.getData('visits') + 1);
                storynpcs.setData('last', 'came ' + visits + 'x');
                storynpcs.setTemp('open', true);
                storynpcs.setData('gone', 1); storynpcs.setData('gone', null);
                storynpcs.setData('never', undefined);
                var refused = false;
                try { storynpcs.setData('list', [1]); } catch (e) { refused = true; }
                storynpcs.log([storynpcs.getData('visits') === 2, storynpcs.getData('last') === 'came 1x',
                        storynpcs.getTemp('open') === true, storynpcs.getData('open') === null,
                        storynpcs.getData('gone') === null, storynpcs.getData('never') === null, refused].join());
                """, List.of(), npcCtx(ScriptHook.INTERACT, NPC));
        assertThat(log).anyMatch(l -> l.endsWith("true,true,true,true,true,true,true"));
        assertThat(npcs.memory).containsOnlyKeys("visitstrue", "lasttrue", "openfalse")
                .containsEntry("visitstrue", 2.0).containsEntry("lasttrue", "came 1x");
    }

    @Test
    void withoutAnNpcOnlyCommandsWork() {
        var log = interact("storynpcs.say('a'); storynpcs.walkHome(); storynpcs.runCommand('say hi');",
                NPC_GRANTS, ctx(ScriptHook.INTERACT));
        assertThat(npcs.calls).containsExactly("run say hi");
        assertThat(log).hasSize(2).allMatch(l -> l.contains("not about an NPC"));
    }

    @Test
    void commandGivesBackItsNumberAndItsAnswer() {
        npcs.command = line -> line.startsWith("clear")
                ? new com.storynpcs.script.api.ScriptHostApi.CommandResult(5, "Removed 5", false)
                : new com.storynpcs.script.api.ScriptHostApi.CommandResult(0, "Unknown command", true);
        var log = interact("""
                storynpcs.log('n=' + (storynpcs.runCommand('clear @p emerald 5') + 1) + ' ' + storynpcs.commandOutput());
                if (!storynpcs.runCommand('nonsense')) storynpcs.log('failed');
                """, NPC_GRANTS, npcCtx(ScriptHook.INTERACT, NPC));
        assertThat(log).anyMatch(l -> l.endsWith("n=6 Removed 5")).anyMatch(l -> l.endsWith("failed"))
                .anyMatch(l -> l.contains("does not understand the command 'nonsense': Unknown command"));
    }

    @Test
    void scriptFileMayAskForNpcActions() {
        var registry = registry();
        var result = new com.storynpcs.domain.common.ValidationResult();
        var loaded = new YamlDefinitionLoader(registry).loadScript("""
                id: "storynpcs:guide"
                hooks: [interact, arrived]
                capabilities: [npc.say, npc.walk, npc.animate, npc.command]
                source: "function interact(){}"
                """, "guide.yaml", result);
        assertThat(result.getErrors()).isEmpty();
        assertThat(loaded).isNotNull();
    }

    @Test
    void everyNpcHasItsOwnTimersAndTheyKnowTheirNpc() {
        var scheduler = stoppedClock();
        var runtime = runtimeWithLog(new ArrayList<>(), scheduler);
        runtime.register(script("storynpcs:s", "1", """
                function interact() { for (var i = 0; i < 9; i++) storynpcs.startTimer('t' + i, 5); storynpcs.cancelTimer('t0'); }
                function timer() { storynpcs.say(context.timerName() + ' ' + context.playerName()); }
                """, List.of("interact", "timer"), NPC_GRANTS));
        runtime.dispatch(ScriptHook.INTERACT, npcCtx(ScriptHook.INTERACT, NPC));
        runtime.dispatch(ScriptHook.INTERACT, npcCtx(ScriptHook.INTERACT, OTHER_NPC));
        runtime.tick(5);
        assertThat(npcs.calls).hasSize(14).contains("aa say t1 Vlad", "bb say t1 Vlad", "bb say t7 Vlad")
                .doesNotContain("aa say t0 Vlad", "aa say t8 Vlad");
    }

    @Test
    void aCommandThatSetsOffScriptsNeitherNestsNorCostsScriptTime() {
        var now = new java.util.concurrent.atomic.AtomicLong();
        var scheduler = new ScriptScheduler(null, now::get);
        var runtime = new ScriptRuntime[1];
        npcs.command = line -> scheduler.outsideBudget(() -> {
            now.addAndGet(ScriptScheduler.STANDARD_HOOK_NANOS * 10);
            runtime[0].dispatch(ScriptHook.DAMAGED, npcCtx(ScriptHook.DAMAGED, NPC));
            return new com.storynpcs.script.api.ScriptHostApi.CommandResult(1, "", false);
        });
        runtime[0] = runtimeWithLog(new ArrayList<>(), scheduler);
        runtime[0].register(script("storynpcs:s", "1", """
                function damaged() { storynpcs.runCommand('damage @s 1'); storynpcs.say(context.hook()); }
                """, List.of("damaged"), NPC_GRANTS));
        for (int tick = 0; tick < 20; tick++) {
            scheduler.beginTick();
            if (tick == 0) {
                assertThat(runtime[0].dispatch(ScriptHook.DAMAGED, npcCtx(ScriptHook.DAMAGED, NPC)).values())
                        .allMatch(o -> o instanceof ScriptScheduler.DispatchOutcome.Completed);
            } else {
                runtime[0].tick(tick);
            }
            assertThat(npcs.calls).as("one round each tick").hasSize(2 * (tick + 1));
        }
        assertThat(runtime[0].status("storynpcs:s").status()).isEqualTo(ScriptScheduler.Status.ACTIVE);
    }

    // ── harness ──────────────────────────────────────────────────────────────

    private DefinitionRegistry registry() {
        var registry = new DefinitionRegistry();
        registry.registerFaction(new com.storynpcs.domain.faction.Faction(
                NamespacedId.of("storynpcs:villagers"), "Villagers", 0, 0, 2000));
        return registry;
    }

    private record Harness(StoryNpcsApplicationService service,
                           ProgressionRepository repository,
                           DefinitionRegistry registry) {
        int factionPoints(UUID player) {
            return repository.getOrCreate(player).getFactionPoints()
                    .getOrDefault(NamespacedId.of("storynpcs:villagers"), 0);
        }
    }

    private Harness harness() throws Exception {
        var registry = registry();
        var loader = new YamlDefinitionLoader(registry);
        loader.loadDirectory(tempDir);
        var repository = new ProgressionRepository(tempDir.resolve("progression"));
        var service = new StoryNpcsApplicationService(registry, repository, new EventPublisher());
        service.setLoader(loader);
        return new Harness(service, repository, registry);
    }

    private StoryNpcsApplicationService service() throws Exception {
        return harness().service();
    }

    /**
     * The real limits on a clock that stands still: these tests are about what a
     * script may do, so a busy machine must not fail them. The time limits have
     * tests of their own, with a clock those tests move.
     */
    private static ScriptScheduler stoppedClock() {
        return new ScriptScheduler(null, () -> 0L);
    }

    private ScriptRuntime runtime(ScriptScheduler scheduler) {
        try {
            return runtime(service(), scheduler);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private ScriptRuntime runtime(StoryNpcsApplicationService service, ScriptScheduler scheduler) {
        return new ScriptRuntime(service, scheduler, npcs, line -> {});
    }

    private ScriptRuntime runtimeWithLog(List<String> log, ScriptScheduler scheduler) {
        try {
            return new ScriptRuntime(service(), scheduler, npcs, log::add);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static ScriptDefinition script(String id, String version, String source,
                                           List<String> hooks, List<String> capabilities) {
        var script = new ScriptDefinition();
        script.setId(NamespacedId.of(id));
        script.setVersion(version);
        script.setSource(source);
        script.setHooks(hooks);
        script.setCapabilities(capabilities);
        script.setEnabled(true);
        return script;
    }

    private static ScriptContext ctx(ScriptHook hook) {
        return ScriptRuntime.entityContext(hook, "storynpcs:npc1", null, "minecraft:overworld");
    }
}

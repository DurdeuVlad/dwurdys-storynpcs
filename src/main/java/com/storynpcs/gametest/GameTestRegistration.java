package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** Registers every method marked {@link GameTest}, and only when the game runs tests. */
public final class GameTestRegistration {

    private static final List<Class<?>> SUITES = List.of(
            StoryNpcsGameTests.class, StoryNpcsGameplayGameTests.class, StoryNpcsLiveBenchmark.class,
            SpawnerOwnershipGameTests.class, CnpcImportGameTests.class, DoorGameTests.class, WorkGameTests.class,
            AnimationGameTests.class, BlockGameTests.class, JobGameTests.class, SceneGameTests.class,
            ScriptGameTests.class, WorldEditorGameTests.class, PartyGameTests.class,
            QuestGuideGameTests.class, PatrolGameTests.class, ZoneGameTests.class, RegionGameTests.class,
            BossGameTests.class, CookGameTests.class, IntegrationGameTests.class,
            QuestStepGameTests.class, EncounterGameTests.class, BoardGameTests.class, EventGameTests.class,
            TitleGameTests.class, BossLogGameTests.class, RankingGameTests.class, CoinGameTests.class,
            AuctionGameTests.class, SmithGameTests.class, DungeonGameTests.class,
            RoutineGameTests.class, CheckGameTests.class, SiteGameTests.class);

    private GameTestRegistration() {}

    public static void register(IEventBus modEventBus) {
        if (!GameTestHooks.isGametestEnabled()) {
            return;
        }
        modEventBus.addListener((RegisterEvent event) -> event.register(Registries.TEST_FUNCTION, helper ->
                tests().forEach((id, method) -> helper.register(id, run(method)))));
        modEventBus.addListener(GameTestRegistration::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Map<String, Holder<TestEnvironmentDefinition<?>>> batches = new HashMap<>();
        tests().forEach((id, method) -> {
            GameTest test = method.getAnnotation(GameTest.class);
            var batch = batches.computeIfAbsent(test.batch(), name -> event.registerEnvironment(modId(name)));
            event.registerTest(id, new FunctionGameTestInstance(
                    ResourceKey.create(Registries.TEST_FUNCTION, id),
                    new TestData<>(batch, modId(test.template()), test.timeoutTicks(), 0, true)));
        });
    }

    private static Map<Identifier, Method> tests() {
        Map<Identifier, Method> tests = new LinkedHashMap<>();
        for (Class<?> suite : SUITES) {
            for (Method method : suite.getDeclaredMethods()) {
                if (method.isAnnotationPresent(GameTest.class)) {
                    tests.put(modId(method.getName().toLowerCase(Locale.ROOT)), method);
                }
            }
        }
        return tests;
    }

    private static Consumer<GameTestHelper> run(Method method) {
        return helper -> {
            cleanupAfter(helper, method);
            try {
                method.invoke(null, helper);
            } catch (InvocationTargetException failure) {
                if (failure.getCause() instanceof RuntimeException cause) throw cause;
                if (failure.getCause() instanceof Error cause) throw cause;
                throw new IllegalStateException(failure.getCause());
            } catch (IllegalAccessException impossible) {
                throw new IllegalStateException(impossible);
            }
        };
    }

    private static void cleanupAfter(GameTestHelper helper, Method test) {
        String batch = test.getAnnotation(GameTest.class).batch();
        for (Method cleanup : test.getDeclaringClass().getDeclaredMethods()) {
            AfterBatch after = cleanup.getAnnotation(AfterBatch.class);
            if (after == null || !after.batch().equals(batch)) continue;
            helper.testInfo.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo test) {}
                @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { clean(test); }
                @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { clean(test); }
                @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo copy, GameTestRunner runner) {}

                private void clean(GameTestInfo test) {
                    try {
                        cleanup.invoke(null, test.getLevel());
                    } catch (ReflectiveOperationException failure) {
                        throw new IllegalStateException(failure);
                    }
                }
            });
        }
    }

    private static Identifier modId(String path) {
        return Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, path);
    }
}

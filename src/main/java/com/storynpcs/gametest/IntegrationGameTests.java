package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.integration.Integration;
import com.storynpcs.integration.Integrations;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.service.QuestProgressionMutationRequest;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Conditions, quest steps and rewards of another mod, with a stand-in for Lifepath. Its level in a skill is
 * the experience level of the player. The real Lifepath is tried on a server by hand.
 */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IntegrationGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final String BATCH = "integrations";
    private static final String MINING = "lifepath:mining";

    private IntegrationGameTests() {}

    private static final class StandIn implements Integration {
        private final List<String> given = new ArrayList<>();

        @Override
        public int measure(ServerPlayer player, OutsideKind kind, String target) {
            if (target.equals("lifepath:broken")) throw new IllegalStateException("as if the other mod had failed");
            return switch (kind.id()) {
                case "lifepath:skill_level" -> target.equals(MINING) ? player.experienceLevel : 0;
                case "lifepath:species" -> target.equals("lifepath:elf") ? 1 : 0;
                default -> 0;
            };
        }

        @Override
        public List<EditorCatalog.Entry> choices(OutsideKind kind) {
            return List.of(new EditorCatalog.Entry(MINING, "Mining"));
        }

        @Override
        public Component name(OutsideKind kind, String target) { return Component.literal("Mining"); }

        @Override
        public void give(ServerPlayer player, OutsideKind kind, String target, int amount) {
            given.add(player.getUUID() + " " + kind.id() + " " + target + " " + amount);
        }

        private List<String> givenTo(ServerPlayer player) {
            String start = player.getUUID() + " ";
            return given.stream().filter(line -> line.startsWith(start)).map(line -> line.substring(start.length())).toList();
        }
    }

    @AfterBatch(batch = BATCH)
    public static void theModIsGoneAgain(ServerLevel level) {
        StoryNpcsAccess.mod(level).getIntegrations().replace(OutsideMod.LIFEPATH, null);
    }

    /** One test, since it changes what the whole server has installed. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = BATCH)
    public static void conditionsStepsAndRewardsOfAnotherMod(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        Integrations mods = mod.getIntegrations();
        ServerPlayer player = player(helper);
        DialogueCondition level = DialogueCondition.outside("lifepath:skill_level", MINING, ">=", "3");
        DialogueCondition elf = DialogueCondition.outside("lifepath:species", "lifepath:elf", "==", "");
        DialogueCondition noDwarf = DialogueCondition.outside("lifepath:species", "lifepath:dwarf", "!=", "");

        mods.replace(OutsideMod.LIFEPATH, null);
        for (DialogueCondition condition : List.of(level, elf, noDwarf)) {
            helper.assertFalse(meets(mod, player, condition), "nothing is met without the mod");
        }
        NamespacedId unpaid = quest(helper, mod, "unpaid", new QuestObjective("a", QuestObjective.Type.CUSTOM, "a", 1));
        start(helper, mod, player, unpaid);
        mod.getApplicationService().completeQuest(player.getUUID(), unpaid);
        helper.assertTrue(completed(mod, player, unpaid), "a reward that nobody can give does not keep a quest open");

        StandIn lifepath = new StandIn();
        mods.replace(OutsideMod.LIFEPATH, lifepath);
        helper.assertFalse(meets(mod, player, level), "level 0 is not 3");
        helper.assertTrue(meets(mod, player, elf) && meets(mod, player, noDwarf), "an elf, and no dwarf");
        helper.assertFalse(meets(mod, player, DialogueCondition.outside("lifepath:species", "lifepath:broken", "==", "")),
                "a failure of the other mod is no yes");
        helper.assertTrue(meets(mod, player, elf), "and does not end the rest");

        ServerSettings.LIFEPATH_ENABLED.set(false);
        try {
            helper.assertFalse(meets(mod, player, elf) || meets(mod, player, noDwarf), "switched off, nothing is met");
            helper.assertTrue(mods.catalog(10).containsKey("storynpcs:mod")
                            && mods.catalog(10).keySet().stream().noneMatch(kind -> kind.startsWith("lifepath:")),
                    "editors offer only what works, got " + mods.catalog(10).keySet());
        } finally {
            ServerSettings.LIFEPATH_ENABLED.set(true);
        }

        QuestObjective learn = new QuestObjective("learn", QuestObjective.Type.CUSTOM, MINING, 3);
        learn.setCustomType("lifepath:skill_level");
        QuestObjective twice = new QuestObjective("twice", QuestObjective.Type.CUSTOM, "lifepath:specialist", 2);
        twice.setCustomType("lifepath:specialization");
        NamespacedId quest = quest(helper, mod, "apprentice", learn, twice);
        start(helper, mod, player, quest);
        player.setExperienceLevels(2);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(count(mod, player, quest, "learn") == 2, "two of three levels"))
                .thenExecute(() -> player.setExperienceLevels(1))
                .thenExecuteAfter(25, () -> {
                    helper.assertTrue(count(mod, player, quest, "learn") == 2, "a lost level does not take a step back");
                    player.setExperienceLevels(50);
                })
                .thenWaitUntil(() -> helper.assertTrue(count(mod, player, quest, "learn") == 3, "three of three levels"))
                .thenExecute(() -> {
                    OutsideKind kind = OutsideMod.kind("lifepath:specialization").orElseThrow();
                    mods.count(player, kind, "lifepath:something_else"::equals, 1);
                    helper.assertTrue(count(mod, player, quest, "twice") == 0, "another target does not count");
                    mods.count(player, kind, "lifepath:specialist"::equals, 1);
                    helper.assertFalse(completed(mod, player, quest), "one of two");
                    mods.count(player, kind, "lifepath:specialist"::equals, 1);
                    helper.assertTrue(completed(mod, player, quest), "every step is done");
                    helper.assertTrue(lifepath.givenTo(player).equals(List.of("lifepath:skill_xp " + MINING + " 100")),
                            "the reward comes once, got " + lifepath.givenTo(player));
                    player.getServer().getPlayerList().remove(player);
                }).thenSucceed();
    }

    private static boolean meets(StoryNpcs mod, ServerPlayer player, DialogueCondition condition) {
        return mod.getApplicationService().meetsConditions(player.getUUID(), List.of(condition));
    }

    private static NamespacedId quest(GameTestHelper helper, StoryNpcs mod, String name, QuestObjective... steps) {
        Quest quest = new Quest(NamespacedId.of("storynpcs:test/outside_" + name), name);
        quest.setObjectives(List.of(steps));
        QuestReward reward = new QuestReward(QuestReward.Type.CUSTOM, MINING, 100);
        reward.setCustomType("lifepath:skill_xp");
        QuestReward unknown = new QuestReward(QuestReward.Type.CUSTOM, "lifepath:nothing_like_this", 100);
        unknown.setCustomType("lifepath:skill_xp");
        quest.setRewards(List.of(reward, unknown));
        var saved = mod.getApplicationService().saveQuest(quest);
        helper.assertFalse(saved.hasErrors(), "the quest should save: " + saved.getErrors());
        return quest.getId();
    }

    private static void start(GameTestHelper helper, StoryNpcs mod, ServerPlayer player, NamespacedId quest) {
        var service = mod.getApplicationService();
        var result = service.mutateQuestProgression(QuestProgressionMutationRequest.start("system", null,
                player.getUUID(), quest, service.currentQuestProgressionRevision(player.getUUID()), UUID.randomUUID()));
        helper.assertTrue(result.applied(), "the quest should start: " + result.diagnostics().getErrors());
    }

    private static QuestProgressState state(StoryNpcs mod, ServerPlayer player, NamespacedId quest) {
        return mod.getProgressionRepository().getOrCreate(player.getUUID()).peekQuestState(quest);
    }

    private static int count(StoryNpcs mod, ServerPlayer player, NamespacedId quest, String step) {
        return state(mod, player, quest).getObjectiveCounts().getOrDefault(step, 0);
    }

    private static boolean completed(StoryNpcs mod, ServerPlayer player, NamespacedId quest) {
        return state(mod, player, quest).getStatus() == QuestProgressState.Status.COMPLETED;
    }

    @SuppressWarnings("removal")
    private static ServerPlayer player(GameTestHelper helper) { return helper.makeMockServerPlayerInLevel(); }
}

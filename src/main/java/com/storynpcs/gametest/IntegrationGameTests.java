package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.ability.AbilityTrigger;
import com.storynpcs.domain.ability.AbilityType;
import com.storynpcs.domain.ability.NpcAbility;
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossAttackType;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.boss.BossPhase;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.role.trainer.Lesson;
import com.storynpcs.domain.role.trainer.TrainerRole;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.integration.Integration;
import com.storynpcs.integration.Integrations;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.runtime.trainer.Lessons;
import com.storynpcs.service.QuestProgressionMutationRequest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Conditions, quest steps and rewards of another mod, with a stand-in for Lifepath. Its level in a skill is
 * the experience level of the player. The same for the spells of NPCs. The real mods are tried on a server by hand.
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
        public boolean canGive(ServerPlayer player, OutsideKind kind, String target, int amount) {
            return player.experienceLevel < 100;
        }

        @Override
        public void give(ServerPlayer player, OutsideKind kind, String target, int amount) {
            if (amount == 666) throw new IllegalStateException("as if the other mod had failed");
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

    /** Casts "quick" at once and "slow" within ten ticks. */
    private static final class Magic implements Integration, Integration.Spells {
        private final List<String> cast = new ArrayList<>();
        private int left;
        private int broken;

        @Override
        public int measure(ServerPlayer player, OutsideKind kind, String target) { return 0; }

        @Override
        public List<EditorCatalog.Entry> choices(OutsideKind kind) { return List.of(); }

        @Override
        public Component name(OutsideKind kind, String target) { return Component.literal(target); }

        @Override
        public Integration.Spells spells() { return this; }

        @Override
        public int start(StoryNpcEntity npc, LivingEntity target, String spell, int level) {
            if (spell.endsWith("never")) return -1;
            if (left > 0) cast.add("two at once");
            cast.add(spell.substring(spell.indexOf(':') + 1) + " " + level);
            left = spell.endsWith("slow") ? 10 : 0;
            return left;
        }

        @Override
        public boolean tick(StoryNpcEntity npc, LivingEntity target) { return left > 0 && --left > 0; }

        @Override
        public void stop(StoryNpcEntity npc) {
            if (left > 0) broken++;
            left = 0;
        }
    }

    @AfterBatch(batch = "spells")
    public static void theMagicIsGoneAgain(ServerLevel level) {
        StoryNpcsAccess.mod(level).getIntegrations().replace(OutsideMod.IRONS_SPELLS, null);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "spells")
    public static void npcCastsItsSpellsInTurnUntilTheFightIsOver(GameTestHelper helper) {
        Integrations mods = StoryNpcsAccess.mod(helper.getLevel()).getIntegrations();
        mods.replace(OutsideMod.IRONS_SPELLS, null);
        Magic magic = new Magic();
        WorkGameTests.ground(helper);
        StoryNpcEntity mage = WorkGameTests.npc(helper, "mage", casterPlace(helper), def -> {
            def.getStats().setAttackDamage(0);
            def.setAbilities(List.of(spell("never", 9), spell("slow", 3), spell("quick", 2)));
        });
        Mob foe = foe(helper);
        foe.setInvulnerable(true);
        ServerPlayer player = WorkGameTests.onlooker(helper);
        mage.getThreatManager().addThreat(foe.getUUID(), 100_000);
        helper.startSequence()
                .thenExecuteAfter(40, () -> {
                    helper.assertFalse(mage.spellcasting().isCasting(), "no spells without the mod");
                    mods.replace(OutsideMod.IRONS_SPELLS, magic);
                })
                .thenWaitUntil(() -> helper.assertTrue(magic.cast.size() >= 4, "it casts, so far " + magic.cast))
                .thenExecute(() -> helper.assertTrue(magic.cast.subList(0, 4).stream().sorted().toList()
                        .equals(List.of("quick 2", "quick 2", "slow 3", "slow 3")) && !magic.cast.contains("two at once"),
                        "one at a time, each in turn, got " + magic.cast))
                .thenExecute(() -> ServerSettings.IRONS_SPELLS_ENABLED.set(false))
                .thenExecuteAfter(15, magic.cast::clear)
                .thenExecuteAfter(60, () -> {
                    ServerSettings.IRONS_SPELLS_ENABLED.set(true);
                    helper.assertTrue(magic.cast.isEmpty(), "switched off, it casts nothing, got " + magic.cast);
                    magic.broken = 0;
                })
                .thenWaitUntil(() -> helper.assertTrue(magic.left > 4, "a slow spell runs"))
                .thenExecute(() -> {
                    helper.assertTrue(mage.spellcasting().isCasting(), "it is casting");
                    foe.discard();
                })
                .thenExecuteAfter(2, () -> {
                    helper.assertFalse(mage.spellcasting().isCasting(), "nobody is left to cast at");
                    helper.assertTrue(magic.broken == 1, "the spell was broken off once, got " + magic.broken);
                    helper.assertTrue(mage.spellcasting().wasBrokenOff(), "and the mage tells so");
                    mage.discard();
                    WorkGameTests.leave(player);
                })
                .thenSucceed();
    }

    @AfterBatch(batch = "boss_spells")
    public static void theMagicOfTheBossIsGoneAgain(ServerLevel level) { theMagicIsGoneAgain(level); }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "boss_spells")
    public static void aBossCastsOnlyInThePhaseWithTheSpell(GameTestHelper helper) {
        Integrations mods = StoryNpcsAccess.mod(helper.getLevel()).getIntegrations();
        Magic magic = new Magic();
        mods.replace(OutsideMod.IRONS_SPELLS, null);
        WorkGameTests.ground(helper);
        StoryNpcEntity boss = WorkGameTests.npc(helper, "boss_mage", casterPlace(helper), def -> {
            def.getStats().setAttackDamage(0);
            def.setBoss(fightWithASpell());
        });
        Mob foe = foe(helper);
        foe.setInvulnerable(true);
        ServerPlayer player = WorkGameTests.onlooker(helper);
        boss.getThreatManager().addThreat(foe.getUUID(), 100_000);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(boss.bossBattle().isRunning(), "the fight begins"))
                .thenExecute(() -> helper.assertTrue(boss.bossBattle().goTo(2), "the second phase"))
                .thenExecuteAfter(40, () -> {
                    helper.assertFalse(boss.bossBattle().holdsStill(), "without the mod it does not even try");
                    boss.bossBattle().goTo(1);
                    mods.replace(OutsideMod.IRONS_SPELLS, magic);
                })
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(magic.cast.isEmpty(), "no spell in the first phase, got " + magic.cast);
                    boss.bossBattle().goTo(2);
                })
                .thenWaitUntil(() -> helper.assertTrue(magic.left > 4, "it casts in the second phase"))
                .thenExecute(() -> {
                    helper.assertTrue(magic.cast.equals(List.of("slow 4")), "at its level, got " + magic.cast);
                    helper.assertTrue(boss.bossBattle().holdsStill(), "and stands still while it casts");
                    magic.broken = 0;
                    boss.bossBattle().goTo(1);
                    helper.assertTrue(magic.broken == 1 && !boss.spellcasting().isCasting(), "a new phase breaks it off");
                    boss.discard();
                    foe.discard();
                    WorkGameTests.leave(player);
                })
                .thenSucceed();
    }

    /** Nothing in the first phase; in the second a slow spell with half a second to get ready. */
    private static BossFight fightWithASpell() {
        BossAttack spell = new BossAttack(BossAttackType.SPELL);
        spell.setSpell("irons_spellbooks:slow");
        spell.setSpellLevel(4);
        spell.setWarningTicks(10);
        BossPhase second = new BossPhase();
        second.setBelowHealthPercent(50);
        second.setShieldSeconds(0);
        second.setPauseTicks(5);
        second.setAttacks(List.of(spell));
        BossFight fight = new BossFight();
        fight.setPhases(List.of(new BossPhase(), second));
        return fight;
    }

    /**
     * Caster and target both stand in the chunk of the test, since others may not tick, and on the side of it that is
     * away from the template: the game puts barriers around that, which nobody sees through.
     */
    private static BlockPos casterPlace(GameTestHelper helper) {
        return new BlockPos(2, 1, (helper.absolutePos(BlockPos.ZERO).getZ() & 15) < 8 ? 13 : 2);
    }

    private static Mob foe(GameTestHelper helper) {
        Mob foe = helper.spawnWithNoFreeWill(EntityType.HUSK, BlockPos.ZERO);
        foe.moveTo(Vec3.atBottomCenterOf(WorkGameTests.at(helper, casterPlace(helper).east(6))));
        return foe;
    }

    private static NpcAbility spell(String name, int level) {
        NpcAbility spell = new NpcAbility(AbilityType.SPELL, AbilityTrigger.UPDATE);
        spell.setSpell("irons_spellbooks:" + name);
        spell.setLevel(level);
        spell.setCooldownTicks(20);
        return spell;
    }

    /** Whoever pays gets the lesson, and nobody pays for nothing. */
    @GameTest(template = TEMPLATE, batch = BATCH + "_trainer")
    public static void aTrainerTeachesForAPrice(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        StandIn lifepath = new StandIn();
        mod.getIntegrations().replace(OutsideMod.LIFEPATH, lifepath);
        ServerPlayer player = player(helper);
        NpcDefinition brakka = new NpcDefinition(NamespacedId.of("storynpcs:test/trainer"), "Brakka");
        Lesson pick = lesson("pick", 100, 2);
        pick.setPriceLevels(3);
        pick.setTimesPerPlayer(2);
        Lesson deep = lesson("deep", 50, 0);
        deep.setConditions(List.of(DialogueCondition.outside("lifepath:skill_level", MINING, ">=", "20")));
        Lesson secret = lesson("secret", 50, 0);
        secret.setConditions(deep.getConditions());
        secret.setHideLocked(true);
        Lesson daily = lesson("daily", 7, 0);
        daily.setWaitTicks(24_000);
        Lesson elsewhere = lesson("elsewhere", 1, 0);
        elsewhere.setCustomType("anothermod:thing");
        brakka.setTrainer(new TrainerRole());
        brakka.getTrainer().setLessons(List.of(pick, deep, secret, daily, lesson("broken", 666, 1), elsewhere));
        mod.getApplicationService().deleteNpc(brakka.getId()); // the test world is kept between runs
        mod.getApplicationService().createNpc(brakka);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), BlockPos.ZERO);
        npc.setDefinitionId(brakka.getId().toString());
        Lessons lessons = new Lessons(mod, player, npc);

        helper.assertTrue(offered(lessons).equals(List.of("pick no", "deep no", "daily", "broken no")),
                "without money, got " + offered(lessons));
        lessons.learn("pick");
        lessons.learn("deep");
        lessons.learn("secret");
        helper.assertTrue(lifepath.givenTo(player).isEmpty(), "nothing without the price or the level");

        player.getInventory().add(new ItemStack(Items.EMERALD, 5));
        player.setExperienceLevels(10);
        lessons.learn("pick");
        helper.assertTrue(emeralds(player) == 3 && player.experienceLevel == 7, "both prices are taken once");
        helper.assertTrue(lifepath.givenTo(player).equals(List.of("lifepath:skill_xp " + MINING + " 100")),
                "the lesson is given, got " + lifepath.givenTo(player));
        lessons.learn("broken");
        helper.assertTrue(emeralds(player) == 3, "a lesson that fails costs nothing");
        lessons.learn("pick");
        lessons.learn("pick");
        helper.assertTrue(emeralds(player) == 1 && lifepath.givenTo(player).size() == 2, "two times and no more");
        lessons.learn("daily");
        lessons.learn("daily");
        helper.assertTrue(lifepath.givenTo(player).size() == 3, "not twice within the pause");
        helper.assertTrue(offered(lessons).equals(List.of("pick no", "deep no", "daily no", "broken")),
                "afterwards, got " + offered(lessons));
        helper.assertTrue(mod.getApplicationService().forgetLessons(player.getUUID(), brakka.getId()), "a reset");
        player.setExperienceLevels(20);
        helper.assertTrue(offered(lessons).equals(List.of("pick no", "deep", "secret", "daily", "broken")),
                "at level 20 after a reset with one emerald, got " + offered(lessons));
        player.setExperienceLevels(100);
        lessons.learn("deep");
        helper.assertTrue(lifepath.givenTo(player).size() == 3, "nobody pays at the highest level");

        mod.getIntegrations().replace(OutsideMod.LIFEPATH, null);
        helper.assertTrue(offered(lessons).isEmpty(), "without the mod there is nothing to learn");
        player.getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    private static Lesson lesson(String id, int amount, int price) {
        Lesson lesson = new Lesson(id, "lifepath:skill_xp", MINING, amount);
        lesson.setPrice(price);
        return lesson;
    }

    private static List<String> offered(Lessons lessons) {
        return lessons.view().lessons().stream().map(row -> row.id() + (row.locked().isEmpty() ? "" : " no")).toList();
    }

    private static int emeralds(ServerPlayer player) { return player.getInventory().countItem(Items.EMERALD); }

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

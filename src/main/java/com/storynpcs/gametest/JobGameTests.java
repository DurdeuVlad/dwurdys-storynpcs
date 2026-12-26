package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobEffect;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.Payment;
import com.storynpcs.runtime.job.NpcJobRuntime;
import com.storynpcs.runtime.job.SummonerWork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** What the jobs do with their settings. Like {@link WorkGameTests}, every test has a batch of its own. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class JobGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final NamespacedId BREAD = NamespacedId.of("minecraft:bread");
    private static final NamespacedId SWORD = NamespacedId.of("minecraft:wooden_sword");

    private JobGameTests() {}

    // ---- gifts ----

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "job_gift_missing")
    public static void giverReplacesOnlyWhatIsMissing(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        StoryNpcEntity npc = WorkGameTests.worker(helper, "missing", JobType.ITEM_GIVER, job -> {
            job.setGifts(List.of(NpcItemStack.of(SWORD, 1, ""), NpcItemStack.of(BREAD, 3, "")));
            job.setGiftMode(JobConfig.GiftMode.MISSING);
            job.setInteractionCooldownTicks(0);
        });
        helper.runAfterDelay(5, () -> {
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.WOODEN_SWORD));
            click(npc, player);
            expect(helper, player, 1, 3);
            click(npc, player);
            expect(helper, player, 1, 3);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            click(npc, player);
            expect(helper, player, 1, 3);
            helper.assertTrue(player.getInventory().items.stream().anyMatch(s -> s.is(Items.WOODEN_SWORD)),
                    "the lost sword is replaced");
            finish(helper, player);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "job_gift_once")
    public static void giverRemembersWhoHadTheirGift(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        Consumer<JobConfig> once = job -> {
            job.setGifts(List.of(NpcItemStack.of(BREAD, 70, "")));
            job.setGiftRepeat(JobConfig.GiftRepeat.ONCE);
        };
        StoryNpcEntity npc = WorkGameTests.worker(helper, "once", JobType.ITEM_GIVER, once);
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        service.forgetGift(player.getUUID(), NamespacedId.of(npc.getDefinitionId())); // from an earlier run
        helper.runAfterDelay(5, () -> {
            click(npc, player);
            expect(helper, player, 0, 70);
            // Another NPC of the same definition is the same giver.
            StoryNpcEntity twin = WorkGameTests.worker(helper, "once", JobType.ITEM_GIVER, once);
            click(twin, player);
            expect(helper, player, 0, 70);
            helper.assertTrue(service.forgetGift(player.getUUID(), NamespacedId.of(npc.getDefinitionId())), "reset");
            click(twin, player);
            expect(helper, player, 0, 140);
            finish(helper, player);
        });
    }

    // ---- healer ----

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "job_heal_friends")
    public static void healerTreatsItsFriendsAndNoMonsters(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        StoryNpcEntity healer = WorkGameTests.worker(helper, "medic", JobType.HEALER, job -> {
            job.setHealWho(JobConfig.HealWho.FRIENDS);
            job.setHealAmount(4);
            job.setHealEffects(List.of(new JobEffect(NamespacedId.of("minecraft:absorption"), 1)));
        });
        StoryNpcEntity comrade = WorkGameTests.npc(helper, "comrade", new BlockPos(5, 1, 3), def -> { });
        Mob husk = mob(helper, EntityType.HUSK, new BlockPos(3, 1, 6));
        husk.setNoAi(true);
        helper.runAfterDelay(3, () -> {
            comrade.setHealth(5);
            husk.setHealth(5);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(comrade.getHealth() >= 9, "the other NPC is healed, has " + comrade.getHealth());
            var effect = comrade.getEffect(MobEffects.ABSORPTION);
            helper.assertTrue(effect != null && effect.getAmplifier() == 1, "it gets the effect");
            helper.assertTrue(healer.hasEffect(MobEffects.ABSORPTION), "the healer too");
            helper.assertTrue(player.hasEffect(MobEffects.ABSORPTION), "and the player");
            helper.assertTrue(husk.getHealth() == 5 && !husk.hasEffect(MobEffects.ABSORPTION), "the monster gets nothing");
            finish(helper, player);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "job_heal_enemies")
    public static void curserHarmsOnlyEnemies(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        WorkGameTests.worker(helper, "curser", JobType.HEALER, job -> {
            job.setHealWho(JobConfig.HealWho.ENEMIES);
            job.setHealEffects(List.of(new JobEffect(NamespacedId.of("minecraft:weakness"), 0),
                    new JobEffect(NamespacedId.of("minecraft:no_such_effect"), 0)));
        });
        Mob husk = mob(helper, EntityType.HUSK, new BlockPos(3, 1, 6));
        husk.setNoAi(true);
        husk.setHealth(5);
        StoryNpcEntity bystander = WorkGameTests.npc(helper, "bystander", new BlockPos(5, 1, 3), def -> { });
        helper.succeedWhen(() -> {
            helper.assertTrue(husk.hasEffect(MobEffects.WEAKNESS), "the monster is cursed");
            helper.assertTrue(husk.getHealth() == 5, "and not healed");
            helper.assertFalse(bystander.hasEffect(MobEffects.WEAKNESS), "a neutral NPC is left alone");
            helper.assertFalse(player.hasEffect(MobEffects.WEAKNESS), "a player too");
            finish(helper, player);
        });
    }

    // ---- guard ----

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "job_guard_list")
    public static void guardGoesByItsList(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        StoryNpcEntity guard = WorkGameTests.worker(helper, "picky", JobType.GUARD, job -> {
            job.setGuardAlso(List.of(NamespacedId.of("minecraft:wolf")));
            job.setGuardSpares(List.of(NamespacedId.of("minecraft:husk")));
        });
        Mob husk = mob(helper, EntityType.HUSK, new BlockPos(3, 1, 4));
        husk.setNoAi(true);
        Wolf pet = (Wolf) mob(helper, EntityType.WOLF, new BlockPos(4, 1, 3));
        pet.setNoAi(true);
        pet.tame(player);
        Mob pig = mob(helper, EntityType.PIG, new BlockPos(3, 1, 2));
        pig.setNoAi(true);
        helper.startSequence()
                .thenIdle(45)
                .thenExecute(() -> helper.assertTrue(guard.getThreatManager().getCurrentTarget().isEmpty(),
                        "neither the husk it spares, nor a pet, nor a pig"))
                .thenExecute(() -> mob(helper, EntityType.WOLF, new BlockPos(7, 1, 7)).setNoAi(true))
                .thenWaitUntil(() -> {
                    var target = guard.getThreatManager().getCurrentTarget().map(helper.getLevel()::getEntity);
                    helper.assertTrue(target.isPresent() && target.get() instanceof Wolf wolf && !wolf.isTame(),
                            "the wild wolf is attacked");
                })
                .thenExecute(() -> finish(helper, player));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "job_guard_own")
    public static void guardSparesMonstersThatItsOwnSideCalled(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        NamespacedId cult = NamespacedId.of("storynpcs:test_cult");
        StoryNpcsAccess.mod(helper.getLevel()).getRegistry().registerFaction(new Faction(cult, "Cult", 0, -500, 500));
        StoryNpcEntity guard = WorkGameTests.npc(helper, "cult_guard", new BlockPos(2, 1, 3), def -> {
            def.setFactionId(cult);
            def.setJob(new JobConfig(JobType.GUARD));
        });
        StoryNpcEntity priest = WorkGameTests.npc(helper, "priest", new BlockPos(8, 1, 8), def -> def.setFactionId(cult));
        Mob called = mob(helper, EntityType.HUSK, new BlockPos(5, 1, 5));
        called.setNoAi(true);
        called.getPersistentData().putUUID(NpcJobRuntime.JOB_SPAWNER_KEY, priest.getUUID());
        helper.startSequence()
                .thenIdle(45)
                .thenExecute(() -> {
                    helper.assertTrue(guard.getThreatManager().getCurrentTarget().isEmpty(), "it is one of theirs");
                    called.getPersistentData().remove(NpcJobRuntime.JOB_SPAWNER_KEY);
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        guard.getThreatManager().getCurrentTarget().filter(called.getUUID()::equals).isPresent(),
                        "any other husk is attacked"))
                .thenExecute(() -> finish(helper, player));
    }

    // ---- summoner ----

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "job_summon_fight")
    public static void summonerCallsHelpOnlyInAFightAndUnderItsOwnRoof(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 5, 0), new BlockPos(15, 5, 15))) {
            WorkGameTests.set(helper, pos, Blocks.STONE);
        }
        WorkGameTests.npc(helper, "minion", new BlockPos(14, 1, 14), def -> { }).discard();
        StoryNpcEntity boss = WorkGameTests.npc(helper, "boss", new BlockPos(7, 1, 7), def -> {
            JobConfig job = new JobConfig(JobType.SPAWNER);
            job.setSpawns(List.of(NamespacedId.of("storynpcs:test/work_minion"), NamespacedId.of("storynpcs:nobody")));
            job.setSpawnMobs(List.of(NamespacedId.of("minecraft:wolf"), NamespacedId.of("minecraft:ender_dragon")));
            job.setSpawnWhen(JobConfig.SpawnWhen.FIGHTING);
            job.setSpawnsLeave(true);
            job.setMaxSpawnedAlive(4);
            job.setWorkRadiusBlocks(4);
            job.setTickPeriod(5);
            def.setJob(job);
        });
        Mob enemy = mob(helper, EntityType.IRON_GOLEM, new BlockPos(12, 1, 12));
        enemy.setNoAi(true);
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(called(helper, boss).isEmpty(), "in peace it calls nobody");
                    boss.getThreatManager().addThreat(enemy.getUUID(), 100_000);
                })
                .thenWaitUntil(() -> {
                    var called = called(helper, boss);
                    helper.assertTrue(called.size() == 4, "four at most, has " + called.size());
                    helper.assertTrue(called.stream().filter(StoryNpcEntity.class::isInstance).count() == 2, "in turn");
                    for (Mob mob : called) {
                        helper.assertTrue(mob.getY() < WorkGameTests.at(helper, new BlockPos(0, 4, 0)).getY(),
                                "it stands below the roof");
                        helper.assertTrue(mob instanceof StoryNpcEntity npc
                                ? npc.getThreatManager().getCurrentTarget().filter(enemy.getUUID()::equals).isPresent()
                                : mob.getTarget() == enemy, "it goes for the enemy of the boss");
                    }
                })
                .thenExecute(() -> {
                    enemy.discard();
                    boss.getThreatManager().clearAll();
                })
                .thenIdle(20)
                .thenExecute(() -> helper.assertFalse(called(helper, boss).isEmpty(), "not gone at once"))
                .thenWaitUntil(() -> helper.assertTrue(called(helper, boss).isEmpty(), "gone when it is calm"))
                .thenExecute(() -> finish(helper, player));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "job_summon_end")
    public static void calledMobsGoWithTheirSummoner(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        StoryNpcEntity boss = WorkGameTests.npc(helper, "doomed", new BlockPos(7, 1, 7), def -> {
            JobConfig job = new JobConfig(JobType.SPAWNER);
            job.setSpawnMobs(List.of(NamespacedId.of("minecraft:wolf")));
            job.setSpawnWhen(JobConfig.SpawnWhen.FIGHTING);
            job.setSpawnsLeave(true);
            job.setTickPeriod(5);
            def.setJob(job);
        });
        Mob enemy = mob(helper, EntityType.IRON_GOLEM, new BlockPos(12, 1, 12));
        enemy.setNoAi(true);
        boss.getThreatManager().addThreat(enemy.getUUID(), 100_000);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(called(helper, boss).size() >= 2, "somebody comes"))
                .thenExecute(() -> {
                    Wolf tamed = (Wolf) called(helper, boss).get(0);
                    helper.assertTrue(SummonerWork.isLeftover(tamed), "it would not come back from disk");
                    tamed.tame(player);
                    helper.assertFalse(SummonerWork.isLeftover(tamed), "a pet does");
                    boss.kill();
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    var left = called(helper, boss);
                    helper.assertTrue(left.size() == 1 && ((Wolf) left.get(0)).isTame(),
                            "they are gone with it, but the pet of the player stays; left are " + left.size());
                })
                .thenExecute(() -> finish(helper, player));
    }

    // ---- payment ----

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "job_payment")
    public static void onlyTheRightItemCountsAsMoney(GameTestHelper helper) {
        ServerPlayer player = start(helper);
        var nugget = ItemKind.of("gold_nugget");
        var token = ItemKind.of("minecraft:gold_nugget{\"minecraft:custom_name\":\"\\\"Guild token\\\"\"}");
        player.getInventory().setItem(3, new ItemStack(Items.GOLD_NUGGET, 40));
        player.getInventory().setItem(9, new ItemStack(Items.GOLD_NUGGET, 40));
        helper.assertTrue(Payment.held(player, nugget) == 80, "two stacks count together");
        helper.assertTrue(Payment.held(player, token) == 0, "a plain nugget is no token");
        Payment.take(player, nugget, 50);
        helper.assertTrue(Payment.held(player, nugget) == 30, "50 are gone");

        ItemStack named = new ItemStack(Items.GOLD_NUGGET, 5);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Guild token"));
        player.getInventory().setItem(20, named);
        helper.assertTrue(Payment.held(player, token) == 5, "five tokens, has " + Payment.held(player, token));
        helper.assertTrue(Payment.missing(player, token, 5).isEmpty(), "five are enough for five");
        String missing = Payment.missing(player, token, 7).orElseThrow().getString();
        helper.assertTrue(missing.equals("You need 7 x Guild token. You have 5."), missing);
        Payment.take(player, token, 2);
        helper.assertTrue(player.getInventory().getItem(20).getCount() == 3, "only tokens are taken");
        Payment.give(player, token, 130);
        helper.assertTrue(Payment.held(player, token) == 133, "given back, split into stacks");
        helper.assertTrue(Payment.held(player, ItemKind.of("nomod:coin")) == 0, "an unknown item cannot be held");
        finish(helper, player);
    }

    // ---- fixtures ----

    private static ServerPlayer start(GameTestHelper helper) {
        WorkGameTests.ground(helper);
        helper.getLevel().getEntitiesOfClass(Mob.class, WorkGameTests.area(helper)).forEach(Mob::discard);
        ServerPlayer player = WorkGameTests.onlooker(helper);
        player.getInventory().clearContent();
        player.removeAllEffects();
        player.moveTo(Vec3.atBottomCenterOf(WorkGameTests.at(helper, new BlockPos(6, 1, 6))));
        return player;
    }

    private static void finish(GameTestHelper helper, ServerPlayer player) {
        helper.getLevel().getEntitiesOfClass(Mob.class, WorkGameTests.area(helper)).forEach(Mob::discard);
        WorkGameTests.leave(player);
        helper.succeed();
    }

    private static Mob mob(GameTestHelper helper, EntityType<? extends Mob> type, BlockPos pos) {
        Mob mob = type.create(helper.getLevel());
        mob.moveTo(Vec3.atBottomCenterOf(WorkGameTests.at(helper, pos)));
        mob.setPersistenceRequired();
        helper.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static List<Mob> called(GameTestHelper helper, StoryNpcEntity caller) {
        UUID id = caller.getUUID();
        return helper.getLevel().getEntitiesOfClass(Mob.class, WorkGameTests.area(helper).inflate(16),
                mob -> mob.isAlive() && mob.getPersistentData().hasUUID(NpcJobRuntime.JOB_SPAWNER_KEY)
                        && id.equals(mob.getPersistentData().getUUID(NpcJobRuntime.JOB_SPAWNER_KEY)));
    }

    private static void click(StoryNpcEntity npc, ServerPlayer player) {
        npc.giveJobItemTo(player, npc.getDefinition().orElseThrow());
    }

    private static void expect(GameTestHelper helper, ServerPlayer player, int swords, int bread) {
        int hasSwords = player.getInventory().countItem(Items.WOODEN_SWORD);
        int hasBread = player.getInventory().countItem(Items.BREAD);
        helper.assertTrue(hasSwords == swords && hasBread == bread,
                "expected " + swords + " swords and " + bread + " bread, has " + hasSwords + " and " + hasBread);
    }
}

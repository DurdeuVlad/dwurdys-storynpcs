package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossAttackType;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.boss.BossLook;
import com.storynpcs.domain.boss.BossPhase;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.entity.OwnedLoot;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Boss fights with real players. The bosses here stand still ({@code setNoAi}), so that only their
 * attacks can hurt somebody.
 */
public class BossGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    /** A player who has just joined can't be hurt for 60 ticks. */
    private static final int VULNERABLE = 65;

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "boss_mark")
    public static void whoStepsOutOfTheMarkIsSafe(GameTestHelper helper) {
        BossFight fight = new BossFight();
        BossAttack slam = new BossAttack(BossAttackType.CIRCLE);
        slam.setRadius(3.0);
        slam.setWarningTicks(20);
        slam.setDamage(5.0);
        fight.setAttacks(List.of(slam));
        fight.setPhases(List.of(restingPhase()));
        StoryNpcEntity boss = boss(helper, "mark", 100, fight);
        ServerPlayer slow = player(helper, "Slow", 1);
        ServerPlayer quick = player(helper, "Quick", -1);
        ServerPlayer watcher = player(helper, "Watcher", 1.5);
        helper.runAfterDelay(VULNERABLE, () -> {
            hit(boss, slow, 1);
            hit(boss, quick, 1);
            helper.assertTrue(boss.bossBattle().begin() && boss.bossBattle().players() == 2, "a fight of two");
            helper.assertTrue(boss.bossBattle().show(1), "the boss begins its attack");
            helper.assertTrue(boss.bossBattle().holdsStill(), "and does nothing else until it lands");
        });
        helper.runAfterDelay(VULNERABLE + 15, () -> {
            helper.assertTrue(slow.getHealth() == 20, "nobody is hurt during the warning");
            quick.snapTo(quick.getX() - 4, quick.getY(), quick.getZ());
        });
        helper.runAfterDelay(VULNERABLE + 24, () -> {
            helper.assertTrue(slow.getHealth() == 14.75F, "who stays is hit for 5 and 5 percent more for the second fighter, has " + slow.getHealth());
            helper.assertTrue(quick.getHealth() == 20, "who stepped out is safe");
            helper.assertTrue(watcher.getHealth() == 20, "who only watches is spared");
            end(helper, boss, slow, quick, watcher);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "boss_phases")
    public static void everyPhaseIsSeen(GameTestHelper helper) {
        BossFight fight = new BossFight();
        BossPhase second = restingPhase();
        second.setBelowHealthPercent(65);
        second.setShieldSeconds(1);
        BossLook look = new BossLook();
        look.setModelSize(10);
        second.setLook(look);
        fight.setPhases(List.of(restingPhase(), second));
        // 65 percent of this is no exact number: the boss once stayed in its first phase, and nothing could hurt it.
        double health = 1610.5263;
        float floor = (float) (health * 0.65);
        StoryNpcEntity boss = boss(helper, "phases", health, fight);
        ServerPlayer hero = player(helper, "Hero", 1);
        float before = boss.getBbHeight();
        helper.runAfterDelay(5, () -> {
            boss.bossBattle().begin();
            hit(boss, hero, 9000);
            helper.assertTrue(boss.getThreatManager().getThreatTable().containsKey(hero.getUUID()),
                    "the first blow is no accident: the boss fights back");
            helper.assertTrue(boss.isAlive() && Math.abs(boss.getHealth() - floor) < 0.01, "the blow stops at the phase, health " + boss.getHealth());
        });
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(boss.bossBattle().phaseNumber() == 2, "the second phase began");
            helper.assertTrue(boss.getBbHeight() > before * 1.5, "and the boss grew");
            hit(boss, hero, 9000);
            helper.assertTrue(Math.abs(boss.getHealth() - floor) < 0.01, "the shield holds");
        });
        helper.runAfterDelay(35, () -> {
            hit(boss, hero, 9000);
            helper.assertTrue(boss.isDeadOrDying(), "the last phase has no floor");
            helper.assertFalse(boss.bossBattle().isRunning(), "the fight is over");
            end(helper, boss, hero);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "boss_reset")
    public static void itStartsOverWhenNobodyIsLeft(GameTestHelper helper) {
        BossFight fight = new BossFight();
        fight.setResetSeconds(1);
        BossPhase second = restingPhase();
        second.setBelowHealthPercent(50);
        second.setHelper("minecraft:husk");
        second.setHelperCount(2);
        BossLook look = new BossLook();
        look.setModelSize(10);
        second.setLook(look);
        fight.setPhases(List.of(restingPhase(), second));
        StoryNpcEntity boss = boss(helper, "reset", 40, fight);
        ServerPlayer hero = player(helper, "Hero", 1);
        float height = boss.getBbHeight();
        helper.runAfterDelay(5, () -> {
            boss.bossBattle().begin();
            hit(boss, hero, 1000);
        });
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(husks(boss) == 2, "two helpers came, there are " + husks(boss));
            leave(hero);
        });
        helper.runAfterDelay(20, () -> helper.assertTrue(boss.bossBattle().isRunning(), "it waits a moment"));
        helper.runAfterDelay(50, () -> {
            helper.assertFalse(boss.bossBattle().isRunning(), "the fight is over");
            helper.assertTrue(boss.getHealth() == 40, "with full health, has " + boss.getHealth());
            helper.assertTrue(boss.getBbHeight() == height, "in its own size");
            helper.assertTrue(husks(boss) == 0, "and the helpers are gone");
            end(helper, boss);
        });
    }

    /** The game walks through the entities of a chunk that unloads. Whoever takes another one out of it then stops the server. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "boss_unload")
    public static void itsHelpersGoAfterItsChunkHasUnloaded(GameTestHelper helper) {
        BossPhase call = restingPhase();
        call.setHelper("minecraft:husk");
        call.setHelperCount(2);
        BossFight fight = new BossFight();
        fight.setPhases(List.of(call));
        StoryNpcEntity boss = boss(helper, "unload", 40, fight);
        ServerPlayer hero = player(helper, "Hero", 1);
        helper.runAfterDelay(5, () -> {
            hit(boss, hero, 1);
            boss.bossBattle().begin();
            helper.assertTrue(husks(boss) == 2, "two helpers came, there are " + husks(boss));
            boss.onRemovedFromLevel();
            helper.assertFalse(boss.bossBattle().isRunning(), "the fight is over");
            helper.assertTrue(husks(boss) == 2, "nobody else leaves in that moment, there are " + husks(boss));
            leave(hero);
        });
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(husks(boss) == 0, "but right after it");
            end(helper, boss);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "boss_restart")
    public static void aWoundedBossWithALevelIsWellAfterARestart(GameTestHelper helper) {
        BossFight fight = new BossFight();
        fight.setPhases(List.of(restingPhase()));
        StoryNpcEntity boss = boss(helper, "restart", 40, fight);
        StoryNpcsAccess.mod(boss).getApplicationService().mutateNpc(NamespacedId.of(boss.getDefinitionId()),
                definition -> definition.setLevel(new com.storynpcs.domain.level.NpcLevel(10, 10)));
        helper.runAfterDelay(25, () -> {
            float full = boss.getMaxHealth();
            helper.assertTrue(full > 60, "its level makes it stronger, it has " + full);
            boss.setHealth(full * 0.6F);
            var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, boss.registryAccess());
            boss.save(saved);
            boss.discard();
            var again = (StoryNpcEntity) EntityType.create(
                    TagValueInput.create(ProblemReporter.DISCARDING, boss.registryAccess(), saved.buildResult()),
                    helper.getLevel(), EntitySpawnReason.LOAD).orElseThrow();
            helper.getLevel().addFreshEntity(again);
            helper.runAfterDelay(25, () -> {
                helper.assertTrue(again.getMaxHealth() == full && again.getHealth() == full,
                        "well again, has " + again.getHealth() + " of " + again.getMaxHealth());
                end(helper, again);
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "boss_growth")
    public static void itGrowsWithEachFighterAndForgetsItAfterwards(GameTestHelper helper) {
        BossFight fight = new BossFight();
        fight.setResetSeconds(1);
        fight.setPhases(List.of(restingPhase()));
        StoryNpcEntity boss = boss(helper, "growth", 100, fight);
        ServerPlayer first = player(helper, "First", 1);
        ServerPlayer second = player(helper, "Second", -1);
        helper.runAfterDelay(5, () -> {
            hit(boss, first, 50);
            boss.bossBattle().begin();
            helper.assertTrue(boss.getMaxHealth() == 100, "one player meets it as written, " + boss.getMaxHealth());
        });
        helper.runAfterDelay(20, () -> {
            hit(boss, second, 0.01F);
        });
        helper.runAfterDelay(35, () -> {
            helper.assertTrue(boss.getMaxHealth() == 150, "two players: one and a half times, " + boss.getMaxHealth());
            helper.assertTrue(Math.abs(boss.getHealth() - 75) < 0.1, "still half of it, " + boss.getHealth());
            leave(first);
        });
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(boss.getMaxHealth() == 150, "it does not shrink when somebody falls");
            leave(second);
        });
        helper.runAfterDelay(90, () -> {
            helper.assertTrue(boss.getMaxHealth() == 100 && boss.getHealth() == 100, "as written again");
            end(helper, boss);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "boss_arena")
    public static void nobodyShootsItFromOutsideTheArena(GameTestHelper helper) {
        BossFight fight = new BossFight();
        fight.setArenaRadius(8);
        fight.setPhases(List.of(restingPhase()));
        StoryNpcEntity boss = boss(helper, "arena", 100, fight);
        ServerPlayer archer = player(helper, "Archer", 12);
        ServerPlayer hero = player(helper, "Hero", 1);
        helper.runAfterDelay(5, () -> {
            hit(boss, archer, 10);
            helper.assertTrue(boss.getHealth() == 100, "from outside nothing happens");
            hit(boss, hero, 10);
            helper.assertTrue(boss.getHealth() == 90, "from inside it is hurt, " + boss.getHealth());
            ServerSettings.BOSSES_ONLY_FROM_ARENA.set(false);
            hit(boss, archer, 10);
            ServerSettings.BOSSES_ONLY_FROM_ARENA.set(true);
            helper.assertTrue(boss.getHealth() == 80, "unless the server allows it, " + boss.getHealth());
            end(helper, boss, archer, hero);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "boss_near")
    public static void comingNearBeginsTheFight(GameTestHelper helper) {
        BossFight fight = new BossFight();
        fight.setStartRadius(6);
        fight.setPhases(List.of(restingPhase()));
        StoryNpcEntity boss = boss(helper, "near", 100, fight);
        ServerPlayer hero = player(helper, "Hero", 9);
        helper.runAfterDelay(15, () -> {
            helper.assertFalse(boss.bossBattle().isRunning(), "too far away to notice");
            // Into the test area, which has walls that nobody sees through.
            hero.snapTo(hero.getX() - 8, hero.getY(), hero.getZ());
        });
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(boss.bossBattle().isRunning() && boss.bossBattle().players() == 1,
                    "the fight began, " + hero.distanceTo(boss) + " blocks away, seen " + boss.hasLineOfSight(hero)
                            + ", players " + boss.bossBattle().players());
            end(helper, boss, hero);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "boss_shield")
    public static void theShieldFallsWithItsLastHelper(GameTestHelper helper) {
        BossFight fight = new BossFight();
        BossAttack call = new BossAttack(BossAttackType.HELPERS);
        call.setHelper("minecraft:husk");
        call.setWarningTicks(1);
        BossAttack shield = new BossAttack(BossAttackType.SHIELD);
        shield.setWarningTicks(1);
        shield.setDurationTicks(1200);
        shield.setWhileHelpersLive(true);
        fight.setAttacks(List.of(call, shield));
        fight.setPhases(List.of(restingPhase()));
        StoryNpcEntity boss = boss(helper, "shield", 100, fight);
        ServerPlayer hero = player(helper, "Hero", 1);
        helper.runAfterDelay(5, () -> {
            hit(boss, hero, 1);
            helper.assertTrue(boss.bossBattle().show(1), "it calls");
        });
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(husks(boss) == 2, "two come, there are " + husks(boss));
            helper.assertTrue(boss.bossBattle().show(2), "it raises the shield");
        });
        helper.runAfterDelay(25, () -> {
            boss.invulnerableTime = 0;
            float before = boss.getHealth();
            hit(boss, hero, 10);
            helper.assertTrue(boss.getHealth() == before, "nothing hurts it");
            husksNear(boss).forEach(husk -> husk.kill(helper.getLevel()));
        });
        helper.runAfterDelay(60, () -> {
            float before = boss.getHealth();
            hit(boss, hero, 10);
            helper.assertTrue(boss.getHealth() == before - 10, "without helpers no shield");
            end(helper, boss, hero);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "boss_drops")
    public static void everybodyWhoFoughtGetsDrops(GameTestHelper helper) {
        BossFight fight = new BossFight();
        fight.setPhases(List.of(restingPhase()));
        StoryNpcEntity boss = boss(helper, "drops", 100, fight);
        var inventory = new com.storynpcs.domain.npc.NpcInventory();
        inventory.setDrop(0, NpcItemStack.single(NamespacedId.of("minecraft:emerald")), 100);
        inventory.setLootFor(com.storynpcs.domain.npc.NpcInventory.LootFor.FIGHTERS);
        StoryNpcsAccess.mod(boss).getApplicationService().mutateNpc(NamespacedId.of(boss.getDefinitionId()),
                definition -> definition.setInventory(inventory));
        ServerPlayer first = player(helper, "First", 1);
        ServerPlayer second = player(helper, "Second", -1);
        ServerPlayer watcher = player(helper, "Watcher", 1.5);
        helper.runAfterDelay(5, () -> {
            hit(boss, first, 10);
            hit(boss, second, 1000);
            var drops = boss.level().getEntitiesOfClass(OwnedLoot.class, boss.getBoundingBox().inflate(4));
            helper.assertTrue(drops.size() == 2, "one drop for each fighter, got " + drops);
            for (ServerPlayer owner : List.of(first, second)) {
                helper.assertTrue(drops.stream().filter(drop -> drop.broadcastToPlayer(owner)).count() == 1,
                        owner.getScoreboardName() + " has a drop");
            }
            helper.assertTrue(drops.stream().noneMatch(drop -> drop.broadcastToPlayer(watcher)), "who only watched has none");
            drops.forEach(OwnedLoot::discard);
            end(helper, boss, first, second, watcher);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "boss_switch")
    public static void withoutAFightNothingChanges(GameTestHelper helper) {
        BossFight off = new BossFight();
        off.setAttacks(List.of(new BossAttack(BossAttackType.CIRCLE)));
        off.setEnabled(false);
        StoryNpcEntity kept = boss(helper, "kept", 100, off);
        StoryNpcEntity plain = boss(helper, "plain", 100, null);
        ServerPlayer hero = player(helper, "Hero", 1);
        helper.runAfterDelay(5, () -> {
            for (StoryNpcEntity npc : List.of(kept, plain)) {
                hit(npc, hero, 60);
                helper.assertTrue(npc.getHealth() == 40, "hurt as ever, " + npc.getHealth());
                helper.assertFalse(npc.bossBattle().begin(), "there is no fight to begin");
            }
        });
        helper.runAfterDelay(30, () -> {
            for (StoryNpcEntity npc : List.of(kept, plain)) {
                helper.assertTrue(npc.getMaxHealth() == 100 && !npc.bossBattle().isRunning(), "still no fight");
            }
            kept.discard();
            end(helper, plain, hero);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "boss_command")
    public static void commandsChangeAndRunTheFight(GameTestHelper helper) {
        StoryNpcEntity boss = boss(helper, "command", 100, null);
        var server = helper.getLevel().getServer();
        String id = boss.getDefinitionId();
        Consumer<String> run = command -> server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack(), "storynpcs boss " + command);
        run.accept("edit " + id + " add attacks circle");
        run.accept("edit " + id + " add phases");
        run.accept("edit " + id + " add phases 40");
        run.accept("edit " + id + " set phases.2.line Now you will see!");
        run.accept("edit " + id + " set phases.2.belowHealthPercent 900");
        BossFight fight = boss.bossBattle().boss();
        helper.assertTrue(fight != null && fight.getPhases().size() == 2, "a fight of two phases");
        helper.assertTrue("Now you will see!".equals(fight.phase(1).getLine()), "with its line");
        helper.assertTrue(fight.phase(1).getBelowHealthPercent() == 40, "a wrong value changes nothing");
        run.accept("phase " + id + " 2");
        helper.assertTrue(boss.bossBattle().phaseNumber() == 2 && boss.getHealth() == 40,
                "in phase " + boss.bossBattle().phaseNumber() + " with " + boss.getHealth());
        run.accept("reset " + id);
        helper.assertTrue(!boss.bossBattle().isRunning() && boss.getHealth() == 100, "started over");
        run.accept("edit " + id + " off");
        helper.assertTrue(boss.bossBattle().boss() == null, "turned off");
        end(helper, boss);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "boss_called")
    public static void aFightBegunByCommandTakesOnWhoeverIsNear(GameTestHelper helper) {
        BossFight fight = new BossFight();
        fight.setResetSeconds(1);
        fight.setPhases(List.of(restingPhase()));
        StoryNpcEntity boss = boss(helper, "called", 100, fight);
        ServerPlayer near = player(helper, "Near", 1);
        ServerPlayer watcher = player(helper, "Watcher", -1.6);
        helper.runAfterDelay(10, () -> {
            helper.assertFalse(boss.bossBattle().isRunning(), "nobody has begun it");
            helper.assertTrue(boss.bossBattle().begin(), "a command does");
        });
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(boss.bossBattle().isRunning(), "it does not give up beside a player");
            helper.assertTrue(boss.bossBattle().players() == 1 && boss.bossBattle().fighters().contains(near),
                    "it fights the nearest one and spares who only watches, fighters: " + boss.bossBattle().players());
            near.setGameMode(GameType.SPECTATOR);
        });
        helper.runAfterDelay(120, () -> {
            helper.assertFalse(boss.bossBattle().isRunning(), "it does not go on to the next one by itself");
            end(helper, boss, near, watcher);
        });
    }

    // ---- fixtures ----

    /** A phase in which the boss begins no attack by itself. */
    private static BossPhase restingPhase() {
        BossPhase phase = new BossPhase();
        phase.setPauseTicks(BossPhase.MAX_PAUSE_TICKS);
        return phase;
    }

    private static StoryNpcEntity boss(GameTestHelper helper, String name, double health, BossFight fight) {
        NamespacedId id = NamespacedId.of("storynpcs:test/boss_" + name);
        NpcDefinition definition = new NpcDefinition(id, name);
        definition.getStats().setMaxHealth(health);
        definition.setBoss(fight);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        service.deleteNpc(id);
        service.createNpc(definition);
        npc.setDefinitionId(id.toString());
        npc.applyDefinition();
        npc.setHealth(npc.getMaxHealth());
        npc.setNoAi(true);
        return npc;
    }

    private static ServerPlayer player(GameTestHelper helper, String name, double aside) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), name), false);
        var server = helper.getLevel().getServer();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(),
                cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.snapTo(helper.absoluteVec(new Vec3(1.5 + aside, 1, 1.5)));
        return player;
    }

    private static void hit(StoryNpcEntity boss, ServerPlayer player, float amount) {
        boss.invulnerableTime = 0;
        boss.hurt(player.damageSources().playerAttack(player), amount);
    }

    private static List<Husk> husksNear(StoryNpcEntity boss) {
        return new ArrayList<>(boss.level().getEntitiesOfClass(Husk.class, boss.getBoundingBox().inflate(16), Husk::isAlive));
    }

    private static int husks(StoryNpcEntity boss) { return husksNear(boss).size(); }

    private static void leave(ServerPlayer... players) {
        for (ServerPlayer player : players) player.level().getServer().getPlayerList().remove(player);
    }

    private static void end(GameTestHelper helper, StoryNpcEntity boss, ServerPlayer... players) {
        husksNear(boss).forEach(Husk::discard);
        boss.discard();
        leave(players);
        helper.succeed();
    }
}

package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.script.ScriptDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Scripts that make their NPC talk, walk and run commands. The scripts note
 * what happens as tags of their NPC. Everything happens inside one chunk, the
 * only one that is sure to run, so every test has a batch of its own.
 */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScriptGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos START = new BlockPos(2, 1, 2);
    private static final BlockPos GOAL = new BlockPos(12, 1, 11);
    /** Writes a tag; what the script knows goes into it. */
    private static final String NOTE = "function note(t) { storynpcs.runCommand('tag @s add ' + t); }\n";

    private ScriptGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "script_guide")
    public static void clickedNpcTalksWalksThereAndComesBack(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, new BlockPos(4, 1, 2));
        BlockPos goal = at(helper, GOAL);
        StoryNpcEntity npc = npc(helper, "guide", """
                function interact() {
                  if (storynpcs.say('Follow me, @player')) note('heard');
                  note(storynpcs.sayTo(context.playerUuid(), 'psst') ? 'told' : 'deaf');
                  note(storynpcs.animate('wave') && !storynpcs.animate('no_such') ? 'waves' : 'stiff');
                  note(storynpcs.walkTo(%d + 0.5, %d, %d + 0.5, 'gate') ? 'off' : 'refused');
                }
                function arrived() {
                  note(context.walkName() + '_' + context.arrived() + '_' + context.playerName());
                  if (context.walkName() == 'gate') storynpcs.walkHome('home', 1.5);
                }
                """.formatted(goal.getX(), goal.getY(), goal.getZ()));
        npc.mobInteract(player, InteractionHand.MAIN_HAND);
        String name = player.getScoreboardName();
        helper.startSequence()
                .thenWaitUntil(() -> assertTags(helper, npc, "heard", "told", "waves", "off"))
                .thenWaitUntil(() -> {
                    assertTags(helper, npc, "gate_true_" + name);
                    helper.assertTrue(npc.position().distanceTo(Vec3.atBottomCenterOf(goal)) < 1,
                            "it is at the gate, " + where(helper, npc));
                })
                .thenWaitUntil(() -> {
                    assertTags(helper, npc, "home_true_" + name);
                    helper.assertTrue(npc.position().distanceTo(Vec3.atBottomCenterOf(at(helper, START))) < 1,
                            "it is back, " + where(helper, npc));
                })
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "script_wall")
    public static void scriptHearsThatThereIsNoWay(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, new BlockPos(4, 1, 2));
        for (BlockPos pos : BlockPos.betweenClosed(GOAL.offset(-1, 0, -1), GOAL.offset(1, 2, 1))) {
            if (pos.getX() != GOAL.getX() || pos.getZ() != GOAL.getZ()) {
                helper.getLevel().setBlockAndUpdate(at(helper, pos), Blocks.STONE.defaultBlockState());
            }
        }
        BlockPos goal = at(helper, GOAL);
        StoryNpcEntity npc = npc(helper, "walled", """
                function interact() { storynpcs.walkTo(%d + 0.5, %d, %d + 0.5, 'in'); }
                function arrived() { note(context.walkName() + '_' + context.arrived() + '_' + storynpcs.isWalking()); }
                """.formatted(goal.getX(), goal.getY(), goal.getZ()));
        npc.mobInteract(player, InteractionHand.MAIN_HAND);
        helper.startSequence()
                .thenWaitUntil(() -> assertTags(helper, npc, "in_false_false"))
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600, batch = "script_talk")
    public static void walkGoesOnAfterSomebodyStopsTheNpc(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, new BlockPos(4, 1, 2));
        BlockPos goal = at(helper, GOAL);
        StoryNpcEntity npc = npc(helper, "stopped", """
                var sent = false;
                function interact() { if (!sent) { sent = true; storynpcs.walkTo(%d + 0.5, %d, %d + 0.5); } }
                function arrived() { note('there_' + context.arrived()); }
                """.formatted(goal.getX(), goal.getY(), goal.getZ()));
        npc.mobInteract(player, InteractionHand.MAIN_HAND);
        Vec3 start = npc.position();
        Vec3[] stop = new Vec3[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(npc.position().distanceTo(start) > 3, "it is on its way"))
                .thenExecute(() -> {
                    player.moveTo(npc.position().add(1.5, 0, 0));
                    npc.mobInteract(player, InteractionHand.MAIN_HAND);
                })
                .thenIdle(12)
                .thenExecute(() -> stop[0] = npc.position())
                .thenIdle(30)
                .thenExecute(() -> helper.assertTrue(npc.position().distanceTo(stop[0]) < 0.1,
                        "it stays with the player"))
                .thenWaitUntil(() -> assertTags(helper, npc, "there_true"))
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "script_player")
    public static void npcWalksUpToAPlayerWhoMoves(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, GOAL);
        StoryNpcEntity npc = npc(helper, "seeks", """
                function interact() { storynpcs.walkToPlayer(context.playerUuid(), 'you'); }
                function arrived() { note('you_' + context.arrived() + '_' + (storynpcs.distanceTo(context.playerUuid()) < 4)); }
                """);
        npc.mobInteract(player, InteractionHand.MAIN_HAND);
        Vec3 start = npc.position();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(npc.position().distanceTo(start) > 3, "it is on its way"))
                .thenExecute(() -> player.moveTo(Vec3.atBottomCenterOf(at(helper, new BlockPos(2, 1, 13)))))
                .thenWaitUntil(() -> {
                    assertTags(helper, npc, "you_true_true");
                    helper.assertTrue(npc.distanceTo(player) < 4, "it stands beside the player, " + where(helper, npc));
                })
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "script_command")
    public static void commandsTellTheScriptHowTheyWent(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, new BlockPos(4, 1, 2));
        player.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, 7));
        StoryNpcEntity npc = npc(helper, "runs", """
                function interact() {
                  note('paid' + storynpcs.runCommand('clear ' + context.playerName() + ' emerald 5'));
                  note('left' + storynpcs.runCommand('/clear %player% emerald 0'));
                  note('nobody' + storynpcs.runCommand('execute as @e[tag=does_not_exist] run seed'));
                  note('nonsense' + storynpcs.runCommand('nonsense'));
                  note(storynpcs.commandOutput().length > 0 ? 'answer' : 'silent');
                  note('op' + storynpcs.runCommand('stop'));
                  note('near' + storynpcs.runCommand('execute if entity @s[type=storynpcs:npc,distance=..0.1]'));
                  if (context.args() == null) storynpcs.runCommand('damage @s 1');
                  note('end');
                }
                function damaged() { note('hurt' + storynpcs.runCommand('execute if entity @s')); }
                """);
        npc.mobInteract(player, InteractionHand.MAIN_HAND);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    assertTags(helper, npc, "paid5", "left2", "nobody0", "nonsense0", "answer", "op0", "near1",
                            "end", "hurt1");
                    helper.assertTrue(player.getInventory().countItem(net.minecraft.world.item.Items.EMERALD) == 2,
                            "five emeralds are gone");
                })
                // The same from inside another command, which a script cannot see.
                .thenExecute(() -> {
                    List.copyOf(npc.getTags()).forEach(npc::removeTag);
                    var server = helper.getLevel().getServer();
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withPermission(2),
                            "execute as " + npc.getStringUUID() + " at @s run storynpcs script trigger "
                                    + "storynpcs:test/runs interact again");
                    helper.assertTrue(net.minecraft.commands.Commands.CURRENT_EXECUTION_CONTEXT.get() == null,
                            "no command is left running");
                })
                .thenWaitUntil(() -> assertTags(helper, npc, "nobody0", "near1", "end"))
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "script_fight")
    public static void npcFightsAndStopsWhenTheScriptSaysSo(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, new BlockPos(4, 1, 2));
        var cow = helper.spawn(net.minecraft.world.entity.EntityType.COW, BlockPos.ZERO);
        cow.setNoAi(true);
        cow.moveTo(Vec3.atBottomCenterOf(at(helper, GOAL)));
        StoryNpcEntity npc = npc(helper, "fights", """
                function interact() {
                  var n = (storynpcs.getData('clicks') || 0) + 1;
                  storynpcs.setData('clicks', n);
                  storynpcs.setTemp('last', 'click ' + n);
                  if (n == 1) note('attack_' + storynpcs.attack('%s'));
                  if (n == 2) note('peace_' + storynpcs.stopAttacking());
                }
                function target() { note('against_' + context.playerName()); }
                function target_lost() { note('lost_' + context.playerName()); }
                """.formatted(cow.getStringUUID()));
        npc.mobInteract(player, InteractionHand.MAIN_HAND);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    assertTags(helper, npc, "attack_true", "against_null");
                    helper.assertTrue(cow.getHealth() < cow.getMaxHealth(), "it hits the cow, " + where(helper, npc));
                })
                .thenExecute(() -> npc.mobInteract(player, InteractionHand.MAIN_HAND))
                .thenWaitUntil(() -> assertTags(helper, npc, "peace_true", "lost_null"))
                .thenExecute(() -> {
                    var saved = new net.minecraft.nbt.CompoundTag();
                    npc.saveWithoutId(saved);
                    StoryNpcEntity loaded = StoryNpcRegistry.STORY_NPC.get().create(helper.getLevel());
                    loaded.load(saved);
                    helper.assertTrue(loaded.getPersistentData()
                            .getCompound(com.storynpcs.runtime.ScriptNpcs.DATA_KEY).getDouble("clicks") == 2,
                            "what it remembers is saved");
                    helper.assertTrue("click 2".equals(npc.getScriptMemory().get("last")), "it knows the last click");
                    npc.kill();
                    helper.assertTrue(npc.getScriptMemory().isEmpty(), "a defeat ends what it was doing");
                    cow.discard();
                    leave(player);
                })
                .thenSucceed();
    }

    /** The names that CustomNPCs gave things, against the real game: most of them become commands. */
    @GameTest(template = TEMPLATE, batch = "scripts_customnpcs", timeoutTicks = 200)
    public static void aScriptForCustomNpcsWorks(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, new BlockPos(4, 1, 2));
        player.getInventory().clearContent();
        player.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE, 5));
        ScriptDefinition script = new ScriptDefinition();
        script.setDialect(ScriptDefinition.Dialect.CUSTOMNPCS);
        script.setHooks(List.of("interact"));
        script.setCapabilities(List.of("npc.say", "npc.command"));
        script.setSource("""
                var clicks = 0;
                function interact(e) {
                  var p = e.player, n = e.npc, out = n.tempdata;
                  if (++clicks == 1) {
                    out.put('who', p.world.getPlayer(p.name).UUID == p.UUID);
                    out.put('near', Math.abs(p.x - n.x) < 9 && p.pos.distanceTo(n.pos) > 0);
                    out.put('health', p.health + '/' + p.maxHealth);
                    out.put('apples', p.inventoryItemCount('minecraft:apple'));
                    out.put('took', p.removeItem('minecraft:apple', 2) + ' ' + p.removeItem('minecraft:apple', 9));
                    var sword = p.world.createItem('minecraft:iron_sword', 1);
                    sword.setCustomName('Tom\\'s "best"');
                    sword.setLore(['one', 'two']);
                    out.put('gave', p.giveItem(sword));
                    p.addTag('seen'); out.put('tag', p.hasTag('seen') + ' ' + p.hasTag('see'));
                    p.setExpLevel(7); out.put('level', p.expLevel);
                  } else {
                    p.addPotionEffect(1, 30, 2, true);
                    n.setMaxHealth(50); n.setHealth(44);
                    out.put('npc', n.name + ' ' + n.health + '/' + n.maxHealth);
                    n.world.setBlock(n.pos.up(3), 'minecraft:gold_block');
                    out.put('held', p.mainhandItem.name + ' ' + p.getMainhandItem().getStackSize());
                    p.storeddata.put('karma', 5); n.world.storeddata.put('gametest', p.storeddata.get('karma') + 1);
                  }
                }
                """);
        StoryNpcEntity npc = npc(helper, "oldscript", NamespacedId.of("storynpcs:test/oldscript"), script);
        npc.mobInteract(player, InteractionHand.MAIN_HAND);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(npc.getScriptMemory().containsKey("level"),
                        "the first click is through: " + npc.getScriptMemory()))
                .thenExecute(() -> npc.mobInteract(player, InteractionHand.MAIN_HAND))
                .thenWaitUntil(() -> helper.assertTrue(npc.getScriptMemory().containsKey("held"),
                        "the second click is through: " + npc.getScriptMemory()))
                .thenExecute(() -> {
                    var memory = new java.util.TreeMap<>(npc.getScriptMemory());
                    helper.assertValueEqual(memory.toString(), "{apples=5.0, gave=true, health=20/20, "
                            + "held=minecraft:apple 3, level=7.0, near=true, npc=" + npc.getName().getString()
                            + " 44/50, tag=true false, took=true false, who=true}", "what the script saw");
                    var sword = player.getInventory().getItem(1);
                    helper.assertValueEqual(sword.getHoverName().getString(), "Tom's \"best\"", "name of the gift");
                    helper.assertValueEqual(sword.get(net.minecraft.core.component.DataComponents.LORE).lines().size(), 2,
                            "lines of its description");
                    helper.assertTrue(player.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED), "speed");
                    helper.assertTrue(helper.getLevel().getBlockState(npc.blockPosition().above(3)).is(Blocks.GOLD_BLOCK),
                            "the block above it");
                    var data = com.storynpcs.runtime.ScriptMemory.of(helper.getLevel().getServer());
                    helper.assertValueEqual(data.recall(player.getUUID(), "karma"), 5.0, "about the player");
                    helper.assertValueEqual(data.recall(null, "gametest"), 6.0, "about the world");
                    data.remember(null, "gametest", null);
                    leave(player);
                })
                .thenSucceed();
    }

    /** One click is one run, also when the NPC has no conversation, and its answer is not covered by another line. */
    @GameTest(template = TEMPLATE, batch = "scripts_oneclick", timeoutTicks = 200)
    public static void oneClickRunsAScriptOnce(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, new BlockPos(4, 1, 2));
        StoryNpcEntity npc = npc(helper, "oneclick", """
                function interact() {
                  storynpcs.setTemp('runs', (storynpcs.getTemp('runs') || 0) + 1);
                  if (context.playerUuid() == null) storynpcs.setTemp('nobody', true);
                  storynpcs.say('Mine');
                }
                """);
        var voice = com.storynpcs.domain.npc.NpcVoice.Moment.INTERACT;
        npc.mobInteract(player, InteractionHand.MAIN_HAND);
        helper.assertTrue(npc.getSpeaker().say(voice, player), "the script has answered already");
        helper.runAfterDelay(5, () -> {
            helper.assertValueEqual(npc.getScriptMemory().toString(), "{runs=1.0}", "runs after one click");
            helper.assertFalse(npc.getSpeaker().say(voice, player), "later it has no line of its own");
            leave(player);
            helper.succeed();
        });
    }

    // ---- fixtures ----

    private static void assertTags(GameTestHelper helper, StoryNpcEntity npc, String... tags) {
        helper.assertTrue(npc.getTags().containsAll(List.of(tags)),
                "expected " + List.of(tags) + ", has " + npc.getTags() + ", is at " + where(helper, npc));
    }

    private static ServerPlayer player(GameTestHelper helper, BlockPos pos) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.moveTo(Vec3.atBottomCenterOf(at(helper, pos)));
        return player;
    }

    private static void leave(ServerPlayer player) {
        player.serverLevel().getEntitiesOfClass(StoryNpcEntity.class, player.getBoundingBox().inflate(24))
                .forEach(StoryNpcEntity::discard);
        player.getServer().getPlayerList().remove(player);
    }

    private static BlockPos at(GameTestHelper helper, BlockPos pos) {
        BlockPos test = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos(test.getX() & ~15, test.getY(), test.getZ() & ~15).offset(pos);
    }

    private static String where(GameTestHelper helper, StoryNpcEntity npc) {
        return npc.position().subtract(Vec3.atLowerCornerOf(at(helper, BlockPos.ZERO)))
                + ", path " + npc.getNavigation().getPath();
    }

    private static void ground(GameTestHelper helper) {
        var level = helper.getLevel();
        level.getEntitiesOfClass(StoryNpcEntity.class, new AABB(at(helper, new BlockPos(8, 2, 8))).inflate(12))
                .forEach(StoryNpcEntity::discard);
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(15, 8, 15))) {
            level.setBlock(at(helper, pos), Blocks.AIR.defaultBlockState(), 18);
        }
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(15, 0, 15))) {
            level.setBlockAndUpdate(at(helper, pos), Blocks.STONE.defaultBlockState());
        }
        DoorGameTests.forgetPaths(level, at(helper, BlockPos.ZERO), at(helper, new BlockPos(15, 8, 15)));
    }

    /** An NPC that stands at {@link #START} with a script of its own. */
    private static StoryNpcEntity npc(GameTestHelper helper, String name, String source) {
        NamespacedId id = NamespacedId.of("storynpcs:test/" + name);
        ScriptDefinition script = new ScriptDefinition();
        script.setSource(NOTE + source);
        script.setHooks(List.of("interact", "arrived", "damaged", "target", "target_lost"));
        script.setCapabilities(List.of("npc.say", "npc.walk", "npc.animate", "npc.command", "npc.attack"));
        return npc(helper, name, id, script);
    }

    private static StoryNpcEntity npc(GameTestHelper helper, String name, NamespacedId id, ScriptDefinition script) {
        script.setId(id);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), BlockPos.ZERO);
        var mod = StoryNpcsAccess.mod(npc);
        mod.getRegistry().registerScript(script);
        mod.getScriptRuntime().unregister(id.toString());
        mod.getScriptRuntime().register(script);

        NpcDefinition definition = new NpcDefinition(id, name);
        definition.getAi().setWatchClosest(false);
        definition.getAi().setMovementType(NpcAi.MovementType.STANDING);
        definition.setScripts(List.of(id));
        Vec3 start = Vec3.atBottomCenterOf(at(helper, START));
        npc.moveTo(start.x, start.y, start.z);
        npc.setStartPosition(npc.blockPosition());
        var service = mod.getApplicationService();
        // The test world is kept between runs; start from a clean definition.
        service.deleteNpc(id);
        service.createNpc(definition);
        npc.setDefinitionId(id.toString());
        return npc;
    }
}

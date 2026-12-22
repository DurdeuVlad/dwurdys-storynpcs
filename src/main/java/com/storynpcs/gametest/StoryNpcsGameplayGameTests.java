package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.function.Consumer;

/**
 * What a server lives with every day: NPCs that stay and come back, and
 * neither their paths nor their drops may take the server down.
 */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StoryNpcsGameplayGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    private StoryNpcsGameplayGameTests() {}

    // ---- staying in the world ----

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void defeatedNpcComesBackToItsPost(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "respawning", def -> def.getStats().setRespawnTimeSeconds(1));
        npc.hurt(npc.damageSources().generic(), Float.MAX_VALUE);
        helper.assertFalse(npc.isAlive(), "the NPC should die first");
        helper.runAfterDelay(60, () -> helper.succeedWhen(() -> {
            helper.assertFalse(npc.isRemoved(), "a respawning NPC must not be deleted with its corpse");
            helper.assertTrue(npc.isAlive() && !npc.isHiddenDefeat(), "the NPC should be back");
            helper.assertTrue(npc.getHealth() == npc.getMaxHealth(), "it should return at full health");
            helper.assertTrue(npc.deathTime == 0, "it must not stay in the death pose");
        }));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void npcWithoutRespawnTimeStaysDead(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "mortal", def -> def.getStats().setRespawnTimeSeconds(0));
        npc.hurt(npc.damageSources().generic(), Float.MAX_VALUE);
        helper.succeedWhen(() -> helper.assertTrue(npc.isRemoved(), "a final death removes the NPC"));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void placedNpcSurvivesPlayersWalkingAway(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "settled", def -> { });
        withPlayer(helper, player -> {
            player.teleportTo(npc.getX() + 400, npc.getY(), npc.getZ());
            for (int i = 0; i < 2000; i++) {
                npc.checkDespawn();
            }
            helper.assertFalse(npc.isRemoved(), "a placed NPC must never despawn");
            leave(player);
            helper.succeed();
        });
    }

    /** Item-merging and vacuum mods empty a dropped stack the moment it enters the world. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void dropsSurviveModsThatCollectItemsAtOnce(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "looted", def -> {
            var inventory = new com.storynpcs.domain.npc.NpcInventory();
            inventory.setDrops(List.of(new com.storynpcs.domain.npc.NpcInventory.DropEntry(
                    com.storynpcs.domain.npc.NpcItemStack.of(NamespacedId.of("minecraft:gold_nugget"), 2, ""), 100)));
            def.setInventory(inventory);
        });
        var area = npc.getBoundingBox().inflate(3);
        int[] collected = {0};
        Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> vacuum = event -> {
            if (event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item
                    && area.contains(item.position())) {
                collected[0] += item.getItem().getCount();
                item.getItem().setCount(0);
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                net.neoforged.neoforge.event.entity.EntityJoinLevelEvent.class, vacuum);
        try {
            npc.hurt(npc.damageSources().generic(), Float.MAX_VALUE);
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(vacuum);
        }
        helper.assertTrue(collected[0] == 2, "the drop should have been collected once, got " + collected[0]);
        helper.succeed();
    }

    /** Reaching the end of a path in the tick a newer one is queued used to crash the server. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void pathMayEndWhileANewOneIsQueued(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "runner", def -> { });
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(npc.onGround(), "the NPC should stand on the floor");
            var navigation = npc.getNavigation();
            var here = npc.blockPosition();
            var lastNode = new net.minecraft.world.level.pathfinder.Node(here.getX(), here.getY(), here.getZ());
            navigation.moveTo(new net.minecraft.world.level.pathfinder.Path(
                    java.util.List.of(lastNode), here, true), 1.0);
            navigation.moveTo(npc.getX() + 1, npc.getY(), npc.getZ(), 1.0);
            navigation.tick();
            helper.assertTrue(navigation.getPath() != null && navigation.getPath().isDone(),
                    "the first path should have ended in this tick");
            helper.assertFalse(navigation.isDone(), "the queued request still counts as under way");
            helper.succeed();
        });
    }

    // ---- fixtures ----

    private static StoryNpcEntity npc(GameTestHelper helper, String name, Consumer<NpcDefinition> setup) {
        NamespacedId id = NamespacedId.of("storynpcs:test/play_" + name);
        NpcDefinition definition = new NpcDefinition(id, name);
        setup.accept(definition);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        // The test world is kept between runs; start from a clean definition.
        mod.getApplicationService().deleteNpc(id);
        mod.getApplicationService().createNpc(definition);
        npc.setDefinitionId(id.toString());
        helper.assertTrue(npc.getDefinition().isPresent(), "definition " + id + " should be created");
        return npc;
    }

    @SuppressWarnings("removal")
    private static void withPlayer(GameTestHelper helper, Consumer<ServerPlayer> body) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)));
        body.accept(player);
    }

    private static void leave(ServerPlayer player) {
        player.getServer().getPlayerList().remove(player);
    }
}

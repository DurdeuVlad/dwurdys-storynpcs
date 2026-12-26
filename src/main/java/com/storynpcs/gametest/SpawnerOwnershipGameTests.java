package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.creator.template.NpcTemplate;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.spawner.NpcSpawnerRuntime;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** A spawner that keeps its NPCs must know them again, whatever happened in between. */
@GameTestHolder("storynpcs")
@PrefixGameTestTemplate(false)
public final class SpawnerOwnershipGameTests {
    private SpawnerOwnershipGameTests() {}

    @GameTest(template = "gametest/empty_3x3x3")
    public static void npcsFrom1201StillBelongToTheirSpawner(GameTestHelper helper) throws Exception {
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        CompoundTag saved = npc.saveWithoutId(new CompoundTag());
        npc.discard();
        saved.remove("NeoForgeData");
        saved.put("ForgeData", TagParser.parseTag("{TemplateSpawner:\"storynpcs:test/old\",StoryNpcTransient:0b,"
                + "\"storynpcs:naturalspawn:storynpcs:test/old\":\"1\",othermod:1b}"));

        StoryNpcEntity moved = StoryNpcRegistry.STORY_NPC.get().create(helper.getLevel());
        moved.load(saved);
        CompoundTag marks = moved.getPersistentData();
        helper.assertTrue(moved.isSpawnerManaged(), "the NPC still belongs to its spawner, got " + marks);
        helper.assertValueEqual(marks.getString(NpcSpawnerRuntime.OWNER_KEY), "storynpcs:test/old", "spawner");
        helper.assertTrue(marks.contains("storynpcs:naturalspawn:storynpcs:test/old"), "natural spawn mark, got " + marks);
        helper.assertFalse(marks.contains("othermod"), "data of other mods is not ours to move");

        // Data written here wins over what 1.20.1 left behind.
        saved.put("NeoForgeData", TagParser.parseTag("{TemplateSpawner:\"storynpcs:test/new\"}"));
        StoryNpcEntity again = StoryNpcRegistry.STORY_NPC.get().create(helper.getLevel());
        again.load(saved);
        helper.assertValueEqual(again.getPersistentData().getString(NpcSpawnerRuntime.OWNER_KEY),
                "storynpcs:test/new", "newer spawner");
        helper.succeed();
    }

    /** An NPC in an unloaded chunk still exists, so its spawner must not send another one. */
    // The far chunk loads in the background while the server runs hundreds of ticks a second.
    @GameTest(template = "gametest/empty_3x3x3", timeoutTicks = 12000)
    public static void unloadedNpcKeepsItsPlaceInTheSpawner(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        var service = mod.getApplicationService();
        var template = new NpcTemplate();
        template.setId(NamespacedId.of("storynpcs:test/keeper_template"));
        template.setDefinition(new NpcDefinition(NamespacedId.of("storynpcs:test/keeper"), "Keeper"));
        helper.assertFalse(service.saveTemplate(template).hasErrors(), "template saved");
        BlockPos anchor = helper.absolutePos(new BlockPos(1, 1, 1));
        var rule = new SpawnerRule();
        rule.setId(NamespacedId.of("storynpcs:test/keeper_spawner"));
        rule.setTemplateId(template.getId());
        rule.setQuota(1);
        rule.setSpawnIntervalTicks(20);
        rule.setCleanupOnChunkUnload(false);
        rule.setDimension(level.dimension().location().toString());
        rule.setAnchorX(anchor.getX());
        rule.setAnchorY(anchor.getY());
        rule.setAnchorZ(anchor.getZ());
        mod.getSpawnerRuntime().resetState(rule.getId());
        helper.assertFalse(service.saveSpawner(rule).hasErrors(), "spawner saved");

        ChunkPos away = new ChunkPos(new ChunkPos(anchor).x, new ChunkPos(anchor).z - 40);
        UUID[] first = new UUID[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertValueEqual(owned(level, rule).size(), 1, "spawned NPCs"))
                .thenExecute(() -> {
                    level.setChunkForced(away.x, away.z, true);
                    level.getChunk(away.x, away.z);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.areEntitiesLoaded(away.toLong()), "far chunk is loaded"))
                .thenExecute(() -> {
                    StoryNpcEntity npc = owned(level, rule).get(0);
                    first[0] = npc.getUUID();
                    npc.setNoAi(true);
                    npc.setNoGravity(true);
                    npc.moveTo(away.getMiddleBlockX(), anchor.getY(), away.getMiddleBlockZ());
                    level.setChunkForced(away.x, away.z, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(first[0]) == null, "far chunk is unloaded"))
                .thenExecuteFor(80, () -> helper.assertTrue(owned(level, rule).isEmpty(),
                        "the spawner sent another NPC although its only one is just unloaded"))
                .thenExecute(() -> {
                    rule.setEnabled(false);
                    service.saveSpawner(rule);
                })
                .thenSucceed();
    }

    private static List<? extends StoryNpcEntity> owned(ServerLevel level, SpawnerRule rule) {
        return level.getEntities(EntityTypeTest.forClass(StoryNpcEntity.class),
                new AABB(new BlockPos(rule.getAnchorX(), rule.getAnchorY(), rule.getAnchorZ())).inflate(2000),
                npc -> rule.getId().toString().equals(
                        npc.getPersistentData().getString(NpcSpawnerRuntime.OWNER_KEY)));
    }
}

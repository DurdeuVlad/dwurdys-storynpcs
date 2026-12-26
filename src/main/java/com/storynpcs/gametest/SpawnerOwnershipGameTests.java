package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.creator.template.NpcTemplate;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.persistence.SpawnerRuntimeStore;
import com.storynpcs.runtime.spawner.NpcSpawnerRuntime;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.List;
import java.util.UUID;

/** A spawner that keeps its NPCs must know them again, whatever happened in between. */
public final class SpawnerOwnershipGameTests {
    private SpawnerOwnershipGameTests() {}

    @GameTest(template = "gametest/empty_3x3x3")
    public static void npcsFrom1201StillBelongToTheirSpawner(GameTestHelper helper) throws Exception {
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        TagValueOutput output = TagValueOutput.createWithContext(
                ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
        npc.saveWithoutId(output);
        CompoundTag saved = output.buildResult();
        npc.discard();
        saved.remove("NeoForgeData");
        saved.put("ForgeData", TagParser.parseCompoundFully("{TemplateSpawner:\"storynpcs:test/old\",StoryNpcTransient:0b,"
                + "\"storynpcs:naturalspawn:storynpcs:test/old\":\"1\",othermod:1b}"));

        StoryNpcEntity moved = StoryNpcRegistry.STORY_NPC.get().create(helper.getLevel(), EntitySpawnReason.LOAD);
        moved.load(TagValueInput.create(
                ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), saved));
        CompoundTag marks = moved.getPersistentData();
        helper.assertTrue(moved.isSpawnerManaged(), "the NPC still belongs to its spawner, got " + marks);
        helper.assertValueEqual(marks.getStringOr(NpcSpawnerRuntime.OWNER_KEY, ""), "storynpcs:test/old", "spawner");
        helper.assertTrue(marks.contains("storynpcs:naturalspawn:storynpcs:test/old"), "natural spawn mark, got " + marks);
        helper.assertFalse(marks.contains("othermod"), "data of other mods is not ours to move");

        // Data written here wins over what 1.20.1 left behind.
        saved.put("NeoForgeData", TagParser.parseCompoundFully("{TemplateSpawner:\"storynpcs:test/new\"}"));
        StoryNpcEntity again = StoryNpcRegistry.STORY_NPC.get().create(helper.getLevel(), EntitySpawnReason.LOAD);
        again.load(TagValueInput.create(
                ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), saved));
        helper.assertValueEqual(again.getPersistentData().getStringOr(NpcSpawnerRuntime.OWNER_KEY, ""),
                "storynpcs:test/new", "newer spawner");
        helper.succeed();
    }

    /** An NPC in an unloaded chunk still exists, so its spawner must not send another one. */
    // The far chunk loads in the background while the server runs hundreds of ticks a second.
    @GameTest(template = "gametest/empty_3x3x3", timeoutTicks = 12000, batch = "spawner_unload")
    public static void unloadedNpcKeepsItsPlaceInTheSpawner(GameTestHelper helper) {
        farNpcKeepsItsPlace(helper, "keeper", false);
    }

    /** The same when the chunk unloads because the server stops, which the spawner does not see. */
    @GameTest(template = "gametest/empty_3x3x3", timeoutTicks = 12000, batch = "spawner_restart")
    public static void farNpcKeepsItsPlaceOverARestart(GameTestHelper helper) {
        farNpcKeepsItsPlace(helper, "restart_keeper", true);
    }

    private static void farNpcKeepsItsPlace(GameTestHelper helper, String name, boolean restart) {
        ServerLevel level = helper.getLevel();
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        var service = mod.getApplicationService();
        var template = new NpcTemplate();
        template.setId(NamespacedId.of("storynpcs:test/" + name + "_template"));
        template.setDefinition(new NpcDefinition(NamespacedId.of("storynpcs:test/" + name), "Keeper"));
        helper.assertFalse(service.saveTemplate(template).hasErrors(), "template saved");
        BlockPos anchor = helper.absolutePos(new BlockPos(1, 1, 1));
        var rule = new SpawnerRule();
        rule.setId(NamespacedId.of("storynpcs:test/" + name + "_spawner"));
        rule.setTemplateId(template.getId());
        rule.setQuota(1);
        rule.setSpawnIntervalTicks(20);
        rule.setCleanupOnChunkUnload(false);
        rule.setDimension(level.dimension().identifier().toString());
        rule.setAnchorX(anchor.getX());
        rule.setAnchorY(anchor.getY());
        rule.setAnchorZ(anchor.getZ());

        ChunkPos away = new ChunkPos(anchor.getX() >> 4, (anchor.getZ() >> 4) - 40);
        UUID[] first = new UUID[1];
        SpawnerRuntimeStore store = mod.getSpawnerRuntimeStore();
        level.setChunkForced(away.x(), away.z(), true);
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.areEntitiesLoaded(away.pack()), "far chunk is loaded"))
                .thenExecute(() -> {
                    level.getChunk(away.x(), away.z());
                    // The test world is kept: a run at the same place may have left its NPC here.
                    owned(level, rule).forEach(StoryNpcEntity::discard);
                    mod.getSpawnerRuntime().resetState(rule.getId());
                    helper.assertFalse(service.saveSpawner(rule).hasErrors(), "spawner saved");
                })
                .thenWaitUntil(() -> helper.assertValueEqual(owned(level, rule).size(), 1, "spawned NPCs"))
                .thenExecute(() -> {
                    StoryNpcEntity npc = owned(level, rule).get(0);
                    first[0] = npc.getUUID();
                    npc.setNoAi(true);
                    npc.setNoGravity(true);
                    npc.snapTo(away.getMiddleBlockX(), anchor.getY(), away.getMiddleBlockZ());
                    if (restart) {
                        // What a stop looks like: a save, then no ledger while the chunks unload.
                        NeoForge.EVENT_BUS.post(new LevelEvent.Save(level));
                        rule.setEnabled(false);
                        service.saveSpawner(rule);
                        mod.setSpawnerRuntimeStore(null);
                    }
                    level.setChunkForced(away.x(), away.z(), false);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(first[0]) == null, "far chunk is unloaded"));
        if (restart) {
            sequence = sequence.thenExecute(() -> {
                mod.setSpawnerRuntimeStore(store);
                rule.setEnabled(true);
                service.saveSpawner(rule);
            });
        }
        // A missing NPC is given up after 400 ticks.
        sequence.thenExecuteFor(500, () -> helper.assertTrue(owned(level, rule).isEmpty(),
                        "the spawner sent another NPC although its only one is just unloaded"))
                .thenExecute(() -> level.setChunkForced(away.x(), away.z(), true))
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(first[0]) != null, "the NPC is back"))
                .thenExecuteFor(40, () -> helper.assertValueEqual(owned(level, rule).size(), 1, "NPCs"))
                .thenExecute(() -> {
                    rule.setEnabled(false);
                    service.saveSpawner(rule);
                    owned(level, rule).forEach(StoryNpcEntity::discard);
                    level.setChunkForced(away.x(), away.z(), false);
                })
                .thenSucceed();
    }

    private static List<? extends StoryNpcEntity> owned(ServerLevel level, SpawnerRule rule) {
        return level.getEntities(EntityTypeTest.forClass(StoryNpcEntity.class),
                new AABB(new BlockPos(rule.getAnchorX(), rule.getAnchorY(), rule.getAnchorZ())).inflate(2000),
                npc -> rule.getId().toString().equals(
                        npc.getPersistentData().getStringOr(NpcSpawnerRuntime.OWNER_KEY, "")));
    }
}

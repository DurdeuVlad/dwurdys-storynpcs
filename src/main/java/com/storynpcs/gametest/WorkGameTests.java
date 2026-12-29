package com.storynpcs.gametest;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobInstance;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.runtime.job.NpcJobRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/**
 * Builders and farmers do their work where one can see it. Everything happens
 * inside one chunk, the only one that is sure to run, so every test has a
 * batch of its own.
 */
public final class WorkGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final String HUT = "gametest_hut";
    /** The hut is 5 by 5 blocks and 4 high, with a door in the north wall. */
    private static final BlockPos SITE = new BlockPos(5, 1, 5);
    private static final BlockPos DOOR = SITE.offset(2, 0, 0);
    private static final BlockPos BARREL = SITE.offset(1, 0, 3);

    private WorkGameTests() {}

    // ---- building ----

    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "work_build")
    public static void builderWalksAroundTheHouseItBuilds(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity npc = builder(helper, "walks", SITE, job -> job.setBuildBlocksPerSecond(20));
        npc.setYRot(90);
        Set<String> sides = new HashSet<>();
        helper.onEachTick(() -> {
            if (npc.swinging) {
                sides.add(side(helper, npc));
            }
        });
        helper.succeedWhen(() -> {
            assertHutStands(helper);
            helper.assertTrue(sides.containsAll(Set.of("north", "south", "west", "east")),
                    "it worked on all four sides, not only " + sides);
            assertRests(helper, npc);
            helper.assertTrue(npc.level().noCollision(npc), "it does not stand in a wall, is at " + where(helper, npc));
            leave(player);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "work_repair")
    public static void builderRepairsWhatIsMissingAndNothingElse(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        var level = helper.getLevel();
        StoryNpcEntity npc = builder(helper, "repairs", SITE, job -> job.setBuildBlocksPerSecond(100));
        helper.startSequence()
                .thenWaitUntil(() -> {
                    assertHutStands(helper);
                    assertRests(helper, npc);
                })
                .thenExecute(() -> {
                    var barrel = (BarrelBlockEntity) level.getBlockEntity(at(helper, BARREL));
                    barrel.setItem(5, new ItemStack(Items.DIAMOND));
                    ((DoorBlock) Blocks.OAK_DOOR).setOpen(null, level, level.getBlockState(at(helper, DOOR)),
                            at(helper, DOOR), true);
                    for (int y = 0; y < 4; y++) {
                        level.removeBlock(at(helper, SITE.offset(4, y, 4)), false);
                    }
                })
                .thenWaitUntil(() -> assertHutStands(helper))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(at(helper, DOOR)).getValue(DoorBlock.OPEN),
                            "the open door is left alone");
                    helper.assertTrue(((BarrelBlockEntity) level.getBlockEntity(at(helper, BARREL)))
                            .getItem(5).is(Items.DIAMOND), "the barrel keeps what is in it");
                })
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 900, batch = "work_locked_in")
    public static void builderThatCannotGetOutFinishesAllTheSame(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        BlockPos cell = new BlockPos(1, 1, 1);
        for (BlockPos pos : BlockPos.betweenClosed(cell.offset(-1, 0, -1), cell.offset(1, 2, 1))) {
            if (pos.getX() != cell.getX() || pos.getZ() != cell.getZ()) {
                set(helper, pos, Blocks.GLASS);
            }
        }
        StoryNpcEntity npc = builder(helper, "locked_in", SITE, job -> job.setBuildBlocksPerSecond(100));
        helper.runAfterDelay(1, () -> { // the site is where it stood first
            Vec3 inside = Vec3.atBottomCenterOf(at(helper, cell));
            npc.teleportTo(inside.x, inside.y, inside.z);
        });
        helper.succeedWhen(() -> {
            assertHutStands(helper);
            leave(player);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "work_still")
    public static void builderThatMayNotWalkBuildsFromItsPlace(GameTestHelper helper) {
        ground(helper);
        BlockPos beside = SITE.offset(-1, 0, 0);
        StoryNpcEntity npc = builder(helper, "still", beside, job -> job.setWalkToWork(false));
        Vec3 start = npc.position();
        helper.onEachTick(() -> helper.assertTrue(npc.position().distanceTo(start) < 0.5, "it stays where it is"));
        helper.succeedWhen(() -> {
            assertHutStands(helper, beside);
            npc.discard();
        });
    }

    /** An NPC from 1.4 whose building looks different now. */
    @GameTest(template = TEMPLATE, timeoutTicks = 900, batch = "work_old_building")
    public static void builderLeavesItsOldBuildingAloneUntilThePlaceIsClear(GameTestHelper helper) {
        ground(helper);
        var level = helper.getLevel();
        StoryNpcEntity npc = builder(helper, "old_building", SITE, job -> {
            job.setBuildSchematicId(NamespacedId.of("storynpcs", "stall"));
            job.setBuildBlocksPerSecond(100);
        });
        npc.setNoAi(true);
        BlockPos end = SITE.offset(6, 4, 4);
        for (BlockPos pos : BlockPos.betweenClosed(SITE.offset(1, 0, 2), SITE.offset(5, 2, 2))) {
            set(helper, pos, Blocks.BIRCH_PLANKS);
        }
        CompoundTag saved = saved(npc);
        saved.putInt(com.storynpcs.entity.EntityDataRevision.KEY, 1);
        load(npc, saved);
        helper.startSequence()
                .thenIdle(120)
                // Saved again by this version, it still knows.
                .thenExecute(() -> load(npc, saved(npc)))
                .thenIdle(220)
                .thenExecute(() -> {
                    for (BlockPos pos : BlockPos.betweenClosed(SITE, end)) {
                        var state = level.getBlockState(at(helper, pos));
                        helper.assertTrue(state.isAir() || state.is(Blocks.BIRCH_PLANKS),
                                "nothing is added to the old building, found " + state);
                    }
                    BlockPos.betweenClosed(SITE, end).forEach(pos -> set(helper, pos, Blocks.AIR));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        level.getBlockState(at(helper, SITE.offset(3, 4, 2))).is(net.minecraft.tags.BlockTags.WOOL),
                        "the new stall gets its roof"))
                .thenExecute(npc::discard)
                .thenSucceed();
    }

    /** Up to 1.6 the game cut the health of NPCs to 1024, whatever their file said. */
    @GameTest(template = TEMPLATE)
    public static void giantFromAnOlderVersionIsNotWounded(GameTestHelper helper) {
        var mod = com.storynpcs.StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId id = NamespacedId.of("storynpcs:test/old_giant");
        var definition = new com.storynpcs.domain.npc.NpcDefinition(id, "Giant");
        definition.getStats().setMaxHealth(3000);
        mod.getApplicationService().deleteNpc(id);
        mod.getApplicationService().createNpc(definition);
        StoryNpcEntity npc = helper.spawn(com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        npc.setDefinitionId(id.toString());
        CompoundTag saved = saved(npc);
        saved.putInt(com.storynpcs.entity.EntityDataRevision.KEY, 2);
        for (float[] health : new float[][] {{1024, 3000}, {512, 1500}}) {
            saved.putFloat("Health", health[0]);
            load(npc, saved);
            helper.assertTrue(Math.abs(npc.getHealth() - health[1]) < 0.5, "expected " + health[1] + ", got " + npc.getHealth());
        }
        load(npc, saved(npc));
        helper.assertTrue(Math.abs(npc.getHealth() - 1500) < 0.5, "only once, got " + npc.getHealth());
        npc.discard();
        mod.getApplicationService().deleteNpc(id);
        helper.succeed();
    }

    /** Until 1.9 it let go of chunks that an operator or another NPC still kept loaded. */
    // The land is made meanwhile, and the ticks of a test server do not wait for it.
    @GameTest(template = TEMPLATE, timeoutTicks = 6000, batch = "work_chunk_loader")
    public static void anNpcLetsGoOnlyOfTheChunksItKeepsLoadedItself(GameTestHelper helper) {
        var level = helper.getLevel();
        ChunkPos middle = ChunkPos.containing(helper.absolutePos(BlockPos.ZERO).offset(-900, 0, 900));
        BlockPos inMiddle = middle.getMiddleBlockPosition(100);
        BlockPos beside = inMiddle.offset(16, 0, 0);
        level.setChunkForced(middle.x(), middle.z(), true); // what /forceload does
        StoryNpcEntity first = chunkLoader(level, inMiddle);
        StoryNpcEntity second = chunkLoader(level, inMiddle);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(beside), "they keep it loaded"))
                .thenExecute(() -> {
                    helper.assertTrue(!level.getForceLoadedChunks().contains(ChunkPos.containing(beside).pack()),
                            "it is not in the list of /forceload");
                    first.discard();
                })
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(level.isPositionEntityTicking(beside), "the second still keeps it loaded");
                    second.discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(!level.isPositionEntityTicking(beside), "nobody keeps it loaded"))
                .thenExecuteAfter(20, () -> {
                    helper.assertTrue(level.getForceLoadedChunks().contains(middle.pack()), "the operator still does");
                    helper.assertTrue(level.isPositionEntityTicking(inMiddle), "so it still runs");
                    level.setChunkForced(middle.x(), middle.z(), false);
                })
                .thenSucceed();
    }

    /** Up to 1.9 it used the list of /forceload itself, and nobody else would take the chunk off that list. */
    @GameTest(template = TEMPLATE, batch = "work_chunk_loader")
    public static void chunksFromAnOlderVersionAreHandedOver(GameTestHelper helper) {
        var level = helper.getLevel();
        ChunkPos chunk = ChunkPos.containing(helper.absolutePos(BlockPos.ZERO).offset(-900, 0, 1300));
        StoryNpcEntity npc = chunkLoader(level, chunk.getMiddleBlockPosition(100));
        CompoundTag saved = saved(npc);
        for (boolean old : new boolean[] {true, false}) {
            saved.putBoolean(StoryNpcEntity.OWN_CHUNK_TICKETS, !old);
            load(npc, saved);
            level.setChunkForced(chunk.x(), chunk.z(), true);
            keepLoaded(npc);
            helper.assertTrue(level.getForceLoadedChunks().contains(chunk.pack()) == !old,
                    "saved by an old version: " + old);
        }
        npc.discard();
        level.setChunkForced(chunk.x(), chunk.z(), false);
        helper.succeed();
    }

    /** Keeps its own chunk and the eight around it loaded, and has begun with it. */
    private static StoryNpcEntity chunkLoader(ServerLevel level, BlockPos pos) {
        var service = StoryNpcsAccess.mod(level).getApplicationService();
        NamespacedId id = NamespacedId.of("storynpcs:test/chunk_loader");
        if (StoryNpcsAccess.mod(level).getRegistry().getNpc(id).isEmpty()) {
            var definition = new NpcDefinition(id, "Loader");
            var job = new JobConfig(JobType.CHUNK_LOADER);
            job.setChunkRadius(1);
            definition.setJob(job);
            service.createNpc(definition);
        }
        level.getChunk(pos);
        var npc = new StoryNpcEntity(StoryNpcRegistry.STORY_NPC.get(), level);
        npc.setNoGravity(true);
        npc.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        npc.setDefinitionId(id.toString());
        level.addFreshEntity(npc);
        keepLoaded(npc);
        return npc;
    }

    private static void keepLoaded(StoryNpcEntity npc) {
        NpcJobRuntime.run(npc, new JobInstance(npc.getUUID(), npc.getDefinition().orElseThrow().getJob()));
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "work_all_buildings")
    public static void everyBuildingOfTheModStandsAsDesigned(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO).offset(-600, 60, -400);
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 4; z++) {
                level.setChunkForced((origin.getX() >> 4) + x, (origin.getZ() >> 4) + z, true);
            }
        }
        List<String> wrong = new ArrayList<>();
        int turns = 0;
        int seen = 0;
        for (String name : SchematicStore.list(level.getServer())) {
            if (!SchematicStore.isBundled(level.getServer(), name)) {
                continue;
            }
            seen++;
            var plan = com.storynpcs.domain.schematic.BuildPlan.of(
                    SchematicStore.load(level.getServer(), name).schematic().orElseThrow(), turns);
            var placer = new com.storynpcs.service.SchematicPlacer(level, origin, turns++);
            var cells = plan.placements();
            for (var cell : cells) {
                var state = placer.state(cell);
                if (state.isEmpty()) {
                    wrong.add(name + ": unknown block " + cell.palette());
                } else {
                    level.setBlock(placer.at(cell), state.get(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
            // Nothing may fall off or change its shape when a player touches the block beside it.
            for (var cell : cells) {
                BlockPos pos = placer.at(cell);
                var state = level.getBlockState(pos);
                if (!state.canSurvive(level, pos) || Block.updateFromNeighbourShapes(state, level, pos) != state) {
                    wrong.add(name + " at " + cell.dx() + " " + cell.dy() + " " + cell.dz() + ": " + state
                            + " becomes " + Block.updateFromNeighbourShapes(state, level, pos));
                }
            }
            for (var cell : cells) {
                level.setBlock(placer.at(cell), Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
        wrong.forEach(line -> com.storynpcs.StoryNpcs.LOGGER.warn("Building {}", line));
        helper.assertTrue(seen == 28, "all buildings are there, not " + seen);
        helper.assertTrue(wrong.isEmpty(), wrong.size() + " blocks are wrong, first " + wrong.stream().findFirst().orElse(""));
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600, batch = "work_no_ai")
    public static void builderWithoutAiGoesOnBuilding(GameTestHelper helper) {
        ground(helper);
        StoryNpcEntity npc = builder(helper, "no_ai", SITE.offset(-1, 0, 0),
                job -> job.setBuildBlocksPerSecond(40));
        npc.setNoAi(true);
        helper.succeedWhen(() -> {
            assertHutStands(helper, SITE.offset(-1, 0, 0));
            npc.discard();
        });
    }

    // ---- farming ----

    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "work_grow")
    public static void farmerWalksThroughTheFieldAndLeavesTheHarvest(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        field(helper, 0);
        StoryNpcEntity npc = farmer(helper, "grows", job -> { });
        double[] farthest = {0};
        Vec3 start = npc.position();
        helper.onEachTick(() -> {
            if (npc.swinging) {
                farthest[0] = Math.max(farthest[0], npc.position().distanceTo(start));
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(crops(helper, 7) == 25, "all is ripe, not only " + crops(helper, 7)
                    + ", field" + field(helper) + ", at " + where(helper, npc));
            helper.assertTrue(farthest[0] > 4, "it worked across the field, " + farthest[0]);
            assertRests(helper, npc);
            helper.assertTrue(items(helper).isEmpty(), "nothing is cut");
            leave(player);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "work_harvest")
    public static void farmerBringsTheHarvestToTheBarrel(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        field(helper, 7);
        BlockPos barrel = new BlockPos(10, 1, 3);
        set(helper, barrel, Blocks.BARREL);
        farmer(helper, "harvests", job -> job.setFarmHarvest(true));
        helper.succeedWhen(() -> {
            var storage = (BarrelBlockEntity) helper.getLevel().getBlockEntity(at(helper, barrel));
            int wheat = storage.countItem(Items.WHEAT);
            helper.assertTrue(wheat >= 30, "the wheat is in the barrel, " + wheat);
            helper.assertTrue(fieldIsSown(helper), "every crop was sown again: " + field(helper));
            helper.assertTrue(items(helper).isEmpty(), "nothing lies around: " + items(helper));
            leave(player);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "work_full")
    public static void farmerWithAFullBarrelLeavesTheCropsStanding(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        field(helper, 7);
        BlockPos barrel = new BlockPos(10, 1, 3);
        set(helper, barrel, Blocks.BARREL);
        var storage = (BarrelBlockEntity) helper.getLevel().getBlockEntity(at(helper, barrel));
        for (int slot = 0; slot < storage.getContainerSize(); slot++) {
            storage.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        farmer(helper, "full", job -> job.setFarmHarvest(true));
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(crops(helper, 7) == 25, "the crops stay:" + field(helper));
            helper.assertTrue(items(helper).isEmpty(), "nothing is dropped");
            leave(player);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600, batch = "work_no_chest")
    public static void farmerWithoutAChestDropsTheHarvest(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        field(helper, 7);
        farmer(helper, "drops", job -> job.setFarmHarvest(true));
        helper.succeedWhen(() -> {
            helper.assertTrue(items(helper).stream().anyMatch(item -> item.getItem().is(Items.WHEAT)), "wheat to pick up");
            helper.assertTrue(fieldIsSown(helper), "every crop was sown again: " + field(helper));
            leave(player);
        });
    }

    // ---- being seen ----

    @GameTest(template = TEMPLATE, timeoutTicks = 700, batch = "work_talk")
    public static void farmerStopsForAPlayerWhoSpeaksToIt(GameTestHelper helper) {
        ground(helper);
        field(helper, 0);
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity npc = farmer(helper, "talks", job -> job.setFarmHarvest(true));
        Vec3[] stop = new Vec3[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(npc.swinging, "it is at work"))
                .thenExecute(() -> {
                    player.snapTo(npc.position().add(1.5, 0, 0));
                    npc.mobInteract(player, InteractionHand.MAIN_HAND);
                })
                .thenIdle(12)
                .thenExecute(() -> stop[0] = npc.position())
                .thenIdle(35)
                .thenExecute(() -> {
                    helper.assertTrue(npc.position().distanceTo(stop[0]) < 0.1, "it stays with the player");
                    helper.assertFalse(npc.swinging, "it does not work meanwhile");
                })
                .thenWaitUntil(() -> helper.assertTrue(npc.position().distanceTo(stop[0]) > 1 && npc.swinging,
                        "it goes back to work"))
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "work_swing")
    public static void aSwingMovesTheArm(GameTestHelper helper) {
        ground(helper);
        StoryNpcEntity npc = npc(helper, "swings", new BlockPos(2, 1, 2), def -> { });
        npc.swing(InteractionHand.MAIN_HAND);
        float[] most = {0};
        helper.onEachTick(() -> most[0] = Math.max(most[0], npc.getAttackAnim(1.0F)));
        helper.succeedWhen(() -> {
            helper.assertTrue(most[0] > 0.5F, "the arm moves, " + most[0]);
            helper.assertFalse(npc.swinging, "the swing comes to an end");
        });
    }

    // ---- fixtures ----

    /** NPCs walk only while somebody is near who could see it. Call {@link #leave} at the end. */
    static ServerPlayer onlooker(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.snapTo(Vec3.atBottomCenterOf(at(helper, new BlockPos(14, 1, 1))));
        return player;
    }

    static void leave(ServerPlayer player) {
        player.level().getEntitiesOfClass(StoryNpcEntity.class, player.getBoundingBox().inflate(24))
                .forEach(StoryNpcEntity::discard); // or it goes on working beside the next test
        player.level().getServer().getPlayerList().remove(player);
    }

    /** World position of a place on the flat ground of the test. */
    static BlockPos at(GameTestHelper helper, BlockPos pos) {
        BlockPos test = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos(test.getX() & ~15, test.getY(), test.getZ() & ~15).offset(pos);
    }

    static void set(GameTestHelper helper, BlockPos pos, Block block) {
        helper.getLevel().setBlockAndUpdate(at(helper, pos), block.defaultBlockState());
    }

    static void ground(GameTestHelper helper) {
        // Whoever is left over from an earlier test in the same chunk.
        var level = helper.getLevel();
        level.getEntitiesOfClass(StoryNpcEntity.class, area(helper)).forEach(StoryNpcEntity::discard);
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(15, 8, 15))) {
            level.setBlock(at(helper, pos), Blocks.AIR.defaultBlockState(), 18);
        }
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(15, 0, 15))) {
            set(helper, pos, Blocks.STONE);
        }
        // A farmer looks up to 16 blocks away for a chest, so one that a test next door left counts too.
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                BlockPos chunk = at(helper, new BlockPos(x * 16, 0, z * 16));
                if (level.isLoaded(chunk)) {
                    List.copyOf(level.getChunkAt(chunk).getBlockEntities().values()).stream()
                            .filter(BarrelBlockEntity.class::isInstance)
                            .forEach(barrel -> level.removeBlock(barrel.getBlockPos(), false));
                }
            }
        }
        DoorGameTests.forgetPaths(helper.getLevel(), at(helper, BlockPos.ZERO), at(helper, new BlockPos(15, 8, 15)));
        items(helper).forEach(ItemEntity::discard);
    }

    static AABB area(GameTestHelper helper) {
        return new AABB(at(helper, new BlockPos(8, 2, 8))).inflate(12);
    }

    private static List<ItemEntity> items(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, area(helper));
    }

    /**
     * The light is worked out on a thread of its own. Under a roof that {@link #ground} has just removed it can still
     * be dark for a tick, and then all crops pop off as soon as one block of the soil dries.
     */
    private static void waitForLight(GameTestHelper helper) {
        var chunks = helper.getLevel().getChunkSource();
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(4, 1, 4), new BlockPos(8, 1, 8))) {
            while (helper.getLevel().getRawBrightness(at(helper, pos), 0) < 15) {
                helper.assertTrue(System.nanoTime() < until, "the field gets daylight");
                chunks.getLightEngine().tryScheduleUpdate();
                chunks.pollTask();
                LockSupport.parkNanos(100_000);
            }
        }
    }

    /** Five by five blocks of wheat. */
    private static void field(GameTestHelper helper, int age) {
        waitForLight(helper);
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(4, 0, 4), new BlockPos(8, 0, 8))) {
            var level = helper.getLevel();
            level.setBlockAndUpdate(at(helper, pos),
                    Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, 7));
            level.setBlock(at(helper, pos.above()), ((CropBlock) Blocks.WHEAT).getStateForAge(age), 18);
        }
    }

    private static int crops(GameTestHelper helper, int age) {
        int found = 0;
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(4, 1, 4), new BlockPos(8, 1, 8))) {
            var state = helper.getLevel().getBlockState(at(helper, pos));
            if (state.is(Blocks.WHEAT) && state.getValue(CropBlock.AGE) == age) {
                found++;
            }
        }
        return found;
    }

    /** What stands on the field, row by row, to read when a test fails. */
    private static String field(GameTestHelper helper) {
        var rows = new StringBuilder();
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(4, 1, 4), new BlockPos(8, 1, 8))) {
            var state = helper.getLevel().getBlockState(at(helper, pos));
            rows.append(pos.getX() == 4 ? " " : "").append(state.is(Blocks.WHEAT) ? state.getValue(CropBlock.AGE)
                    : helper.getLevel().getBlockState(at(helper, pos.below())).is(Blocks.DIRT) ? "d" : "-");
        }
        return rows.toString();
    }

    private static boolean fieldIsSown(GameTestHelper helper) {
        int found = 0;
        for (int age = 0; age <= 7; age++) {
            found += crops(helper, age);
        }
        return found == 25;
    }

    // ---- other jobs ----

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "work_heal")
    public static void healerLiftsItsArmOnlyWhenItHeals(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity npc = worker(helper, "heals", JobType.HEALER, job -> { });
        player.snapTo(npc.position().add(3, 0, 0));
        helper.startSequence()
                .thenIdle(45)
                .thenExecute(() -> {
                    helper.assertFalse(npc.swinging, "nobody is hurt");
                    player.setHealth(10);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(npc.swinging, "it lifts its arm");
                    helper.assertTrue(player.getHealth() > 10, "the player is healed");
                })
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "work_bard")
    public static void bardPlaysOnlyForListeners(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity npc = worker(helper, "plays", JobType.BARD, job -> job.setEffectRadiusBlocks(4));
        helper.startSequence()
                .thenIdle(45)
                .thenExecute(() -> {
                    helper.assertFalse(npc.swinging, "nobody listens");
                    player.snapTo(npc.position().add(2, 0, 0));
                })
                .thenWaitUntil(() -> helper.assertTrue(npc.swinging, "it plays"))
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "work_gift")
    public static void giverHandsOverItsGiftOnce(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity npc = worker(helper, "gives", JobType.ITEM_GIVER, job -> {
            job.setItemId(NamespacedId.of("minecraft", "bread"));
            job.setItemCount(2);
        });
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    player.snapTo(npc.position().add(1.5, 0, 0));
                    npc.giveJobItemTo(player, npc.getDefinition().orElseThrow());
                    helper.assertTrue(npc.swinging, "it holds out its hand");
                    helper.assertTrue(player.getInventory().countItem(Items.BREAD) == 2, "the player has the bread");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    npc.giveJobItemTo(player, npc.getDefinition().orElseThrow());
                    helper.assertFalse(npc.swinging, "there is nothing to hand over the second time");
                    helper.assertTrue(player.getInventory().countItem(Items.BREAD) == 2, "no second gift");
                })
                .thenExecute(() -> leave(player))
                .thenSucceed();
    }

    static StoryNpcEntity worker(GameTestHelper helper, String name, JobType type, Consumer<JobConfig> setup) {
        return npc(helper, name, new BlockPos(2, 1, 3), def -> {
            JobConfig job = new JobConfig(type);
            setup.accept(job);
            def.setJob(job);
        });
    }

    private static StoryNpcEntity farmer(GameTestHelper helper, String name, Consumer<JobConfig> setup) {
        return npc(helper, name, new BlockPos(2, 1, 3), def -> {
            JobConfig job = new JobConfig(JobType.FARMER);
            job.setTickPeriod(8);
            setup.accept(job);
            def.setJob(job);
        });
    }

    private static StoryNpcEntity builder(GameTestHelper helper, String name, BlockPos pos, Consumer<JobConfig> setup) {
        writeHut();
        return npc(helper, name, pos, def -> {
            JobConfig job = new JobConfig(JobType.BUILDER);
            job.setBuildSchematicId(NamespacedId.of("storynpcs", HUT));
            setup.accept(job);
            def.setJob(job);
        });
    }

    private static final List<String> PALETTE = List.of("minecraft:air", "minecraft:stone_bricks",
            "minecraft:oak_door[facing=south,half=lower]", "minecraft:oak_door[facing=south,half=upper]",
            "minecraft:barrel[facing=up]", "minecraft:wall_torch[facing=south]");

    /** What the plan of the hut has at a place, as an index into {@link #PALETTE}. */
    private static int hut(int x, int y, int z) {
        if (x == 2 && z == 0 && y < 2) {
            return 2 + y;
        }
        if (x == 1 && z == 3 && y == 0) {
            return 4;
        }
        if (x == 3 && z == 1 && y == 2) {
            return 5;
        }
        return x == 0 || x == 4 || z == 0 || z == 4 || y == 3 ? 1 : 0;
    }

    private static void writeHut() {
        CompoundTag palette = new CompoundTag();
        for (int i = 0; i < PALETTE.size(); i++) {
            palette.putInt(PALETTE.get(i), i);
        }
        byte[] blocks = new byte[5 * 4 * 5];
        for (int y = 0; y < 4; y++) {
            for (int z = 0; z < 5; z++) {
                for (int x = 0; x < 5; x++) {
                    blocks[(y * 5 + z) * 5 + x] = (byte) hut(x, y, z);
                }
            }
        }
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version());
        root.putShort("Width", (short) 5);
        root.putShort("Height", (short) 4);
        root.putShort("Length", (short) 5);
        root.putInt("PaletteMax", PALETTE.size());
        root.put("Palette", palette);
        root.putByteArray("BlockData", blocks);
        try {
            Files.createDirectories(SchematicStore.creatorDir());
            NbtIo.writeCompressed(root, SchematicStore.creatorDir().resolve(HUT + ".schem"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void assertHutStands(GameTestHelper helper) {
        assertHutStands(helper, SITE);
    }

    private static void assertHutStands(GameTestHelper helper, BlockPos site) {
        for (int y = 0; y < 4; y++) {
            for (int z = 0; z < 5; z++) {
                for (int x = 0; x < 5; x++) {
                    var found = helper.getLevel().getBlockState(at(helper, site.offset(x, y, z)));
                    String wanted = PALETTE.get(hut(x, y, z)).replaceAll("\\[.*", "");
                    String is = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(found.getBlock()).toString();
                    helper.assertTrue(is.equals(wanted), "at " + x + " " + y + " " + z + " is " + is + ", not " + wanted);
                }
            }
        }
    }

    private static String side(GameTestHelper helper, StoryNpcEntity npc) {
        Vec3 pos = npc.position().subtract(Vec3.atLowerCornerOf(at(helper, SITE)));
        return pos.z < 0 ? "north" : pos.z > 5 ? "south" : pos.x < 0 ? "west" : pos.x > 5 ? "east" : "inside";
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "work_pushed")
    public static void whoWasPushedAwayGoesBackToItsPlace(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity keeper = npc(helper, "pushed_keeper", new BlockPos(3, 1, 3), def -> { });
        StoryNpcEntity moved = npc(helper, "pushed_moved", new BlockPos(12, 1, 3), def -> { });
        Vec3 home = keeper.position();
        for (int i = 0; i < 60; i++) {
            helper.runAfterDelay(5 + i, () -> {
                for (StoryNpcEntity one : List.of(keeper, moved)) {
                    player.snapTo(one.getX(), one.getY(), one.getZ() - 0.3);
                    one.push(player);
                }
            });
        }
        BlockPos other = at(helper, new BlockPos(12, 1, 12));
        helper.runAfterDelay(66, () -> {
            helper.assertTrue(keeper.position().distanceTo(home) > 1.5, "it was pushed away, is at " + where(helper, keeper));
            player.snapTo(home.x - 2, home.y, home.z);
            moved.teleportTo(helper.getLevel(), other.getX() + 0.5, other.getY(), other.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
        });
        helper.runAfterDelay(260, () -> {
            helper.assertTrue(keeper.position().distanceTo(home) < 0.05, "it is back, and exactly there: " + where(helper, keeper));
            helper.assertTrue(moved.position().distanceTo(Vec3.atBottomCenterOf(other)) < 0.5,
                    "one that was brought to another place stays there: " + where(helper, moved));
            leave(player);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "work_hit")
    public static void whoWasKnockedBackByOneHitGoesBackToItsPlace(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity keeper = npc(helper, "hit_keeper", new BlockPos(5, 1, 5), def -> { });
        Vec3 home = keeper.position();
        player.snapTo(home.x, home.y, home.z - 2);
        double[] farthest = {0};
        helper.runAfterDelay(5, () -> {
            keeper.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1);
            keeper.knockback(1, player.getX() - keeper.getX(), player.getZ() - keeper.getZ());
        });
        helper.onEachTick(() -> farthest[0] = Math.max(farthest[0], keeper.position().distanceTo(home)));
        helper.runAfterDelay(30, () -> helper.assertTrue(farthest[0] > 1, "the hit threw it back, only " + farthest[0]));
        helper.runAfterDelay(200, () -> {
            helper.assertTrue(keeper.position().distanceTo(home) < 0.05, "it is back, and exactly there: " + where(helper, keeper));
            leave(player);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "work_fight_post")
    public static void aGuardThatStandsGoesBackToItsPostAfterAFight(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        BlockPos post = new BlockPos(3, 1, 3);
        StoryNpcEntity guard = npc(helper, "post_guard", post, def -> def.getStats().setMaxHealth(500));
        StoryNpcEntity stray = npc(helper, "post_stray", new BlockPos(3, 1, 12), def -> def.getAi().setReturnToStart(false));
        guard.face(90);
        var enemy = net.minecraft.world.entity.EntityType.IRON_GOLEM.create(helper.getLevel(),
                net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        enemy.setNoAi(true);
        enemy.snapTo(Vec3.atBottomCenterOf(at(helper, new BlockPos(13, 1, 13))));
        helper.getLevel().addFreshEntity(enemy);
        Vec3 home = guard.position();
        guard.getThreatManager().addThreat(enemy.getUUID(), 100_000);
        stray.getThreatManager().addThreat(enemy.getUUID(), 100_000);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(guard.distanceTo(enemy) < 4 && stray.distanceTo(enemy) < 4,
                        "both go to the enemy"))
                .thenExecute(() -> {
                    enemy.discard();
                    guard.getThreatManager().clearAll();
                    stray.getThreatManager().clearAll();
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(guard.fightPost() == null, "it is back, now at " + where(helper, guard));
                    helper.assertTrue(guard.position().distanceTo(home) < 1, "at its own post");
                })
                .thenExecute(() -> {
                    helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(guard.getYRot() - 90)) < 1,
                            "it looks where it looked before, but looks to " + guard.getYRot());
                    helper.assertTrue(stray.getX() > at(helper, new BlockPos(8, 0, 0)).getX(),
                            "one that does not return stays where the fight ended");
                    leave(player);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300, batch = "work_circling")
    public static void anNpcThatCirclesItsEnemyStandsStillAfterTheFight(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = onlooker(helper);
        StoryNpcEntity mage = npc(helper, "circler", new BlockPos(8, 1, 2), def -> {
            def.getAi().setReturnToStart(false);
            def.getAi().setTacticalBehavior(com.storynpcs.domain.npc.NpcAi.TacticalBehavior.KEEP_DISTANCE);
            def.getAi().setTacticalRadius(8);
        });
        var enemy = net.minecraft.world.entity.EntityType.IRON_GOLEM.create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        enemy.setNoAi(true);
        enemy.snapTo(Vec3.atBottomCenterOf(at(helper, new BlockPos(8, 1, 8))));
        helper.getLevel().addFreshEntity(enemy);
        Vec3 start = mage.position();
        Vec3[] end = new Vec3[1];
        mage.getThreatManager().addThreat(enemy.getUUID(), 100_000);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(Math.abs(mage.getX() - start.x) > 1.5, "it circles"))
                .thenExecute(() -> {
                    enemy.discard();
                    mage.getThreatManager().clearAll();
                })
                .thenExecuteAfter(5, () -> end[0] = mage.position())
                .thenExecuteAfter(40, () -> {
                    double slid = mage.position().distanceTo(end[0]);
                    helper.assertTrue(slid < 0.3, "it stands still, but moved another " + slid);
                    leave(player);
                })
                .thenSucceed();
    }

    /** Whether it is back from work: the mark of its post is gone then. */
    private static void assertRests(GameTestHelper helper, StoryNpcEntity npc) {
        helper.assertFalse(npc.getPersistentData().contains("storynpcs:work_post"),
                "it goes back when the work is done, is at " + where(helper, npc));
    }

    private static String where(GameTestHelper helper, StoryNpcEntity npc) {
        return npc.position().subtract(Vec3.atLowerCornerOf(at(helper, BlockPos.ZERO)))
                + ", path " + npc.getNavigation().getPath();
    }

    static StoryNpcEntity npc(GameTestHelper helper, String name, BlockPos pos, Consumer<NpcDefinition> setup) {
        NamespacedId id = NamespacedId.of("storynpcs:test/work_" + name);
        NpcDefinition definition = new NpcDefinition(id, name);
        definition.getAi().setWatchClosest(false);
        definition.getAi().setMovementType(com.storynpcs.domain.npc.NpcAi.MovementType.STANDING);
        setup.accept(definition);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), BlockPos.ZERO);
        Vec3 start = Vec3.atBottomCenterOf(at(helper, pos));
        npc.snapTo(start.x, start.y, start.z);
        npc.setStartPosition(npc.blockPosition());
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        // The test world is kept between runs; start from a clean definition.
        service.deleteNpc(id);
        service.createNpc(definition);
        npc.setDefinitionId(id.toString());
        return npc;
    }

    /** The same NPC as it comes back when its part of the world loads again. */
    static StoryNpcEntity savedAndLoaded(StoryNpcEntity npc) {
        StoryNpcEntity loaded = StoryNpcRegistry.STORY_NPC.get().create(npc.level(), EntitySpawnReason.LOAD);
        load(loaded, saved(npc));
        return loaded;
    }

    static CompoundTag saved(StoryNpcEntity npc) {
        TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, npc.registryAccess());
        npc.saveWithoutId(saved);
        return saved.buildResult();
    }

    static void load(StoryNpcEntity npc, CompoundTag saved) {
        npc.load(TagValueInput.create(ProblemReporter.DISCARDING, npc.registryAccess(), saved));
    }
}

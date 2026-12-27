package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.schematic.Schematic;
import com.storynpcs.domain.site.Look;
import com.storynpcs.domain.site.Site;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.zone.PlacedZone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A piece of land becomes a file, stands somewhere else twice, and goes away without a trace. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ZoneGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final String FILE = "gametest_zone";
    private static final String STRAIGHT = "gametest_straight", TURNED = "gametest_turned";
    private static final NamespacedId BARN = NamespacedId.of("storynpcs:test/zone_barn");
    private static final NamespacedId KEEPER = NamespacedId.of("storynpcs:test/work_zone_keeper");

    /** The saved land is 7 by 7 blocks. One arrives in the middle of its north side and looks south. */
    private static final BlockPos FROM = new BlockPos(1, 0, 1), TO = new BlockPos(7, 4, 7);
    private static final BlockPos ARRIVAL = new BlockPos(4, 1, 1);
    private static final BlockPos STAIRS = new BlockPos(2, 1, 5), BARREL = new BlockPos(6, 1, 6);
    private static final BlockPos TOWER = new BlockPos(6, 1, 3);
    private static final BlockPos STANDS = new BlockPos(3, 1, 4);

    private ZoneGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "zone_round_trip")
    public static void aSavedZoneStandsElsewhereAndLeavesWithoutATrace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        WorkGameTests.ground(helper);
        // Far from the other tests. The floor of the test lies on the grass, the land there is one lower.
        BlockPos straight = at(helper, ARRIVAL.offset(400, -1, 0)), turned = at(helper, ARRIVAL.offset(448, -1, 0));
        hold(level, straight, true);
        hold(level, turned, true);
        tidyUp();
        helper.startSequence()
                // The test world is kept between runs, so a run that failed may have left a copy.
                .thenWaitUntil(() -> assertTakenAway(helper, STRAIGHT))
                .thenWaitUntil(() -> assertTakenAway(helper, TURNED))
                .thenExecute(() -> roundTrip(helper, straight, turned));
    }

    /** Grass below a building turns to dirt by itself, and grows back once the building is gone. */
    private static boolean grassWithoutLight(BlockState before, BlockState now) {
        return before.is(Blocks.GRASS_BLOCK) && now.is(Blocks.DIRT);
    }

    private static void roundTrip(GameTestHelper helper, BlockPos straight, BlockPos turned) {
        ServerLevel level = helper.getLevel();
        StoryNpcs mod = mod(helper);
        var zones = mod.getZones();

        level.setBlockAndUpdate(at(helper, STAIRS),
                Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(at(helper, BARREL), Blocks.BARREL.defaultBlockState());
        ((BarrelBlockEntity) level.getBlockEntity(at(helper, BARREL))).setItem(4, new ItemStack(Items.EMERALD, 7));
        for (int y = 0; y < 4; y++) level.setBlockAndUpdate(at(helper, TOWER.above(y)), Blocks.STONE.defaultBlockState());
        // On the land of the first copy: a chest of a ruin that nobody has opened, and an animal below the tower.
        BlockPos ruin = straight.offset(0, 0, 5);
        level.setBlockAndUpdate(ruin, Blocks.CHEST.defaultBlockState());
        ((ChestBlockEntity) level.getBlockEntity(ruin)).setLootTable(BuiltInLootTables.RUINED_PORTAL, 1);
        Chicken chicken = EntityType.CHICKEN.create(level);
        chicken.moveTo(Vec3.atBottomCenterOf(straight.offset(2, 0, 2)));
        chicken.setNoAi(true);
        level.addFreshEntity(chicken);
        StoryNpcEntity keeper = WorkGameTests.npc(helper, "zone_keeper", STANDS, def -> { });
        // With a file, as every NPC that somebody made in the game.
        helper.assertTrue(mod.getApplicationService().saveNpc(keeper.getDefinition().orElseThrow()).isValid(),
                "the keeper is saved");
        keeper.face(0);
        Site barn = new Site(BARN, "Barn", NamespacedId.of("minecraft:overworld"), new RegionArea(at(helper, STANDS).getX(),
                at(helper, STANDS).getY(), at(helper, STANDS).getZ() + 1, at(helper, STANDS).getX() + 1, at(helper, STANDS).getY(),
                at(helper, STANDS).getZ() + 1));
        barn.setLooks(List.of(new Look("rebuilt", "")));
        helper.assertTrue(mod.getApplicationService().saveSite(barn).isValid(), "a place with two looks");
        try {
            mod.getSites().files().write(BARN, "rebuilt", new Schematic("rebuilt", 2, 1, 1,
                    List.of("minecraft:structure_void", "minecraft:oak_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]"),
                    new int[] {1, 0}, List.of(), List.of()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        Map<BlockPos, BlockState> before = new HashMap<>();
        for (BlockPos middle : List.of(straight, turned)) {
            BlockPos.betweenClosed(middle.offset(-14, -3, -14), middle.offset(14, 6, 14))
                    .forEach(pos -> before.put(pos.immutable(), level.getBlockState(pos)));
        }

        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> run(helper, "zone save " + FILE + " " + words(at(helper, FROM)) + " "
                        + words(at(helper, TO))))
                .thenWaitUntil(() -> helper.assertTrue(zones.busyWith() == null && Files.exists(file()), "it is saved"))
                .thenExecute(() -> run(helper, "zone place " + FILE + " " + words(straight) + " south as " + STRAIGHT))
                .thenWaitUntil(() -> assertStands(helper, STRAIGHT))
                .thenExecute(() -> run(helper, "zone place " + FILE + " " + words(turned) + " west as " + TURNED))
                .thenWaitUntil(() -> assertStands(helper, TURNED))
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(straight.offset(2, 3, 2)).is(Blocks.STONE), "the tower stands");
                    helper.assertTrue(chicken.position().distanceTo(Vec3.atBottomCenterOf(straight)) < 1.5,
                            "the animal is at the arrival place, not on the tower, but at " + chicken.position());
                    chicken.discard();
                    // Two blocks further west and four ahead, as in the original.
                    assertStairs(helper, straight.offset(-2, 0, 4), Direction.SOUTH);
                    assertBarrel(helper, straight.offset(2, 0, 5));
                    StoryNpcEntity first = assertKeeper(helper, STRAIGHT, straight.offset(-1, 0, 3), 0);
                    // A quarter further round, south became west and west became north.
                    assertStairs(helper, turned.offset(-4, 0, -2), Direction.WEST);
                    assertBarrel(helper, turned.offset(-5, 0, 2));
                    assertLook(helper, STRAIGHT, straight.offset(-1, 0, 4), Direction.SOUTH);
                    assertLook(helper, TURNED, turned.offset(-4, 0, -1), Direction.WEST);
                    StoryNpcEntity second = assertKeeper(helper, TURNED, turned.offset(-3, 0, -1), 90);
                    var ids = List.of(first.getDefinition().orElseThrow().getId(),
                            second.getDefinition().orElseThrow().getId(), KEEPER);
                    helper.assertTrue(ids.stream().distinct().count() == 3,
                            "every copy has an NPC of its own that can be changed alone, has " + ids);
                    run(helper, "zone remove " + STRAIGHT);
                    helper.assertTrue(zones.get(level.getServer(), STRAIGHT).isPresent(), "it asks first");
                    run(helper, "zone remove " + STRAIGHT + " confirm");
                })
                .thenWaitUntil(() -> assertGone(helper, STRAIGHT))
                .thenExecute(() -> {
                    helper.assertTrue(mod.getRegistry().getNpc(KEEPER).isPresent(), "the first keeper is untouched");
                    assertStands(helper, TURNED);
                    run(helper, "zone remove " + TURNED + " confirm");
                })
                .thenWaitUntil(() -> assertGone(helper, TURNED))
                .thenExecute(() -> {
                    before.forEach((pos, state) -> helper.assertTrue(level.getBlockState(pos) == state
                                    || grassWithoutLight(state, level.getBlockState(pos)),
                            "the land is as before, but at " + pos + " is " + level.getBlockState(pos)));
                    helper.assertTrue(level.getBlockEntity(ruin) instanceof ChestBlockEntity chest
                            && BuiltInLootTables.RUINED_PORTAL.equals(chest.getLootTable()), "the chest is back, still unopened");
                    level.removeBlockEntity(ruin);
                    level.setBlockAndUpdate(ruin, Blocks.AIR.defaultBlockState());
                    for (BlockPos middle : List.of(straight, turned)) {
                        helper.assertTrue(level.getEntitiesOfClass(StoryNpcEntity.class, new AABB(middle).inflate(14))
                                .isEmpty(), "nobody is left");
                        hold(level, middle, false);
                    }
                    keeper.discard();
                    WorkGameTests.set(helper, STAIRS, Blocks.AIR);
                    WorkGameTests.set(helper, BARREL, Blocks.AIR);
                    for (int y = 0; y < 4; y++) WorkGameTests.set(helper, TOWER.above(y), Blocks.AIR);
                    StoryNpcsAccess.mod(keeper).getApplicationService().deleteNpc(KEEPER);
                    mod.getRegistry().removeSite(BARN);
                    tidyUp();
                })
                .thenSucceed();
    }

    /** The places that come with the mod can always be read by the game they are in. */
    @GameTest(template = TEMPLATE, batch = "zone_starter_village")
    public static void thePlacesOfTheModAreThereForEverybody(GameTestHelper helper) {
        assertCanBeRead(helper, "starter_village", "Larkhill");
        assertCanBeRead(helper, "market_town", "Merrowhaven");
        assertCanBeRead(helper, "mining_town", "Karrowmoor");
        assertCanBeRead(helper, "frozen_village", "Sorrelwick");
        helper.succeed();
    }

    private static void assertCanBeRead(GameTestHelper helper, String zone, String title) {
        StringBuilder heard = new StringBuilder();
        var source = helper.getLevel().getServer().createCommandSourceStack()
                .withSource(new net.minecraft.commands.CommandSource() {
                    @Override public void sendSystemMessage(net.minecraft.network.chat.Component line) {
                        heard.append(line.getString()).append('\n');
                    }
                    @Override public boolean acceptsSuccess() { return true; }
                    @Override public boolean acceptsFailure() { return true; }
                    @Override public boolean shouldInformAdmins() { return false; }
                });
        helper.getLevel().getServer().getCommands().performPrefixedCommand(source, "storynpcs zone info " + zone);
        helper.assertTrue(heard.toString().contains(title), "its card can be read, but the answer is " + heard);
    }

    // ---- looking ----

    private static void assertStands(GameTestHelper helper, String name) {
        var server = helper.getLevel().getServer();
        var zones = mod(helper).getZones();
        helper.assertTrue(zones.busyWith() == null && zones.get(server, name)
                .filter(zone -> zone.phase() == PlacedZone.Phase.STANDING).isPresent(), name + " stands");
    }

    private static void assertGone(GameTestHelper helper, String name) {
        var zones = mod(helper).getZones();
        helper.assertTrue(zones.busyWith() == null && zones.get(helper.getLevel().getServer(), name).isEmpty(),
                name + " is gone");
    }

    private static void assertTakenAway(GameTestHelper helper, String name) {
        var zones = mod(helper).getZones();
        boolean there = zones.get(helper.getLevel().getServer(), name).isPresent();
        if (there && zones.busyWith() == null) run(helper, "zone remove " + name + " confirm");
        helper.assertFalse(there, "an old " + name + " goes away");
    }

    private static void assertStairs(GameTestHelper helper, BlockPos pos, Direction facing) {
        BlockState state = helper.getLevel().getBlockState(pos);
        helper.assertTrue(state.is(Blocks.OAK_STAIRS) && state.getValue(StairBlock.FACING) == facing,
                "stairs to the " + facing + ", but there is " + state);
    }

    /** Every copy has looks of its own, which are turned like the rest of it. */
    private static void assertLook(GameTestHelper helper, String zone, BlockPos pos, Direction facing) {
        var sites = mod(helper).getRegistry().getAllSites().stream().filter(site -> site.getId().toString().contains(zone)).toList();
        helper.assertTrue(sites.size() == 1, zone + " has one site, has " + sites.size());
        var blocks = mod(helper).getSites().blocks(helper.getLevel().getServer(), sites.getFirst().getId(), "rebuilt");
        helper.assertTrue(blocks != null, "its look is there, for " + sites.getFirst().getArea());
        BlockState state = blocks.at(pos.getX(), pos.getY(), pos.getZ());
        helper.assertTrue(state != null && state.is(Blocks.OAK_STAIRS) && state.getValue(StairBlock.FACING) == facing,
                "stairs to the " + facing + " in the look, but there is " + state + " in " + sites.getFirst().getArea());
    }

    private static void assertBarrel(GameTestHelper helper, BlockPos pos) {
        helper.assertTrue(helper.getLevel().getBlockEntity(pos) instanceof BarrelBlockEntity barrel
                && barrel.getItem(4).is(Items.EMERALD) && barrel.getItem(4).getCount() == 7,
                "the barrel came with what was in it");
    }

    private static StoryNpcEntity assertKeeper(GameTestHelper helper, String zone, BlockPos pos, float yaw) {
        var there = helper.getLevel().getEntitiesOfClass(StoryNpcEntity.class, new AABB(pos).inflate(6),
                npc -> npc.getTags().contains("storynpcs_zone." + zone));
        helper.assertTrue(there.size() == 1, zone + " has one keeper, has " + there.size());
        StoryNpcEntity npc = there.get(0);
        helper.assertTrue(npc.position().distanceTo(Vec3.atBottomCenterOf(pos)) < 0.6,
                "it stands at " + pos + ", but is at " + npc.position());
        helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(npc.getYRot() - yaw)) < 1,
                "it looks to " + yaw + ", but looks to " + npc.getYRot());
        return npc;
    }

    // ---- doing ----

    private static StoryNpcs mod(GameTestHelper helper) { return StoryNpcsAccess.mod(helper.getLevel()); }

    private static void run(GameTestHelper helper, String command) {
        var server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(helper.getLevel())
                .withPosition(Vec3.atBottomCenterOf(at(helper, ARRIVAL))).withRotation(new Vec2(0, 0)),
                "storynpcs " + command);
    }

    private static void hold(ServerLevel level, BlockPos middle, boolean on) {
        ChunkPos chunk = new ChunkPos(middle);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) level.setChunkForced(chunk.x + x, chunk.z + z, on);
        }
    }

    private static void tidyUp() {
        try {
            Files.deleteIfExists(file()); // the folders of the test server stay between runs
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static java.nio.file.Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("storynpcs").resolve("zones").resolve(FILE + ".zip");
    }

    private static BlockPos at(GameTestHelper helper, BlockPos pos) { return WorkGameTests.at(helper, pos); }

    private static String words(BlockPos pos) { return pos.getX() + " " + pos.getY() + " " + pos.getZ(); }
}

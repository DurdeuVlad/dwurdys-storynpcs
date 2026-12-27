package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.Footway;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * NPCs and a small house with one door. The house is larger than the test
 * template, so every test runs in a batch of its own. It stands inside the one
 * chunk that is sure to run, because NPCs stop walking where that chunk ends.
 */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DoorGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    /** Lower half of the door, in the front wall. Behind it is a room of three by three blocks. */
    private static final BlockPos DOOR = new BlockPos(3, 1, 5);
    private static final BlockPos INSIDE = new BlockPos(3, 1, 8);
    private static final BlockPos OUTSIDE = new BlockPos(3, 1, 1);

    private DoorGameTests() {}

    @BeforeBatch(batch = "doors_day")
    public static void fineDay(ServerLevel level) {
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
    }

    @BeforeBatch(batch = "doors_night")
    public static void nightfall(ServerLevel level) {
        level.setDayTime(18000);
    }

    @AfterBatch(batch = "doors_night")
    public static void morning(ServerLevel level) {
        level.setDayTime(1000);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 600, batch = "doors_night")
    public static void villagersGoHomeAndCloseTheDoor(GameTestHelper helper) {
        house(helper, false);
        fence(helper, Blocks.BARRIER);
        List<StoryNpcEntity> villagers = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            villagers.add(npc(helper, "home_" + i, new BlockPos(1 + i % 3 * 2, 1, i / 3), ai -> {
                ai.setMovementType(NpcAi.MovementType.WANDERING);
                ai.setShelterIndoors(true);
            }));
        }
        helper.succeedWhen(() -> {
            long inside = villagers.stream().filter(npc -> isInside(helper, npc)).count();
            helper.assertTrue(inside == villagers.size(), "all six are at home, " + inside + " are: "
                    + villagers.stream().map(npc -> where(helper, npc)).toList());
            helper.assertFalse(isOpen(helper), "the last one closes the door");
            fence(helper, Blocks.AIR);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "doors_day")
    public static void villagerStaysOutsideOnAFineDay(GameTestHelper helper) {
        house(helper, false);
        StoryNpcEntity npc = npc(helper, "day", OUTSIDE, ai -> ai.setShelterIndoors(true));
        helper.onEachTick(() -> helper.assertFalse(isOpen(helper), "it has no reason to go in"));
        helper.runAfterDelay(150, () -> {
            helper.assertFalse(isInside(helper, npc), "it is still outside");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "doors_single")
    public static void npcClosesTheDoorBehindItself(GameTestHelper helper) {
        house(helper, false);
        StoryNpcEntity npc = npc(helper, "single", OUTSIDE, ai -> {});
        walk(helper, npc, INSIDE);
        helper.succeedWhen(() -> {
            helper.assertTrue(isInside(helper, npc), "it goes in, is at " + where(helper, npc));
            helper.assertFalse(isOpen(helper), "it closes the door, is at " + where(helper, npc));
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "doors_left_open")
    public static void doorThatStoodOpenStaysOpen(GameTestHelper helper) {
        house(helper, true);
        StoryNpcEntity npc = npc(helper, "visitor", OUTSIDE, ai -> {});
        walk(helper, npc, INSIDE);
        helper.onEachTick(() -> helper.assertTrue(isOpen(helper), "the door is left as it was"));
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(isInside(helper, npc), "it went in, is at " + where(helper, npc));
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300, batch = "doors_off")
    public static void npcThatMayNotOpenDoorsStaysOutside(GameTestHelper helper) {
        house(helper, false);
        StoryNpcEntity npc = npc(helper, "locked_out", OUTSIDE, ai -> ai.setDoorInteract(false));
        walk(helper, npc, INSIDE);
        helper.onEachTick(() -> {
            helper.assertFalse(isOpen(helper), "the door stays closed");
            helper.assertFalse(isInside(helper, npc), "it does not get in");
        });
        helper.runAfterDelay(250, helper::succeed);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500, batch = "doors_break")
    public static void doorBreakerDoesNotUseTheHandle(GameTestHelper helper) {
        house(helper, false);
        StoryNpcEntity npc = npc(helper, "breaker", OUTSIDE, ai -> ai.setDoorBust(true));
        walk(helper, npc, INSIDE);
        helper.succeedWhen(() -> {
            var door = helper.getLevel().getBlockState(at(helper, DOOR));
            helper.assertTrue(door.isAir() || !door.getValue(DoorBlock.OPEN), "it never opens the door");
            helper.assertTrue(door.isAir(), "it breaks the door, is at " + where(helper, npc));
        });
    }

    /** An enemy of a quest that comes up in a closed room sees less far than the way round to the players is long. */
    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "doors_attacker")
    public static void anAttackerFindsTheWayOutOfAHouse(GameTestHelper helper) {
        house(helper, false);
        StoryNpcEntity npc = npc(helper, "attacker", INSIDE, ai -> {});
        BlockPos players = at(helper, new BlockPos(0, 1, 10));
        npc.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(6);
        npc.setOnGround(true);
        helper.assertFalse(finds(npc, players), "it finds no way by itself");
        helper.assertTrue(Footway.leads(npc, players), "but there is one, through the door");
        helper.assertTrue(npc.getAttributeValue(Attributes.FOLLOW_RANGE) == 6, "it still sees no farther");
        walk(helper, npc, new BlockPos(0, 1, 10));
        helper.succeedWhen(() -> helper.assertTrue(npc.blockPosition().closerThan(players, 2.5),
                "it comes out and round the house, is at " + where(helper, npc)));
    }

    /** It follows its enemy much farther than it sees one: whoever sees little would run against the wall for good. */
    @GameTest(template = TEMPLATE, timeoutTicks = 300, batch = "doors_fight")
    public static void fighterWhoSeesLittleFindsTheDoor(GameTestHelper helper) {
        house(helper, false);
        StoryNpcEntity npc = npc(helper, "short_sighted", new BlockPos(3, 1, 7), ai -> {});
        npc.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(3);
        LivingEntity enemy = helper.spawn(EntityType.ARMOR_STAND, BlockPos.ZERO);
        enemy.moveTo(Vec3.atBottomCenterOf(at(helper, new BlockPos(3, 1, 10))));
        npc.getThreatManager().addThreat(enemy.getUUID(), 1000);
        helper.succeedWhen(() -> {
            helper.assertTrue(npc.distanceTo(enemy) < 2 || !enemy.isAlive(), "it comes round the house, is at " + where(helper, npc));
            helper.assertFalse(isInside(helper, npc), "through the door");
            helper.assertTrue(npc.getAttribute(Attributes.FOLLOW_RANGE).getBaseValue() == 3, "and still sees as little");
            enemy.discard();
        });
    }

    /** Creatures of the game look for a way only as far as they see. */
    @GameTest(template = TEMPLATE, batch = "doors_attacker_mob")
    public static void anAttackingMobFindsTheWayOutOfAHouse(GameTestHelper helper) {
        house(helper, true);
        BlockPos players = at(helper, new BlockPos(0, 1, 10)), inside = at(helper, INSIDE);
        Mob husk = EntityType.HUSK.create(helper.getLevel());
        husk.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(6);
        husk.moveTo(Vec3.atBottomCenterOf(inside));
        husk.setOnGround(true);
        helper.assertFalse(finds(husk, players), "it finds no way by itself");
        helper.assertTrue(Footway.leads(husk, players), "but there is one, through the door");
        helper.assertTrue(finds(husk, players), "now it finds it");
        helper.assertTrue(husk.getAttribute(Attributes.FOLLOW_RANGE).getBaseValue() == 6, "nothing is saved with it");
        helper.succeed();
    }

    private static boolean finds(Mob mob, BlockPos to) {
        var path = mob.getNavigation().createPath(to, 1);
        return path != null && path.canReach();
    }

    // ---- fixtures ----

    /**
     * The game keeps in mind which blocks can be walked through. What an earlier test
     * had built in the same place can stay in there, and NPCs then avoid a wall that is gone.
     */
    static void forgetPaths(ServerLevel level, BlockPos from, BlockPos to) {
        BlockPos.betweenClosed(from, to).forEach(level.getPathTypeCache()::invalidate);
    }

    /** World position of a place in or around the house. */
    private static BlockPos at(GameTestHelper helper, BlockPos pos) {
        BlockPos test = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos((test.getX() & ~15) + 4, test.getY(), (test.getZ() & ~15) + 3).offset(pos);
    }

    private static void house(GameTestHelper helper, boolean open) {
        var level = helper.getLevel();
        // Whoever is left over from an earlier test in the same chunk.
        level.getEntitiesOfClass(StoryNpcEntity.class, new AABB(at(helper, DOOR)).inflate(16))
                .forEach(StoryNpcEntity::discard);
        for (int x = -1; x <= 7; x++) {
            for (int z = -2; z <= 10; z++) {
                level.setBlockAndUpdate(at(helper, new BlockPos(x, 0, z)), Blocks.STONE.defaultBlockState());
                for (int y = 1; y <= 5; y++) {
                    boolean house = x >= 1 && x <= 5 && z >= 5 && z <= 9 && y <= 4;
                    boolean eaves = x >= 0 && x <= 6 && z >= 4 && y == 4;
                    boolean room = x >= 2 && x <= 4 && z >= 6 && z <= 8 && y <= 3;
                    level.setBlockAndUpdate(at(helper, new BlockPos(x, y, z)),
                            (eaves || house && !room ? Blocks.STONE : Blocks.AIR).defaultBlockState());
                }
            }
        }
        var door = Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.OPEN, open);
        // Without neighbour updates, or the first half drops off before the second one stands.
        level.setBlock(at(helper, DOOR), door, 18);
        level.setBlock(at(helper, DOOR.above()),
                door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 18);
        forgetPaths(level, at(helper, new BlockPos(-1, 0, -2)), at(helper, new BlockPos(7, 5, 10)));
    }

    /**
     * Round the ground of the house. Whoever waits for a free place strolls about meanwhile, and
     * a villager that leaves the chunk of the test stops there for good.
     */
    private static void fence(GameTestHelper helper, Block block) {
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(-2, 1, -3), new BlockPos(8, 2, 11))) {
            if (pos.getX() == -2 || pos.getX() == 8 || pos.getZ() == -3 || pos.getZ() == 11) {
                helper.getLevel().setBlockAndUpdate(at(helper, pos), block.defaultBlockState());
            }
        }
    }

    private static boolean isOpen(GameTestHelper helper) {
        var door = helper.getLevel().getBlockState(at(helper, DOOR));
        helper.assertTrue(door.is(Blocks.OAK_DOOR), "the door is still there");
        return door.getValue(DoorBlock.OPEN);
    }

    private static boolean isInside(GameTestHelper helper, StoryNpcEntity npc) {
        BlockPos pos = npc.blockPosition().subtract(at(helper, BlockPos.ZERO));
        return pos.getX() >= 2 && pos.getX() <= 4 && pos.getZ() >= 6 && pos.getZ() <= 8;
    }

    private static String where(GameTestHelper helper, StoryNpcEntity npc) {
        return npc.position().subtract(Vec3.atLowerCornerOf(at(helper, BlockPos.ZERO))) + ", path " + npc.getNavigation().getPath()
                + ", ticked " + npc.tickCount + " times";
    }

    /** Sends the NPC there, again and again until it arrives. */
    private static void walk(GameTestHelper helper, StoryNpcEntity npc, BlockPos to) {
        Vec3 goal = Vec3.atBottomCenterOf(at(helper, to));
        helper.onEachTick(() -> {
            if (npc.getNavigation().isDone() && npc.position().distanceTo(goal) > 1.5) {
                npc.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.0);
            }
        });
    }

    private static StoryNpcEntity npc(GameTestHelper helper, String name, BlockPos pos, Consumer<NpcAi> setup) {
        NamespacedId id = NamespacedId.of("storynpcs:test/door_" + name);
        NpcDefinition definition = new NpcDefinition(id, name);
        definition.getAi().setWatchClosest(false);
        setup.accept(definition.getAi());
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), BlockPos.ZERO);
        Vec3 start = Vec3.atBottomCenterOf(at(helper, pos));
        npc.moveTo(start.x, start.y, start.z);
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        // The test world is kept between runs; start from a clean definition.
        service.deleteNpc(id);
        service.createNpc(definition);
        npc.setDefinitionId(id.toString());
        return npc;
    }
}

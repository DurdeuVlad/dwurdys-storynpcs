package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.service.QuestProgressionMutationRequest;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The real Farmer's Delight. These tests have nothing to do without it, as on GitHub; put its jar into
 * {@code run/mods} to run them.
 */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FarmersDelightGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos POT = new BlockPos(6, 2, 6);
    private static final BlockPos BARREL = new BlockPos(8, 1, 3);

    private FarmersDelightGameTests() {}

    @AfterBatch(batch = "delight_rice")
    public static void switchedOnAgain(ServerLevel level) { ServerSettings.FARMERS_DELIGHT_ENABLED.set(true); }

    private static boolean isMissing(GameTestHelper helper) {
        if (StoryNpcsAccess.mod(helper.getLevel()).getIntegrations().works(OutsideMod.FARMERS_DELIGHT)) return false;
        helper.succeed();
        return true;
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1600, batch = "delight_cook")
    public static void aCookUsesARealPotAndBringsBackTheBucket(GameTestHelper helper) {
        if (isMissing(helper)) return;
        ServerPlayer player = kitchen(helper);
        BarrelBlockEntity barrel = barrel(helper);
        barrel.setItem(0, new ItemStack(Items.MILK_BUCKET));
        barrel.setItem(1, new ItemStack(Items.SUGAR, 2));
        barrel.setItem(2, new ItemStack(Items.COCOA_BEANS, 3));
        barrel.setItem(3, new ItemStack(item("rice"), 2));
        barrel.setItem(4, new ItemStack(Items.BOWL, 5));
        barrel.setItem(5, new ItemStack(Items.GLASS_BOTTLE, 5));
        StoryNpcEntity npc = WorkGameTests.worker(helper, "delight_cook", JobType.COOK, job -> {
            job.setCookSupplies(JobConfig.CookSupplies.CHEST);
            job.setCookMeals(List.of(NamespacedId.of("farmersdelight:hot_cocoa"), NamespacedId.of("farmersdelight:cooked_rice")));
            job.setCookPauseTicks(0);
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(barrel.countItem(item("hot_cocoa")) == 1
                        && barrel.countItem(item("cooked_rice")) == 2, "a cocoa and two bowls of rice, now " + all(barrel)))
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(barrel.countItem(Items.BUCKET) == 1 && barrel.countItem(Items.SUGAR) == 1
                            && barrel.countItem(Items.COCOA_BEANS) == 1 && barrel.countItem(Items.BOWL) == 3
                            && barrel.countItem(Items.GLASS_BOTTLE) == 4, "exactly what the recipes need, now " + all(barrel));
                    npc.discard();
                    WorkGameTests.leave(player);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "delight_quest")
    public static void everyWayToTakeAMealCounts(GameTestHelper helper) {
        if (isMissing(helper)) return;
        ServerPlayer player = kitchen(helper);
        ServerLevel level = helper.getLevel();
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        BlockPos pot = WorkGameTests.at(helper, POT);
        player.moveTo(Vec3.atBottomCenterOf(pot.offset(0, -1, 2)));
        NamespacedId quest = quest(helper, mod, player);
        Runnable cook = () -> helper.assertTrue(mod.getIntegrations().inKitchen(kitchen ->
                kitchen.fill(level, pot, List.of(new ItemStack(item("rice"))))).orElse(false), "the pot takes the rice");
        Runnable ready = () -> helper.assertTrue(mod.getIntegrations().inKitchen(kitchen ->
                kitchen.look(level, pot).meal().is(item("cooked_rice"))).orElse(false), "the rice is done");
        helper.startSequence()
                .thenExecute(cook).thenWaitUntil(ready)
                .thenExecute(() -> {
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOWL));
                    player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(pot), Direction.UP, pot, false));
                    assertCooked(helper, mod, player, quest, 1, "with a bowl in the hand");
                })
                .thenExecute(cook).thenWaitUntil(ready)
                .thenExecute(() -> openPot(helper, player, pot))
                .thenIdle(3)
                .thenExecute(() -> {
                    player.containerMenu.clicked(8, 0, ClickType.QUICK_MOVE, player);
                    assertCooked(helper, mod, player, quest, 2, "with shift");
                    player.closeContainer();
                })
                .thenExecute(cook).thenWaitUntil(ready)
                .thenExecute(() -> openPot(helper, player, pot))
                .thenIdle(3)
                .thenExecute(() -> {
                    player.containerMenu.clicked(8, 5, ClickType.SWAP, player);
                    assertCooked(helper, mod, player, quest, 3, "with a number key");
                    player.closeContainer();
                })
                .thenExecute(cook).thenWaitUntil(ready)
                .thenExecute(() -> openPot(helper, player, pot))
                .thenIdle(3)
                .thenExecute(() -> {
                    player.containerMenu.clicked(8, 0, ClickType.PICKUP, player);
                    player.containerMenu.clicked(8, 0, ClickType.PICKUP, player); // nothing is left to take
                    assertCooked(helper, mod, player, quest, 4, "with a click");
                    WorkGameTests.leave(player);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "delight_tomatoes")
    public static void farmersKeepTheRopeOfATomato(GameTestHelper helper) {
        if (isMissing(helper)) return;
        ServerPlayer player = kitchen(helper);
        BlockPos plant = new BlockPos(4, 1, 8);
        set(helper, plant.below(), "minecraft:farmland[moisture=7]");
        set(helper, plant, "farmersdelight:tomatoes[age=3]");
        set(helper, plant.above(), "farmersdelight:tomatoes[age=3,ropelogged=true]");
        set(helper, plant.above(2), "farmersdelight:tomatoes[age=3,ropelogged=true]");
        BlockPos young = new BlockPos(2, 1, 8);
        set(helper, young.below(), "minecraft:farmland[moisture=7]");
        set(helper, young, "farmersdelight:budding_tomatoes[age=0]");
        BarrelBlockEntity barrel = barrel(helper);
        WorkGameTests.worker(helper, "delight_tomatoes", JobType.FARMER, FarmersDelightGameTests::harvests);
        helper.succeedWhen(() -> {
            helper.assertTrue(barrel.countItem(item("tomato")) >= 6, "tomatoes, now " + all(barrel));
            helper.assertTrue(barrel.countItem(item("tomato_seeds")) == 0, "the seeds go back into the ground");
            for (int up = 1; up <= 2; up++) {
                BlockState vine = helper.getLevel().getBlockState(WorkGameTests.at(helper, plant.above(up)));
                helper.assertTrue(vine.toString().contains("tomatoes_on_rope") || vine.toString().contains("ropelogged=true"), // before 1.3
                        "the rope stays, now " + vine);
            }
            BlockState grown = helper.getLevel().getBlockState(WorkGameTests.at(helper, young));
            helper.assertTrue(grown.is(block("tomatoes")), "the young plant grows up, now " + grown);
            WorkGameTests.leave(player);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1600, batch = "delight_rice")
    public static void farmersGrowRiceFromTheBank(GameTestHelper helper) {
        if (isMissing(helper)) return;
        ServerPlayer player = kitchen(helper);
        // A paddy of three by three blocks, sunk into the ground, with a dry bank around it.
        BlockPos middle = new BlockPos(4, 0, 8);
        for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-1, 0, -1), middle.offset(1, 0, 1))) {
            set(helper, pos.below(), "minecraft:dirt");
            set(helper, pos, "farmersdelight:rice[age=0]");
        }
        BarrelBlockEntity barrel = barrel(helper);
        ServerSettings.FARMERS_DELIGHT_ENABLED.set(false);
        StoryNpcEntity npc = WorkGameTests.worker(helper, "delight_rice", JobType.FARMER, FarmersDelightGameTests::harvests);
        helper.onEachTick(() -> helper.assertFalse(npc.isInWater(), "it stays on the bank"));
        helper.startSequence()
                .thenIdle(150)
                .thenExecute(() -> {
                    helper.assertTrue(rice(helper, middle, "age=0") == 9, "switched off, farmers leave the rice alone");
                    ServerSettings.FARMERS_DELIGHT_ENABLED.set(true);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(barrel.countItem(item("rice_panicle")) >= 9, "rice of every plant, now " + all(barrel));
                    helper.assertTrue(rice(helper, middle, "farmersdelight:rice") == 9, "the plants stay");
                })
                .thenExecute(() -> WorkGameTests.leave(player))
                .thenSucceed();
    }

    // ---- fixtures ----

    /** A pot over a campfire, and an empty barrel. */
    private static ServerPlayer kitchen(GameTestHelper helper) {
        WorkGameTests.ground(helper);
        ServerPlayer player = WorkGameTests.onlooker(helper);
        set(helper, POT.below(), "minecraft:campfire[lit=true]");
        set(helper, POT, "farmersdelight:cooking_pot");
        set(helper, BARREL, "minecraft:air");
        set(helper, BARREL, "minecraft:barrel");
        return player;
    }

    private static void harvests(JobConfig job) {
        job.setFarmHarvest(true);
        job.setTickPeriod(6);
    }

    private static NamespacedId quest(GameTestHelper helper, StoryNpcs mod, ServerPlayer player) {
        Quest quest = new Quest(NamespacedId.of("storynpcs:test/delight_quest"), "Cook");
        QuestObjective rice = new QuestObjective("rice", QuestObjective.Type.CUSTOM, "farmersdelight:cooked_rice", 100);
        QuestObjective meal = new QuestObjective("meal", QuestObjective.Type.CUSTOM, "#farmersdelight:meals", 100);
        QuestObjective any = new QuestObjective("any", QuestObjective.Type.CUSTOM, "*", 100);
        QuestObjective other = new QuestObjective("other", QuestObjective.Type.CUSTOM, "farmersdelight:beef_stew", 100);
        quest.setObjectives(List.of(rice, meal, any, other));
        quest.getObjectives().forEach(step -> step.setCustomType("farmersdelight:cook"));
        var service = mod.getApplicationService();
        var saved = service.saveQuest(quest);
        helper.assertFalse(saved.hasErrors(), "the quest should save: " + saved.getErrors());
        var result = service.mutateQuestProgression(QuestProgressionMutationRequest.start("system", null,
                player.getUUID(), quest.getId(), service.currentQuestProgressionRevision(player.getUUID()), UUID.randomUUID()));
        helper.assertTrue(result.applied(), "the quest should start: " + result.diagnostics().getErrors());
        return quest.getId();
    }

    private static void assertCooked(GameTestHelper helper, StoryNpcs mod, ServerPlayer player, NamespacedId quest,
                                     int count, String how) {
        var counts = mod.getProgressionRepository().getOrCreate(player.getUUID()).peekQuestState(quest).getObjectiveCounts();
        for (String step : List.of("rice", "meal", "any")) {
            helper.assertTrue(counts.getOrDefault(step, 0) == count, how + " " + step + " should be " + count + ": " + counts);
        }
        helper.assertTrue(counts.getOrDefault("other", 0) == 0, "another meal does not count");
    }

    private static void openPot(GameTestHelper helper, ServerPlayer player, BlockPos pot) {
        // As ServerPlayer.openMenu does it, without the packet that a player without a client can't get.
        player.containerMenu = ((MenuProvider) helper.getLevel().getBlockEntity(pot))
                .createMenu(1, player.getInventory(), player);
        NeoForge.EVENT_BUS.post(new PlayerContainerEvent.Open(player, player.containerMenu));
        player.containerMenu.getSlot(7).set(new ItemStack(Items.BOWL));
    }

    private static int rice(GameTestHelper helper, BlockPos middle, String state) {
        return (int) BlockPos.betweenClosedStream(middle.offset(-1, 0, -1), middle.offset(1, 0, 1)).filter(pos -> {
            BlockState found = helper.getLevel().getBlockState(WorkGameTests.at(helper, pos));
            return found.is(block("rice")) && found.toString().contains(state);
        }).count();
    }

    private static void set(GameTestHelper helper, BlockPos pos, String state) {
        try {
            helper.getLevel().setBlock(WorkGameTests.at(helper, pos), BlockStateParser.parseForBlock(
                    BuiltInRegistries.BLOCK.asLookup(), state, false).blockState(), Block.UPDATE_CLIENTS);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalArgumentException(state, e);
        }
    }

    private static BarrelBlockEntity barrel(GameTestHelper helper) {
        return (BarrelBlockEntity) helper.getLevel().getBlockEntity(WorkGameTests.at(helper, BARREL));
    }

    private static String all(BarrelBlockEntity barrel) {
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            if (!barrel.getItem(i).isEmpty()) all.append(barrel.getItem(i)).append(' ');
        }
        return all.toString();
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("farmersdelight", name));
    }

    private static Block block(String name) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("farmersdelight", name));
    }
}

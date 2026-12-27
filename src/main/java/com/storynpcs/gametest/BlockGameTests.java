package com.storynpcs.gametest;

import com.mojang.authlib.GameProfile;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.BenchMenu;
import com.storynpcs.block.BorderBlock;
import com.storynpcs.block.BuilderBlockEntity;
import com.storynpcs.block.ScriptedBlock;
import com.storynpcs.block.ScriptedBlockEntity;
import com.storynpcs.block.StoryBlockEntity;
import com.storynpcs.block.StoryBlocks;
import com.storynpcs.creator.recipe.CarpentryRecipe;
import com.storynpcs.domain.block.BenchSettings;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.domain.block.BorderSettings;
import com.storynpcs.domain.block.BuilderSettings;
import com.storynpcs.domain.block.CopySettings;
import com.storynpcs.domain.block.DoorSettings;
import com.storynpcs.domain.block.LocationSettings;
import com.storynpcs.domain.block.RedstoneSettings;
import com.storynpcs.domain.block.ScriptedSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.schematic.SchematicStore;
import com.storynpcs.domain.script.ScriptDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.service.BlockEditResult;
import com.storynpcs.service.BlockEditService;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

/** The placed blocks, each used the way a player or an author does. One chunk and one batch per test. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlockGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos MIDDLE = new BlockPos(8, 1, 8);
    private static final String BUILDING = "gametest_copied";
    /** The players of these tests have no experience. */
    private static final List<DialogueCondition> NEVER =
            List.of(new DialogueCondition(DialogueCondition.Type.PLAYER_LEVEL, "LEVEL", ">=", "30"));

    private BlockGameTests() {}

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "block_signal")
    public static void signalStartsNearAndStopsFarAway(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, new BlockPos(14, 1, 8));
        var settings = new RedstoneSettings();
        settings.setOnDistance(3);
        settings.setOffDistance(5);
        var block = place(helper, MIDDLE, StoryBlocks.REDSTONE_BLOCK.get(), settings);
        set(helper, MIDDLE.above(), Blocks.REDSTONE_LAMP.defaultBlockState());
        helper.startSequence()
                .thenIdle(15)
                .thenExecute(() -> {
                    assertLamp(helper, false);
                    player.moveTo(Vec3.atBottomCenterOf(at(helper, MIDDLE.offset(2, 0, 0))));
                })
                .thenWaitUntil(() -> assertLamp(helper, true))
                .thenExecute(() -> player.moveTo(Vec3.atBottomCenterOf(at(helper, MIDDLE.offset(4, 0, 0)))))
                .thenIdle(15)
                .thenExecute(() -> {
                    assertLamp(helper, true);
                    player.moveTo(Vec3.atBottomCenterOf(at(helper, new BlockPos(14, 1, 8))));
                })
                .thenWaitUntil(() -> assertLamp(helper, false))
                .thenExecute(() -> {
                    settings.setConditions(NEVER);
                    block.apply(settings);
                    player.moveTo(Vec3.atBottomCenterOf(at(helper, MIDDLE.offset(1, 0, 0))));
                })
                .thenIdle(15)
                .thenExecute(() -> {
                    assertLamp(helper, false);
                    leave(player);
                })
                .thenSucceed();
    }

    private static void assertLamp(GameTestHelper helper, boolean lit) {
        helper.assertTrue(state(helper, MIDDLE.above()).getValue(RedstoneLampBlock.LIT) == lit, "lit: " + lit);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "block_border")
    public static void borderHoldsWhoeverMayNotPass(GameTestHelper helper) {
        ground(helper);
        BlockPos start = MIDDLE.offset(0, 0, 3);
        BlockPos beyond = MIDDLE.offset(0, 0, -3);
        ServerPlayer player = player(helper, start);
        var settings = new BorderSettings();
        settings.setWidth(5);
        settings.setHeight(3);
        set(helper, MIDDLE, StoryBlocks.BORDER.get().defaultBlockState().setValue(BorderBlock.FACING, Direction.SOUTH));
        var border = (StoryBlockEntity<?>) helper.getLevel().getBlockEntity(at(helper, MIDDLE));
        border.apply(settings);
        double wall = at(helper, MIDDLE).getZ();
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> player.moveTo(Vec3.atBottomCenterOf(at(helper, beyond))))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(player.getZ() > wall + 0.5, "held back, is at " + (player.getZ() - wall));
                    player.moveTo(Vec3.atBottomCenterOf(at(helper, start.offset(5, 0, 0))));
                })
                .thenIdle(2)
                .thenExecute(() -> player.moveTo(Vec3.atBottomCenterOf(at(helper, beyond.offset(5, 0, 0)))))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(player.getZ() < wall, "beside the wall the way is free");
                    player.moveTo(Vec3.atBottomCenterOf(at(helper, beyond)));
                    settings.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.PLAYER_LEVEL,
                            "LEVEL", ">=", "0")));
                    border.apply(settings);
                })
                .thenIdle(2)
                .thenExecute(() -> player.moveTo(Vec3.atBottomCenterOf(at(helper, start))))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(player.getZ() > wall + 1, "whoever meets the conditions passes");
                    leave(player);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "block_place")
    public static void questLocationIsFoundByItsName(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, MIDDLE.offset(2, 0, 0));
        var settings = new LocationSettings();
        settings.setName("Old mill");
        settings.setRange(3);
        place(helper, MIDDLE, StoryBlocks.QUEST_LOCATION.get(), settings);
        var blocks = StoryNpcsAccess.mod(player).getStoryBlocks();
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(blocks.isAtLocation(player, "old mill "), "at the mill");
                    helper.assertFalse(blocks.isAtLocation(player, "new mill"), "not at another mill");
                    player.moveTo(Vec3.atBottomCenterOf(at(helper, MIDDLE.offset(5, 0, 0))));
                    helper.assertFalse(blocks.isAtLocation(player, "Old mill"), "too far away");
                    player.moveTo(Vec3.atBottomCenterOf(at(helper, MIDDLE.offset(1, 0, 0))));
                    set(helper, MIDDLE, Blocks.AIR.defaultBlockState());
                    helper.assertFalse(blocks.isAtLocation(player, "Old mill"), "the block is gone");
                    leave(player);
                })
                .thenSucceed();
    }

    // ---- copy and build ----

    @GameTest(template = TEMPLATE, timeoutTicks = 400, batch = "block_copy")
    public static void copiedBuildingGoesUpAgainTurned(GameTestHelper helper) {
        ground(helper);
        ServerPlayer author = author(helper, new BlockPos(1, 1, 1));
        List<BlockEditResult> answers = copySomething(helper, author);
        var settings = building(BuilderSettings.Builder.BLOCK);
        settings.setTurns(1);
        settings.setOffsetX(0); // over the block itself
        settings.setOffsetZ(0);
        BlockPos site = new BlockPos(9, 1, 9);
        var builder = (BuilderBlockEntity) place(helper, site, StoryBlocks.BUILDER_BLOCK.get(), new BuilderSettings());
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(answers.size() == 1 && answers.get(0).success(), "copied " + answers))
                .thenExecute(() -> edit(helper, author, site, BlockKind.BUILDER_BLOCK, BlockEditService.Action.BUILD,
                        settings, answers))
                .thenWaitUntil(() -> helper.assertTrue(builder.state() == BuilderBlockEntity.State.DONE,
                        "is " + builder.status() + ", " + answers))
                .thenExecute(() -> {
                    // A quarter turn clockwise: what was in the west corner in the north is in the east now.
                    BlockPos corner = site.offset(settings.getOffsetX(), settings.getOffsetY(), settings.getOffsetZ());
                    assertIs(helper, corner.offset(1, 0, 0), Blocks.GOLD_BLOCK);
                    assertIs(helper, site, StoryBlocks.BUILDER_BLOCK.get());
                    assertIs(helper, corner.offset(1, 0, 2), Blocks.BARREL);
                    var barrel = (BarrelBlockEntity) helper.getLevel().getBlockEntity(at(helper, corner.offset(1, 0, 2)));
                    helper.assertTrue(barrel.getItem(4).is(Items.EMERALD), "the barrel is filled");
                    done(author);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "block_npcs")
    public static void npcBuildsWhatABlockAsksFor(GameTestHelper helper) {
        ground(helper);
        ServerPlayer author = author(helper, new BlockPos(1, 1, 1));
        List<BlockEditResult> answers = copySomething(helper, author);
        BlockPos site = new BlockPos(9, 1, 9);
        var settings = building(BuilderSettings.Builder.NPCS);
        settings.setStart(BuilderSettings.Start.REDSTONE);
        var builder = (BuilderBlockEntity) place(helper, site, StoryBlocks.BUILDER_BLOCK.get(), settings);
        var npc = npcBuilder(helper, new BlockPos(5, 1, 10));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(answers.size() == 1 && answers.get(0).success(), "copied " + answers))
                .thenIdle(45)
                .thenExecute(() -> {
                    helper.assertTrue(state(helper, site.offset(1, 0, 1)).isAir(), "nothing before the signal");
                    set(helper, site.offset(-1, 0, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
                    helper.assertTrue(builder.wantsBuilders(), "waits for NPCs, is " + builder.status());
                })
                .thenWaitUntil(() -> helper.assertTrue(builder.state() == BuilderBlockEntity.State.DONE,
                        "is " + builder.status() + ", the NPC is at " + npc.position()))
                .thenExecute(() -> {
                    assertIs(helper, site.offset(1, 0, 1), Blocks.GOLD_BLOCK);
                    assertIs(helper, site.offset(3, 0, 1), Blocks.BARREL);
                    npc.discard();
                    done(author);
                })
                .thenSucceed();
    }

    /** Three blocks long, two high and wide: gold in the north-west, a filled barrel in the north-east. */
    private static List<BlockEditResult> copySomething(GameTestHelper helper, ServerPlayer author) {
        deleteCopy();
        BlockPos copier = new BlockPos(2, 1, 2);
        set(helper, copier.offset(1, 0, 1), Blocks.GOLD_BLOCK.defaultBlockState());
        set(helper, copier.offset(2, 0, 1), Blocks.STONE_BRICKS.defaultBlockState());
        set(helper, copier.offset(2, 1, 1), Blocks.STONE_BRICKS.defaultBlockState());
        set(helper, copier.offset(3, 0, 1), Blocks.BARREL.defaultBlockState());
        ((BarrelBlockEntity) helper.getLevel().getBlockEntity(at(helper, copier.offset(3, 0, 1))))
                .setItem(4, new ItemStack(Items.EMERALD, 7));
        place(helper, copier, StoryBlocks.COPY_BLOCK.get(), new CopySettings());
        var settings = new CopySettings();
        settings.setName(BUILDING);
        settings.setWidth(3);
        settings.setHeight(2);
        settings.setLength(2);
        List<BlockEditResult> answers = new ArrayList<>();
        edit(helper, author, copier, BlockKind.COPY_BLOCK, BlockEditService.Action.COPY, settings, answers);
        // The file is written on another thread, and a slow disk can take longer than all the ticks of a test.
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        helper.getLevel().getServer().managedBlock(() -> !answers.isEmpty() || System.nanoTime() > until);
        return answers;
    }

    private static BuilderSettings building(BuilderSettings.Builder by) {
        var settings = new BuilderSettings();
        settings.setBuilding(NamespacedId.of("storynpcs", BUILDING));
        settings.setBuilder(by);
        return settings;
    }

    private static void edit(GameTestHelper helper, ServerPlayer author, BlockPos pos, BlockKind kind,
                             BlockEditService.Action action, BlockSettings settings, List<BlockEditResult> answers) {
        BlockEditService.edit(author, at(helper, pos), kind, action, BlockKind.write(settings), answers::add);
    }

    private static void done(ServerPlayer author) {
        deleteCopy();
        leave(author);
    }

    private static void deleteCopy() {
        try {
            Files.deleteIfExists(SchematicStore.creatorDir().resolve(BUILDING + ".schem"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static StoryNpcEntity npcBuilder(GameTestHelper helper, BlockPos pos) {
        NamespacedId id = NamespacedId.of("storynpcs:test/open_builder");
        NpcDefinition definition = new NpcDefinition(id, "Builder");
        definition.getAi().setWatchClosest(false);
        definition.getAi().setMovementType(NpcAi.MovementType.STANDING);
        JobConfig job = new JobConfig(JobType.BUILDER);
        job.setBuildBlocksPerSecond(20);
        definition.setJob(job);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), BlockPos.ZERO);
        Vec3 start = Vec3.atBottomCenterOf(at(helper, pos));
        npc.moveTo(start.x, start.y, start.z);
        npc.setStartPosition(npc.blockPosition());
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        service.deleteNpc(id);
        service.createNpc(definition);
        npc.setDefinitionId(id.toString());
        return npc;
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 40, batch = "block_rights")
    public static void onlyOperatorsChangeBlocks(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, MIDDLE.offset(2, 0, 0));
        var block = place(helper, MIDDLE, StoryBlocks.REDSTONE_BLOCK.get(), new RedstoneSettings());
        var changed = new RedstoneSettings();
        changed.setOnDistance(99);
        List<BlockEditResult> answers = new ArrayList<>();
        edit(helper, player, MIDDLE, BlockKind.REDSTONE_BLOCK, BlockEditService.Action.SAVE, changed, answers);
        helper.assertFalse(answers.get(0).success(), "refused");
        helper.assertTrue(((RedstoneSettings) block.settings()).getOnDistance() == 12, "nothing changed");
        ServerPlayer author = author(helper, MIDDLE.offset(0, 0, 2));
        edit(helper, author, MIDDLE, BlockKind.BORDER, BlockEditService.Action.SAVE, new BorderSettings(), answers);
        helper.assertTrue(answers.get(1).text().equals("gone"), "there is another block");
        edit(helper, author, MIDDLE, BlockKind.REDSTONE_BLOCK, BlockEditService.Action.SAVE, changed, answers);
        helper.assertTrue(answers.get(2).success() && ((RedstoneSettings) block.settings()).getOnDistance() == 99, "saved");
        leave(author);
        leave(player);
        helper.succeed();
    }

    // ---- bench ----

    @GameTest(template = TEMPLATE, timeoutTicks = 60, batch = "block_bench")
    public static void benchLaysOutAndMakesARecipe(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, MIDDLE.offset(2, 0, 0));
        NamespacedId group = NamespacedId.of("storynpcs:test/bench_group");
        List<String> grid = new ArrayList<>(Collections.nCopies(CarpentryRecipe.LARGE_GRID, ""));
        grid.set(0, "minecraft:oak_planks");
        grid.set(5, "minecraft:water_bucket");
        grid.set(15, "minecraft:oak_planks");
        var recipe = new CarpentryRecipe();
        recipe.setId(NamespacedId.of("storynpcs:test/bench"));
        recipe.setGroupId(group);
        recipe.setGrid(grid);
        recipe.setOutputItemId("minecraft:barrel");
        recipe.setOutputCount(2);
        StoryNpcsAccess.mod(player).getRegistry().registerRecipe(recipe);
        var settings = new BenchSettings();
        settings.setGroup(group);
        place(helper, MIDDLE, StoryBlocks.CARPENTRY_BENCH.get(), settings);
        player.getInventory().add(new ItemStack(Items.OAK_PLANKS, 3));
        player.getInventory().add(new ItemStack(Items.WATER_BUCKET));
        use(helper, player, MIDDLE);
        helper.assertTrue(player.containerMenu instanceof BenchMenu, "the bench is open");
        var menu = (BenchMenu) player.containerMenu;
        menu.clickMenuButton(player, 0);
        helper.assertTrue(menu.slots.get(0).getItem().is(Items.BARREL) && menu.slots.get(0).getItem().getCount() == 2,
                "it shows " + menu.slots.get(0).getItem());
        menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
        assertHas(helper, player, Items.BARREL, 2);
        player.closeContainer();
        assertHas(helper, player, Items.OAK_PLANKS, 1);
        assertHas(helper, player, Items.BUCKET, 1);
        assertHas(helper, player, Items.WATER_BUCKET, 0);
        leave(player);
        helper.succeed();
    }

    private static void assertHas(GameTestHelper helper, Player player, net.minecraft.world.item.Item item, int count) {
        helper.assertTrue(player.getInventory().countItem(item) == count,
                "has " + player.getInventory().countItem(item) + " of " + item + ", not " + count);
    }

    // ---- scripts ----

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "block_script")
    public static void scriptedBlockDoesWhatItsScriptSays(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, MIDDLE.offset(2, 0, 0));
        var settings = new ScriptedSettings();
        settings.setScripts(List.of(script(helper, "block", """
                function init() { storynpcs.setData('clicks', 0); }
                function interact() {
                  storynpcs.setData('clicks', storynpcs.getData('clicks') + 1);
                  storynpcs.setPower(15);
                  storynpcs.setLight(9);
                  storynpcs.setSolid(false);
                  storynpcs.setLook('minecraft:hay_block[axis=x]');
                }
                function redstone() { storynpcs.setLight(storynpcs.receivedPower()); }
                function touch() { storynpcs.runCommand('setblock ~ ~2 ~ minecraft:gold_block'); }
                """)));
        settings.setLight(3);
        var block = (ScriptedBlockEntity) place(helper, MIDDLE, StoryBlocks.SCRIPTED_BLOCK.get(), settings);
        helper.assertTrue(state(helper, MIDDLE).getValue(ScriptedBlock.LIGHT) == 3, "shines as the settings say");
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> use(helper, player, MIDDLE))
                .thenIdle(3)
                .thenExecute(() -> {
                    BlockState now = state(helper, MIDDLE);
                    helper.assertTrue(now.getValue(ScriptedBlock.POWER) == 15 && now.getValue(ScriptedBlock.LIGHT) == 9
                            && !now.getValue(ScriptedBlock.SOLID), "changed by the click, is " + now);
                    helper.assertTrue(block.look().is(Blocks.HAY_BLOCK), "looks like hay");
                    helper.assertTrue(now.getCollisionShape(helper.getLevel(), at(helper, MIDDLE)).isEmpty(), "not solid");
                    // As after a restart.
                    var level = helper.getLevel();
                    var saved = block.saveWithFullMetadata(level.registryAccess());
                    var again = (ScriptedBlockEntity) BlockEntity.loadStatic(at(helper, MIDDLE), now, saved,
                            level.registryAccess());
                    helper.assertTrue(again.look().is(Blocks.HAY_BLOCK) && again.data().toString().contains("clicks"),
                            "it keeps its look and its data: " + saved);
                    set(helper, MIDDLE.offset(-1, 0, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(state(helper, MIDDLE).getValue(ScriptedBlock.LIGHT) == 15, "heard the signal");
                    player.moveTo(Vec3.atBottomCenterOf(at(helper, MIDDLE)));
                    // Nobody moves this player, so nothing would notice where it stands.
                    for (int i = 0; i < 10; i++) {
                        player.tickCount = i;
                        state(helper, MIDDLE).entityInside(helper.getLevel(), at(helper, MIDDLE), player);
                    }
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    assertIs(helper, MIDDLE.above(2), Blocks.GOLD_BLOCK);
                    leave(player);
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "block_door")
    public static void doorOpensForTheRightPlayerAndClosesItself(GameTestHelper helper) {
        ground(helper);
        ServerPlayer player = player(helper, MIDDLE.offset(2, 0, 0));
        Block door = StoryBlocks.SCRIPTED_DOOR.get();
        set(helper, MIDDLE, door.defaultBlockState());
        set(helper, MIDDLE.above(), door.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        var block = (StoryBlockEntity<?>) helper.getLevel().getBlockEntity(at(helper, MIDDLE));
        var settings = new DoorSettings();
        settings.setConditions(NEVER);
        settings.setCloseAfter(1);
        settings.setScripts(List.of(script(helper, "door", """
                function door() { if (storynpcs.isDoorOpen()) storynpcs.runCommand('setblock ~ ~3 ~ minecraft:gold_block'); }
                """)));
        block.apply(settings);
        helper.startSequence()
                .thenExecute(() -> {
                    use(helper, player, MIDDLE.above());
                    assertOpen(helper, false);
                    set(helper, MIDDLE.offset(-1, 0, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
                    assertOpen(helper, false);
                    set(helper, MIDDLE.offset(-1, 0, 0), Blocks.AIR.defaultBlockState());
                    settings.setConditions(List.of());
                    block.apply(settings);
                    use(helper, player, MIDDLE.above());
                    assertOpen(helper, true);
                })
                .thenIdle(3)
                .thenExecute(() -> assertIs(helper, MIDDLE.above(3), Blocks.GOLD_BLOCK))
                .thenWaitUntil(() -> assertOpen(helper, false))
                .thenExecute(() -> {
                    settings.setRedstone(true);
                    block.apply(settings);
                    set(helper, MIDDLE.offset(-1, 0, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
                    assertOpen(helper, true);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    assertOpen(helper, true); // the signal holds it
                    set(helper, MIDDLE.offset(-1, 0, 0), Blocks.AIR.defaultBlockState());
                    assertOpen(helper, false);
                    set(helper, MIDDLE.below(), Blocks.AIR.defaultBlockState());
                    assertIs(helper, MIDDLE, door);
                    set(helper, MIDDLE.above(), Blocks.AIR.defaultBlockState());
                    helper.assertTrue(state(helper, MIDDLE).isAir(), "both halves go together");
                    leave(player);
                })
                .thenSucceed();
    }

    private static void assertOpen(GameTestHelper helper, boolean open) {
        for (BlockPos half : List.of(MIDDLE, MIDDLE.above())) {
            helper.assertTrue(state(helper, half).getValue(DoorBlock.OPEN) == open, "open: " + open + " at " + half);
        }
    }

    private static NamespacedId script(GameTestHelper helper, String name, String source) {
        NamespacedId id = NamespacedId.of("storynpcs:test/placed_" + name);
        ScriptDefinition script = new ScriptDefinition();
        script.setId(id);
        script.setSource(source);
        script.setHooks(List.of("init", "interact", "redstone", "touch", "door"));
        script.setCapabilities(List.of("block.change", "npc.command"));
        var mod = StoryNpcsAccess.mod(helper.getLevel());
        mod.getRegistry().registerScript(script);
        mod.getScriptRuntime().unregister(id.toString());
        mod.getScriptRuntime().register(script);
        return id;
    }

    // ---- fixtures ----

    private static StoryBlockEntity<?> place(GameTestHelper helper, BlockPos pos, Block block, BlockSettings settings) {
        set(helper, pos, block.defaultBlockState());
        var entity = (StoryBlockEntity<?>) helper.getLevel().getBlockEntity(at(helper, pos));
        entity.apply(settings);
        return entity;
    }

    private static void use(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
        BlockPos there = at(helper, pos);
        state(helper, pos).useWithoutItem(helper.getLevel(), player,
                new BlockHitResult(Vec3.atCenterOf(there), Direction.UP, there, false));
    }

    private static void assertIs(GameTestHelper helper, BlockPos pos, Block block) {
        helper.assertTrue(state(helper, pos).is(block), "at " + pos.toShortString() + " is "
                + BuiltInRegistries.BLOCK.getKey(state(helper, pos).getBlock()) + ", not " + block);
    }

    private static BlockState state(GameTestHelper helper, BlockPos pos) {
        return helper.getLevel().getBlockState(at(helper, pos));
    }

    private static void set(GameTestHelper helper, BlockPos pos, BlockState state) {
        helper.getLevel().setBlockAndUpdate(at(helper, pos), state);
    }

    /** In survival mode and without rights, unlike the player that the game makes for tests. */
    private static ServerPlayer player(GameTestHelper helper, BlockPos pos) { return join(helper, pos, 0); }

    private static ServerPlayer author(GameTestHelper helper, BlockPos pos) { return join(helper, pos, 2); }

    private static ServerPlayer join(GameTestHelper helper, BlockPos pos, int permissions) {
        var level = helper.getLevel();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "block-tester"), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(),
                ClientInformation.createDefault()) {
            @Override
            protected int getPermissionLevel() { return permissions; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        player.moveTo(Vec3.atBottomCenterOf(at(helper, pos)));
        return player;
    }

    private static void leave(ServerPlayer player) { player.getServer().getPlayerList().remove(player); }

    private static BlockPos at(GameTestHelper helper, BlockPos pos) {
        BlockPos test = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos(test.getX() & ~15, test.getY(), test.getZ() & ~15).offset(pos);
    }

    private static void ground(GameTestHelper helper) {
        var level = helper.getLevel();
        level.getEntitiesOfClass(StoryNpcEntity.class, new AABB(at(helper, MIDDLE)).inflate(20))
                .forEach(StoryNpcEntity::discard);
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(15, 8, 15))) {
            level.setBlock(at(helper, pos), Blocks.AIR.defaultBlockState(), 18);
        }
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(15, 0, 15))) {
            level.setBlockAndUpdate(at(helper, pos), Blocks.STONE.defaultBlockState());
        }
    }
}

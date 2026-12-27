package com.storynpcs.gametest;

import com.mojang.authlib.GameProfile;
import com.storynpcs.block.BoardBlock;
import com.storynpcs.block.RankingBoardEntity;
import com.storynpcs.block.StoryBlocks;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.service.QuestProgressionMutationRequest;
import com.storynpcs.StoryNpcsAccess;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.ClientSideMerchant;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/** Steps that count what players make, catch and use, quests with a clock, and rewards to pick from. */
public class QuestStepGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos FLOOR = new BlockPos(1, 1, 1);

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void whatPlayersMakeAndCatchCounts(GameTestHelper helper) {
        var mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId craft = quest(helper, "craft", quest -> {},
                new QuestObjective("bread", QuestObjective.Type.CRAFT_ITEM, "minecraft:bread", 6));
        NamespacedId fish = quest(helper, "fish", quest -> {},
                new QuestObjective("fish", QuestObjective.Type.FISH_ITEM, "#minecraft:fishes", 2));
        ServerPlayer player = player(helper, "Cook");
        start(helper, player, craft);
        start(helper, player, fish);

        player.containerMenu = new MerchantMenu(1, player.getInventory(), new ClientSideMerchant(player));
        make(player, new ItemStack(Items.BREAD, 6));
        helper.assertTrue(count(player, craft, "bread") == 0, "bread from a villager is not made");
        player.containerMenu = player.inventoryMenu;
        make(player, new ItemStack(Items.CAKE));
        make(player, new ItemStack(Items.BREAD, 4));
        helper.assertTrue(count(player, craft, "bread") == 4, "each piece counts, got " + count(player, craft, "bread"));
        make(player, new ItemStack(Items.BREAD, 4));
        helper.assertTrue(state(player, craft).getStatus() == QuestProgressState.Status.COMPLETED, "enough bread");

        catchFish(helper, player, new ItemStack(Items.STICK));
        helper.assertTrue(count(player, fish, "fish") == 0, "a stick is no fish");
        catchFish(helper, player, new ItemStack(Items.COD));
        catchFish(helper, player, new ItemStack(Items.SALMON));
        helper.assertTrue(state(player, fish).getStatus() == QuestProgressState.Status.COMPLETED, "any fish counts");
        leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void eachBlockOfAKindCountsOnce(GameTestHelper helper) {
        BlockPos named = helper.absolutePos(FLOOR);
        NamespacedId kind = quest(helper, "use_kind", quest -> {},
                new QuestObjective("bells", QuestObjective.Type.USE_BLOCK, "minecraft:lever", 2));
        NamespacedId one = quest(helper, "use_one", quest -> {}, new QuestObjective("lever",
                QuestObjective.Type.USE_BLOCK, named.getX() + "," + named.getY() + "," + named.getZ(), 2));
        helper.setBlock(FLOOR, Blocks.LEVER);
        helper.setBlock(FLOOR.above(), Blocks.LEVER);
        ServerPlayer player = player(helper, "Ringer");
        start(helper, player, kind);
        start(helper, player, one);
        use(helper, player, FLOOR);
        use(helper, player, FLOOR);
        helper.assertTrue(count(player, kind, "bells") == 1, "the same lever counts once");
        helper.assertTrue(state(player, one).getStatus() == QuestProgressState.Status.COMPLETED,
                "a lever that is meant itself counts each time");
        use(helper, player, FLOOR.above());
        helper.assertTrue(state(player, kind).getStatus() == QuestProgressState.Status.COMPLETED, "another lever does");
        leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aLargeBoardIsOneBlockToLookAt(GameTestHelper helper) {
        helper.setBlock(FLOOR, StoryBlocks.RANKING_BOARD.get().defaultBlockState()
                .setValue(BoardBlock.FACING, Direction.SOUTH).setValue(BoardBlock.STANDING, false));
        RankingBoardEntity board = helper.getBlockEntity(FLOOR, RankingBoardEntity.class);
        board.apply(RankingGameTests.settings(RankingSettings.Size.LARGE));
        NamespacedId quest = quest(helper, "use_board", q -> {},
                new QuestObjective("boards", QuestObjective.Type.USE_BLOCK, "storynpcs:ranking_board", 2));
        ServerPlayer player = player(helper, "Reader");
        start(helper, player, quest);
        helper.startSequence().thenIdle(15).thenExecute(() -> {
            helper.assertBlockPresent(StoryBlocks.BOARD_PART.get(), FLOOR.above());
            use(helper, player, FLOOR.above());
            helper.assertTrue(count(player, quest, "boards") == 1, "a corner of the board is the board");
            use(helper, player, FLOOR.west());
            use(helper, player, FLOOR);
            helper.assertTrue(count(player, quest, "boards") == 1, "and all of it is one board");
            leave(player);
        }).thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aStepCanCountInOneRegionOnly(GameTestHelper helper) {
        var mod = StoryNpcsAccess.mod(helper.getLevel());
        BlockPos middle = helper.absolutePos(FLOOR);
        Region region = new Region(NamespacedId.of("storynpcs:test/quest_step"), "Step");
        region.setDimension(NamespacedId.of(helper.getLevel().dimension().identifier().toString()));
        region.setAreas(List.of(new RegionArea(middle.getX(), middle.getY(), middle.getZ(),
                middle.getX(), middle.getY() + 1, middle.getZ())));
        helper.assertFalse(mod.getApplicationService().saveRegion(region).hasErrors(), "the region saves");
        var step = new QuestObjective("husks", QuestObjective.Type.KILL_ENTITY, "minecraft:husk", 1);
        step.setRegion(region.getId().toString());
        NamespacedId quest = quest(helper, "in_region", q -> {}, step);
        ServerPlayer player = player(helper, "Hunter");
        start(helper, player, quest);
        defeat(helper, player, new BlockPos(0, 1, 0));
        helper.assertTrue(count(player, quest, "husks") == 0, "outside of the region");
        defeat(helper, player, FLOOR);
        helper.assertTrue(state(player, quest).getStatus() == QuestProgressState.Status.COMPLETED, "inside");
        mod.getRegistry().removeRegion(region.getId());
        leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void aQuestFailsWhenItsTimeIsUp(GameTestHelper helper) {
        NamespacedId quest = quest(helper, "timed", q -> q.setTimeLimitSeconds(2),
                new QuestObjective("wait", QuestObjective.Type.CUSTOM, "wait", 1));
        ServerPlayer player = player(helper, "Runner");
        start(helper, player, quest);
        helper.runAfterDelay(15, () -> helper.assertTrue(
                state(player, quest).getStatus() == QuestProgressState.Status.IN_PROGRESS, "there is still time"));
        helper.runAfterDelay(90, () -> {
            helper.assertTrue(state(player, quest).getStatus() == QuestProgressState.Status.FAILED, "time is up");
            start(helper, player, quest);
            helper.runAfterDelay(15, () -> {
                helper.assertTrue(state(player, quest).getStatus() == QuestProgressState.Status.IN_PROGRESS,
                        "the next try has the full time");
                leave(player);
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aPlayerPicksOneReward(GameTestHelper helper) {
        var mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId quest = quest(helper, "pick", q -> q.setRewards(List.of(pick("minecraft:diamond", 3),
                pick("minecraft:emerald", 9))), new QuestObjective("lever", QuestObjective.Type.USE_BLOCK, "*", 1));
        helper.setBlock(FLOOR, Blocks.LEVER);
        ServerPlayer player = player(helper, "Chooser");
        start(helper, player, quest);
        use(helper, player, FLOOR);
        helper.assertTrue(player.getInventory().isEmpty(), "nothing before the choice");
        var waiting = mod.getApplicationService().rewardChoices(player.getUUID());
        helper.assertTrue(waiting.size() == 1, "one choice waits");
        var choices = mod.getQuestWorldTracker().rewardChoices();
        choices.pick(player, waiting.getFirst().id(), 1);
        choices.pick(player, waiting.getFirst().id(), 0);
        helper.assertTrue(player.getInventory().countItem(Items.EMERALD) == 9
                && player.getInventory().countItem(Items.DIAMOND) == 0, "one reward, not two");
        leave(player);
        helper.succeed();
    }

    private static QuestReward pick(String item, int amount) {
        QuestReward reward = new QuestReward(QuestReward.Type.ITEM, item, amount);
        reward.setPick(true);
        return reward;
    }

    @GameTest(template = TEMPLATE, batch = "quest_named_items")
    public static void aNamedRewardIsToldByItsName(GameTestHelper helper) {
        for (String[] row : new String[][] {
                {"Spare Rod", "{\"minecraft:custom_name\":\"\\\"Spare Rod\\\"\",\"minecraft:damage\":3}"},
                {"Old Rod", "{Damage:3,display:{Name:'{\"text\":\"Old Rod\"}'}}"},
                {null, ""}, {null, "{}"}, {null, "[]"}, {null, "not data"}, {null, "{Damage:3}"},
                {"Spare Rod", "{\"minecraft:custom_name\":\"Spare Rod\"}"},
                {"Red Rod", "{\"custom_name\":{\"text\":\"Red Rod\",\"color\":\"red\"}}"},
                {"{", "{\"minecraft:custom_name\":\"{\"}"}, {null, "{\"minecraft:custom_name\":7}"}}) {
            String name = SavedItemData.name(row[1]).map(Component::getString).orElse(null);
            helper.assertTrue(Objects.equals(name, row[0]), row[1] + " is called " + name);
        }
        helper.succeed();
    }

    /** What the slot of a crafting table or furnace does with what is taken out. */
    private static void make(ServerPlayer player, ItemStack made) {
        made.onCraftedBy(player, made.getCount());
    }

    private static void catchFish(GameTestHelper helper, ServerPlayer player, ItemStack fish) {
        var hook = new FishingHook(player, helper.getLevel(), 0, 0);
        NeoForge.EVENT_BUS.post(new ItemFishedEvent(List.of(fish), 1, hook));
        hook.discard();
        player.fishing = null;
    }

    private static void defeat(GameTestHelper helper, ServerPlayer player, BlockPos at) {
        var husk = helper.spawn(EntityType.HUSK, at);
        husk.hurt(player.damageSources().playerAttack(player), Float.MAX_VALUE);
    }

    private static void use(GameTestHelper helper, ServerPlayer player, BlockPos block) {
        BlockPos place = helper.absolutePos(block);
        player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(place), Direction.UP, place, false));
    }

    static NamespacedId quest(GameTestHelper helper, String name, Consumer<Quest> more, QuestObjective... steps) {
        Quest quest = new Quest(NamespacedId.of("storynpcs:test/step_" + name), name);
        quest.setObjectives(List.of(steps));
        more.accept(quest);
        var saved = StoryNpcsAccess.mod(helper.getLevel()).getApplicationService().saveQuest(quest);
        helper.assertFalse(saved.hasErrors(), "quest should save: " + saved.getErrors());
        return quest.getId();
    }

    static void start(GameTestHelper helper, ServerPlayer player, NamespacedId quest) {
        var service = StoryNpcsAccess.mod(helper.getLevel()).getApplicationService();
        UUID id = player.getUUID();
        var result = service.mutateQuestProgression(QuestProgressionMutationRequest.start("system", null, id,
                quest, service.currentQuestProgressionRevision(id), UUID.randomUUID()));
        helper.assertTrue(result.applied(), "quest should start: " + result.diagnostics().getErrors());
    }

    static boolean isDone(ServerPlayer player, NamespacedId quest) {
        return state(player, quest).getStatus() == QuestProgressState.Status.COMPLETED;
    }

    private static QuestProgressState state(ServerPlayer player, NamespacedId quest) {
        return StoryNpcsAccess.mod(player.level()).getProgressionRepository()
                .getOrCreate(player.getUUID()).getQuests().get(quest);
    }

    static int count(ServerPlayer player, NamespacedId quest, String step) {
        return state(player, quest).getCount(step);
    }

    static ServerPlayer player(GameTestHelper helper, String name) {
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        var server = helper.getLevel().getServer();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket()); // until then nothing harms them
        player.setGameMode(GameType.SURVIVAL);
        player.setInvulnerable(true);
        player.snapTo(helper.absoluteVec(new Vec3(1.5, 3, 1.5)));
        return player;
    }

    static void leave(ServerPlayer player) { player.level().getServer().getPlayerList().remove(player); }
}

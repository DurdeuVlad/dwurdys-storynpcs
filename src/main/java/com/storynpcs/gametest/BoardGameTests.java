package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.BoardBlock;
import com.storynpcs.block.QuestBoardEntity;
import com.storynpcs.block.StoryBlocks;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.board.BoardBook.State;
import com.storynpcs.domain.board.BoardTask;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.network.ServerboundBoardPayload.Action;
import com.storynpcs.runtime.board.BoardView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static com.storynpcs.gametest.PartyGameTests.leave;
import static com.storynpcs.gametest.PartyGameTests.party;
import static com.storynpcs.gametest.PartyGameTests.player;

/** Quest boards as players use them: by a click on the block, and by what their window sends. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public class BoardGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos MIDDLE = new BlockPos(1, 1, 1);

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aDayAtTheBoard(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        QuestBoard board = board("day", 2, "minecraft:husk", "minecraft:husk");
        board.setChest(List.of(new QuestReward(QuestReward.Type.ITEM, "minecraft:diamond", 2)));
        mod.getRegistry().registerBoard(board);
        ServerPlayer player = player(helper, "Reader");

        send(mod, player, board, Action.REFRESH, null);
        helper.assertTrue(player.getInventory().isEmpty(), "nothing can be sent before the board is opened");
        click(helper, board, player);
        List<BoardView.Task> tasks = view(helper, mod, player, board).tasks();
        helper.assertTrue(tasks.size() == 2, "two tasks, got " + tasks);
        send(mod, player, board, Action.OPEN_CHEST, null);
        helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 0, "the chest is closed at first");

        for (BoardView.Task task : tasks) send(mod, player, board, Action.BEGIN, task.id());
        var husk = helper.spawn(EntityType.HUSK, MIDDLE);
        husk.hurt(player.damageSources().playerAttack(player), Float.MAX_VALUE);
        BoardView after = view(helper, mod, player, board);
        helper.assertTrue(after.tasks().stream().allMatch(task -> task.state() == State.DONE), "both are done: " + after);
        helper.assertTrue(player.getInventory().countItem(Items.EMERALD) == 2, "each gave its reward");
        helper.assertTrue(after.chests() == 1, "a chest waits");
        send(mod, player, board, Action.OPEN_CHEST, null);
        send(mod, player, board, Action.OPEN_CHEST, null);
        helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 2, "the chest is given once");
        send(mod, player, board, Action.BEGIN, tasks.getFirst().id());
        helper.assertTrue(view(helper, mod, player, board).tasks().getFirst().state() == State.DONE, "no second time today");
        leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aSwapIsPaidFor(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        QuestBoard board = board("swap", 1, "minecraft:cow", "minecraft:pig", "minecraft:sheep", "minecraft:goat");
        board.getSwap().setMost(2);
        board.getSwap().setPrice(3);
        mod.getRegistry().registerBoard(board);
        ServerPlayer player = player(helper, "Swapper");
        click(helper, board, player);

        String first = only(helper, mod, player, board);
        send(mod, player, board, Action.SWAP, first);
        String second = only(helper, mod, player, board);
        helper.assertFalse(second.equals(first), "the first swap is free");
        send(mod, player, board, Action.SWAP, second);
        helper.assertTrue(only(helper, mod, player, board).equals(second), "the next one costs, and there is nothing to pay with");
        player.getInventory().add(new ItemStack(Items.EMERALD, 5));
        send(mod, player, board, Action.SWAP, second);
        String third = only(helper, mod, player, board);
        helper.assertFalse(third.equals(second), "paid");
        helper.assertTrue(player.getInventory().countItem(Items.EMERALD) == 2, "three emeralds are gone");
        send(mod, player, board, Action.SWAP, third);
        helper.assertTrue(only(helper, mod, player, board).equals(third), "no swaps left");
        helper.assertTrue(player.getInventory().countItem(Items.EMERALD) == 2, "and nothing taken for it");

        send(mod, player, board, Action.BEGIN, third);
        send(mod, player, board, Action.GIVE_UP, third);
        helper.assertTrue(view(helper, mod, player, board).tasks().getFirst().state() == State.OPEN, "given up");
        player.moveTo(player.getX() + 40, player.getY(), player.getZ());
        send(mod, player, board, Action.BEGIN, third);
        helper.assertTrue(view(helper, mod, player, board).tasks().getFirst().state() == State.OPEN, "too far from the board");
        leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aPartyDoesOneTaskTogether(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        QuestBoard board = board("together", 1, "minecraft:stray", "minecraft:drowned", "minecraft:bogged");
        board.getTasks().forEach(task -> task.setRewards(List.of(new QuestReward(QuestReward.Type.ITEM, "minecraft:gold_ingot", 1))));
        mod.getRegistry().registerBoard(board);
        ServerPlayer hero = player(helper, "Sharer");
        ServerPlayer friend = player(helper, "Helper");
        ServerPlayer stranger = player(helper, "Nosy");
        party(helper, mod, hero, friend);
        click(helper, board, hero);
        String task = only(helper, mod, hero, board);
        send(mod, hero, board, Action.SHARE, task);
        helper.assertFalse(mod.getQuestBoards().accept(friend), "a task has to be begun first");
        send(mod, hero, board, Action.BEGIN, task);
        send(mod, hero, board, Action.SHARE, task);
        helper.assertFalse(mod.getQuestBoards().accept(stranger), "nobody asked the stranger");
        helper.assertTrue(mod.getQuestBoards().accept(friend), "the friend joins");
        helper.assertFalse(mod.getQuestBoards().accept(friend), "an invitation works once");
        helper.assertTrue(only(helper, mod, friend, board).equals(task), "it took the place of their own");

        EntityType<?> prey = task.contains("stray") ? EntityType.STRAY : task.contains("drowned") ? EntityType.DROWNED : EntityType.BOGGED;
        var mob = (net.minecraft.world.entity.LivingEntity) helper.spawn(prey, MIDDLE);
        mob.hurt(hero.damageSources().playerAttack(hero), Float.MAX_VALUE);
        for (ServerPlayer member : List.of(hero, friend)) {
            helper.assertTrue(member.getInventory().countItem(Items.GOLD_INGOT) == 1, member.getScoreboardName() + " got the reward");
        }
        leave(hero, friend, stranger);
        helper.succeed();
    }

    // ---- fixtures ----

    /** One task for each kind of mob, named after it. */
    private static QuestBoard board(String name, int atOnce, String... mobs) {
        QuestBoard board = new QuestBoard(NamespacedId.of("gametest:board_" + name), name);
        List<BoardTask> tasks = new ArrayList<>();
        for (String mob : mobs) {
            BoardTask task = new BoardTask(mob.substring(mob.indexOf(':') + 1) + "_" + tasks.size(),
                    new QuestObjective("task", QuestObjective.Type.KILL_ENTITY, mob, 1));
            task.setRewards(List.of(new QuestReward(QuestReward.Type.ITEM, "minecraft:emerald", 1)));
            tasks.add(task);
        }
        board.setTasks(tasks);
        board.setTasksPerPlayer(atOnce);
        return board;
    }

    private static void click(GameTestHelper helper, QuestBoard board, ServerPlayer player) {
        helper.setBlock(MIDDLE.south(), StoryBlocks.QUEST_BOARD.get().defaultBlockState().setValue(BoardBlock.FACING, Direction.NORTH));
        QuestBoardEntity block = helper.getBlockEntity(MIDDLE.south());
        BoardSettings settings = new BoardSettings();
        settings.setBoard(board.getId().toString());
        block.apply(settings);
        helper.assertTrue(block.status().isEmpty(), "the block is fine: " + block.status());
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.useBlock(MIDDLE.south(), player);
    }

    private static void send(StoryNpcs mod, ServerPlayer player, QuestBoard board, Action action, String task) {
        mod.getQuestBoards().act(player, action, board.getId().toString(), task == null ? "" : task);
    }

    private static BoardView view(GameTestHelper helper, StoryNpcs mod, ServerPlayer player, QuestBoard board) {
        var view = mod.getQuestBoards().view(player, board);
        helper.assertTrue(view.isPresent(), "the board can be seen");
        return view.get();
    }

    private static String only(GameTestHelper helper, StoryNpcs mod, ServerPlayer player, QuestBoard board) {
        List<BoardView.Task> tasks = view(helper, mod, player, board).tasks();
        helper.assertTrue(tasks.size() == 1, "one task, got " + tasks);
        return tasks.getFirst().id();
    }
}

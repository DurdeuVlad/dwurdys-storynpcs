package com.storynpcs.gametest;

import com.mojang.authlib.GameProfile;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.BoardBlock;
import com.storynpcs.block.RankingBoardEntity;
import com.storynpcs.block.StoryBlocks;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.ranking.Ranking;
import com.storynpcs.domain.ranking.RankingBy;
import com.storynpcs.domain.ranking.RankingPeriod;
import com.storynpcs.domain.ranking.RankingSheet;
import com.storynpcs.runtime.ranking.Rankings.Question;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.util.List;
import java.util.UUID;

/** Who stands on a ranking board, and what a board of several blocks covers. */
public class RankingGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    private static final BlockPos MIDDLE = new BlockPos(1, 1, 1);

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "ranking")
    public static void whoIsAwayKeepsTheirPlace(GameTestHelper helper) {
        // A new one in each run, since the world remembers who has beaten it.
        NamespacedId prey = NamespacedId.of("storynpcs:test/ranked_prey_" + UUID.randomUUID());
        Question question = new Question(RankingBy.NPC_DEFEATS, prey.toString(), RankingPeriod.ALL_TIME, false);
        ServerPlayer first = player(helper, "RankFirst");
        ServerPlayer second = player(helper, "RankSecond");
        MinecraftServer server = helper.getLevel().getServer();
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(mod.getRankings().version() > 0, "records are read"))
                .thenExecute(() -> {
                    var service = mod.getApplicationService();
                    service.addNpcDefeats(first.getUUID(), prey, 3);
                    service.addNpcDefeats(second.getUUID(), prey, 1);
                    server.getPlayerList().remove(first);
                    helper.assertTrue(!mod.getProgressionRepository().loadedPlayers().contains(first.getUUID()), "gone from memory");
                    mod.getRankings().refresh(server);
                    helper.assertTrue(names(mod, server, question).equals(List.of("RankFirst", "RankSecond")),
                            "both have a place: " + names(mod, server, question));

                    service.hideFromRankings(first.getUUID(), "RankFirst", true);
                    mod.getRankings().refresh(server);
                    helper.assertTrue(names(mod, server, question).equals(List.of("RankSecond")), "one is hidden");

                    server.getPlayerList().op(second.nameAndId());
                    ServerSettings.RANKINGS_HIDE_OPERATORS.set(true);
                    try {
                        mod.getRankings().refresh(server);
                        helper.assertTrue(names(mod, server, question).isEmpty(), "operators are left out");
                    } finally {
                        ServerSettings.RANKINGS_HIDE_OPERATORS.set(false);
                        server.getPlayerList().deop(second.nameAndId());
                    }
                    server.getPlayerList().remove(second);
                }).thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "ranking")
    public static void aNewWeekBeginsAtZero(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        var board = server.getScoreboard();
        // A new one in each run, since the world remembers when its weeks began.
        String name = "ranking_test_" + UUID.randomUUID();
        var coins = board.addObjective(name, ObjectiveCriteria.DUMMY, Component.literal("Coins"),
                ObjectiveCriteria.RenderType.INTEGER, false, null);
        Question week = new Question(RankingBy.SCORE, name, RankingPeriod.WEEK, false);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(mod.getRankings().version() > 0, "records are read"))
                .thenExecute(() -> {
                    board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("RankOld"), coins).set(500);
                    board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("#helper"), coins).set(9000);
                    mod.getRankings().refresh(server);
                    helper.assertTrue(mod.getRankings().ask(server, week).places().isEmpty(), "what was before does not count");
                    board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("RankOld"), coins).add(5);
                    board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("RankNew"), coins).set(30);
                    mod.getRankings().refresh(server);
                    List<Ranking.Place> places = mod.getRankings().ask(server, week).places();
                    helper.assertTrue(places.equals(List.of(new Ranking.Place(1, "RankNew", 30),
                            new Ranking.Place(2, "RankOld", 5))), "only this week counts: " + places);
                    helper.assertTrue(names(mod, server, new Question(RankingBy.SCORE, name, RankingPeriod.ALL_TIME, false))
                            .equals(List.of("RankOld", "RankNew")), "of all time without the helper");
                    board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("RankOld"), coins).set(40);
                    mod.getRankings().refresh(server);
                    helper.assertTrue(names(mod, server, week).equals(List.of("RankOld", "RankNew")), "an emptied score counts anew");
                    board.removeObjective(coins);
                }).thenSucceed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200, batch = "ranking")
    public static void aLargeBoardIsSolidAllOver(GameTestHelper helper) {
        helper.setBlock(MIDDLE, StoryBlocks.RANKING_BOARD.get().defaultBlockState()
                .setValue(BoardBlock.FACING, Direction.SOUTH).setValue(BoardBlock.STANDING, false));
        helper.setBlock(MIDDLE.east(), Blocks.GOLD_BLOCK);
        RankingBoardEntity board = helper.getBlockEntity(MIDDLE, RankingBoardEntity.class);
        RankingSettings large = settings(RankingSettings.Size.LARGE);
        board.apply(large);
        helper.startSequence().thenIdle(15).thenExecute(() -> {
            helper.assertTrue(board.sheet().state() == RankingSheet.State.NOT_SET_UP, "a faction is missing");
            helper.assertBlockPresent(Blocks.GOLD_BLOCK, MIDDLE.east());
            for (BlockPos pos : List.of(MIDDLE.above(), MIDDLE.below(), MIDDLE.west(), MIDDLE.west().above(), MIDDLE.east().below())) {
                helper.assertBlockPresent(StoryBlocks.BOARD_PART.get(), pos);
            }
            helper.setBlock(MIDDLE, StoryBlocks.RANKING_BOARD.get().defaultBlockState()
                    .setValue(BoardBlock.FACING, Direction.EAST).setValue(BoardBlock.STANDING, false));
        }).thenIdle(3).thenExecute(() -> {
            helper.assertBlockNotPresent(StoryBlocks.BOARD_PART.get(), MIDDLE.west());
            helper.assertBlockPresent(StoryBlocks.BOARD_PART.get(), MIDDLE.north());
            RankingBoardEntity turned = helper.getBlockEntity(MIDDLE, RankingBoardEntity.class);
            turned.apply(settings(RankingSettings.Size.SMALL));
        }).thenIdle(3).thenExecute(() -> {
            helper.assertBlockNotPresent(StoryBlocks.BOARD_PART.get(), MIDDLE.north());
            RankingBoardEntity turned = helper.getBlockEntity(MIDDLE, RankingBoardEntity.class);
            turned.apply(large);
        }).thenIdle(3).thenExecute(() -> {
            helper.assertBlockPresent(StoryBlocks.BOARD_PART.get(), MIDDLE.north());
            helper.setBlock(MIDDLE, Blocks.AIR);
            helper.assertBlockNotPresent(StoryBlocks.BOARD_PART.get(), MIDDLE.north());
            helper.assertBlockNotPresent(StoryBlocks.BOARD_PART.get(), MIDDLE.above());
        }).thenSucceed();
    }

    // ---- fixtures ----

    static RankingSettings settings(RankingSettings.Size size) {
        RankingSettings settings = new RankingSettings();
        settings.setBy(RankingBy.FACTION);
        settings.setSize(size);
        return settings;
    }

    private static List<String> names(StoryNpcs mod, MinecraftServer server, Question question) {
        return mod.getRankings().ask(server, question).places().stream().map(Ranking.Place::name).toList();
    }

    static ServerPlayer player(GameTestHelper helper, String name) { return player(helper, name, UUID.randomUUID()); }

    /** Joins like a real player, with everything that is saved about them. */
    static ServerPlayer player(GameTestHelper helper, String name, UUID id) {
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, name), false);
        var server = helper.getLevel().getServer();
        // The game reads what is saved about a player before it lets them in.
        var saved = server.getPlayerList().loadPlayerData(new NameAndId(cookie.gameProfile()))
                .map(tag -> TagValueInput.create(ProblemReporter.DISCARDING, server.registryAccess(), tag));
        ServerLevel level = saved.flatMap(input -> input.read(ServerPlayer.SavedPosition.MAP_CODEC))
                .flatMap(ServerPlayer.SavedPosition::dimension).map(server::getLevel).orElse(helper.getLevel());
        ServerPlayer player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        saved.ifPresent(player::load);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }
}

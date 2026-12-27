package com.storynpcs.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.check.CheckBonus;
import com.storynpcs.domain.check.CheckShow;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.network.ClientboundCheckRollPayload;
import com.storynpcs.network.ClientboundDialogueOpenPayload;
import com.storynpcs.service.CheckRoll;
import com.storynpcs.service.CheckTag;
import com.storynpcs.service.DialogueView;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Skill checks with real numbers of players, real commands and the way to the client. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public class CheckGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    /** What the client is told is what the server knows; this needs the texts of the running game. */
    @GameTest(template = TEMPLATE)
    public static void checksReachTheClient(GameTestHelper helper) {
        var parts = List.of(new CheckTag.Part(Component.translatable("some.skill"), 3), new CheckTag.Part(Component.literal("Wanted"), -2));
        for (CheckTag.State state : CheckTag.State.values()) {
            var tags = List.of(Optional.<CheckTag>empty(), Optional.of(new CheckTag(Component.literal("Charm"), 0x12AB34,
                    Component.literal("Words"), state, "2d6", CheckTag.HIDDEN, -4, 65, parts, 1200)));
            var sent = new ClientboundDialogueOpenPayload("a:b", "start", "Halt!", "", List.of("Yes", "No"), false, "Guard",
                    List.of("", ""), UUID.randomUUID(), List.of(UUID.randomUUID().toString(), UUID.randomUUID().toString()), tags);
            var buffer = Unpooled.buffer();
            ClientboundDialogueOpenPayload.STREAM_CODEC.encode(buffer, sent);
            helper.assertTrue(ClientboundDialogueOpenPayload.STREAM_CODEC.decode(buffer).equals(sent), "the answers with " + state);
            helper.assertFalse(buffer.isReadable(), "nothing is left over");
        }
        var roll = new ClientboundCheckRollPayload(new CheckRoll(Component.literal("Charm"), 0xFFFFFF, 6, List.of(6, 1), 1, parts,
                12, false, true));
        var buffer = Unpooled.buffer();
        ClientboundCheckRollPayload.STREAM_CODEC.encode(buffer, roll);
        helper.assertTrue(ClientboundCheckRollPayload.STREAM_CODEC.decode(buffer).equals(roll), "the roll");
        helper.succeed();
    }

    /** From nothing to a conversation with a check, without the editor. */
    @GameTest(template = TEMPLATE)
    public static void everythingWorksWithCommands(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId talkId = NamespacedId.of("storynpcs:check_gate");
        NamespacedId checkId = NamespacedId.of("storynpcs:test_charm");
        mod.getRegistry().removeCheck(checkId);
        DialogueGraph talk = new DialogueGraph(talkId, "Gate", "start");
        DialogueNode start = new DialogueNode("start", "Halt!");
        start.addOption(new DialogueEdge("Let me in.", "open"));
        start.addOption(new DialogueEdge("Goodbye.", "refused"));
        talk.addNode(start);
        talk.addNode(new DialogueNode("open", "Come in."));
        talk.addNode(new DialogueNode("refused", "No."));
        helper.assertFalse(mod.getApplicationService().saveDialogue(talkId, talk).hasErrors(), "the conversation is fine");
        ServerPlayer player = player(helper, "CheckTester");
        try {
            run(helper, 1, "check create Test charm");
            run(helper, 1, "check add " + checkId + " bonuses 1 per 5 player_level most 4");
            run(helper, 1, "check set " + checkId + " dice none");
            run(helper, 0, "check set " + checkId + " dice 1d1");
            run(helper, 0, "check answer " + talkId + " start 1 needs " + checkId + " 3 nowhere");
            run(helper, 0, "check answer " + talkId + " start 3 needs " + checkId + " 3 refused");
            run(helper, 1, "check answer " + talkId + " start 1 needs " + checkId + " 3 refused");
            run(helper, 1, "check info " + checkId);

            var service = mod.getApplicationService();
            player.setExperienceLevels(14);
            DialogueView view = service.startDialogue(player.getUUID(), talkId);
            helper.assertTrue(view.optionChecks().getFirst().orElseThrow().chance() == 0, "+2 is not enough");
            helper.assertTrue(service.chooseDialogueOption(player.getUUID(), 0).nodeId().equals("refused"), "it fails");
            player.setExperienceLevels(100);
            view = service.startDialogue(player.getUUID(), talkId);
            helper.assertTrue(view.optionChecks().getFirst().orElseThrow().state() == CheckTag.State.WAITING, "not again so soon");
            run(helper, 1, "check forget CheckTester " + talkId);
            run(helper, 0, "check forget CheckTester " + talkId);
            service.startDialogue(player.getUUID(), talkId);
            helper.assertTrue(service.chooseDialogueOption(player.getUUID(), 0).nodeId().equals("open"), "+4 is enough");

            run(helper, 1, "check roll CheckTester " + checkId + " 4");
            run(helper, 0, "check roll CheckTester " + checkId + " 5");
            run(helper, 1, "check answer " + talkId + " start 1 off");
            helper.assertTrue(mod.getRegistry().getDialogue(talkId).orElseThrow().getNode("start").orElseThrow().getOptions()
                    .getFirst().getCheck() == null, "the answer is free again");
        } finally {
            run(helper, 1, "check delete " + checkId);
            mod.getApplicationService().deleteDialogue(talkId);
            leave(player);
        }
        helper.succeed();
    }

    /** Everybody may look at what they are good at, unless the server keeps it to itself. */
    @GameTest(template = TEMPLATE)
    public static void playersSeeTheirOwnSkills(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        SkillCheck check = new SkillCheck(NamespacedId.of("storynpcs:test_lore"), "Lore");
        CheckBonus bonus = new CheckBonus("", 1);
        bonus.setFrom(DialogueCondition.Type.PLAYER_LEVEL);
        bonus.setPer(10);
        check.setBonuses(List.of(bonus));
        mod.getRegistry().registerCheck(check);
        ServerPlayer player = player(helper, "CheckReader");
        player.setExperienceLevels(30);
        try {
            int seen = helper.getLevel().getServer().getCommands().getDispatcher().execute("storynpcs check", player.createCommandSourceStack());
            helper.assertTrue(seen == mod.getRegistry().getAllChecks().size(), "all of them");
            ServerSettings.CHECKS_SHOW.set(CheckShow.NOTHING);
            helper.assertTrue(helper.getLevel().getServer().getCommands().getDispatcher()
                    .execute("storynpcs check", player.createCommandSourceStack()) == 0, "kept secret");
            try {
                helper.getLevel().getServer().getCommands().getDispatcher().execute("storynpcs check list", player.createCommandSourceStack());
                helper.fail("only for those who may change them");
            } catch (CommandSyntaxException expected) {
                // as for every command that a player may not use
            }
        } catch (CommandSyntaxException wrong) {
            helper.fail(wrong.getMessage());
        } finally {
            ServerSettings.CHECKS_SHOW.set(CheckShow.CHANCE);
            mod.getRegistry().removeCheck(check.getId());
            leave(player);
        }
        helper.succeed();
    }

    private static void run(GameTestHelper helper, int result, String command) {
        var server = helper.getLevel().getServer();
        int got;
        try {
            got = server.getCommands().getDispatcher().execute("storynpcs " + command, server.createCommandSourceStack());
        } catch (CommandSyntaxException wrong) {
            throw new IllegalStateException(command + ": " + wrong.getMessage());
        }
        helper.assertTrue(got == result, command + " gives " + got);
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        var server = helper.getLevel().getServer();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void leave(ServerPlayer player) { player.getServer().getPlayerList().remove(player); }
}

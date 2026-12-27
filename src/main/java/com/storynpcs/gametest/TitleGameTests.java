package com.storynpcs.gametest;

import com.mojang.authlib.GameProfile;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.title.Title;
import net.minecraft.ChatFormatting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Titles that players earn, and where others see them. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public class TitleGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    @GameTest(template = TEMPLATE)
    public static void aTitleStandsBesideTheNameAndItsTeam(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        Title title = title(mod, "beside", "Wolfslayer");
        ServerPlayer player = player(helper, "TitleWearer");
        var scoreboard = helper.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("title_test");
        team.setPlayerPrefix(Component.literal("[Admin] "));
        team.setColor(ChatFormatting.RED);
        scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
        String plain = "[Admin] TitleWearer";
        ServerSettings.TITLES_IN_CHAT.set(true);
        try {
            mod.getApplicationService().earnTitle(player.getUUID(), title.getId());
            helper.assertTrue(player.getDisplayName().getString().equals(plain), "earned is not worn");
            mod.getApplicationService().wearTitle(player.getUUID(), title.getId());
            helper.assertTrue(player.getDisplayName().getString().equals(plain + " [Wolfslayer]"),
                    "in the chat: " + player.getDisplayName().getString());
            player.refreshTabListName();
            helper.assertTrue(player.getTabListDisplayName().getString().equals(plain + " [Wolfslayer]"),
                    "in the list: " + player.getTabListDisplayName().getString());
            helper.assertTrue(player.getScoreboardName().equals("TitleWearer"), "the name itself never changes");

            mod.getPlayerTitles().refresh(player);
            helper.assertTrue(player.getSuffixes().size() == 1, "it is added once");
            ServerSettings.TITLES_IN_CHAT.set(false);
            mod.getPlayerTitles().refresh(player);
            helper.assertTrue(player.getDisplayName().getString().equals(plain), "the setting takes it out of the chat");
            mod.getApplicationService().wearTitle(player.getUUID(), null);
            helper.assertTrue(player.getTabListDisplayName() == null, "and the list is as before");
        } finally {
            ServerSettings.TITLES_IN_CHAT.set(false);
            scoreboard.removePlayerTeam(team);
        }
        finish(helper, title, player);
    }

    @GameTest(template = TEMPLATE)
    public static void aTitleIsEarnedByItsConditions(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        Title crown = title(mod, "crown", "Bearer of the Crown");
        crown.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.HAS_ITEM, "minecraft:golden_helmet", ">=", "1")));
        crown.setKeep(false);
        ServerPlayer player = player(helper, "TitleBearer");
        var earned = mod.getProgressionRepository().getOrCreate(player.getUUID()).getEarnedTitles();
        mod.getPlayerTitles().checkConditions(player);
        helper.assertFalse(earned.contains(crown.getId()), "not without the crown");
        player.getInventory().add(new ItemStack(Items.GOLDEN_HELMET));
        mod.getPlayerTitles().checkConditions(player);
        helper.assertTrue(earned.contains(crown.getId()), "with the crown");
        mod.getApplicationService().wearTitle(player.getUUID(), crown.getId());
        player.getInventory().clearContent();
        mod.getPlayerTitles().checkConditions(player);
        helper.assertFalse(earned.contains(crown.getId()), "gone with the crown");
        helper.assertTrue(mod.getPlayerTitles().wornBy(player).isEmpty(), "and no longer worn");

        crown.setKeep(true);
        player.getInventory().add(new ItemStack(Items.GOLDEN_HELMET));
        mod.getPlayerTitles().checkConditions(player);
        player.getInventory().clearContent();
        mod.getPlayerTitles().checkConditions(player);
        helper.assertTrue(earned.contains(crown.getId()), "one that is for good stays");
        finish(helper, crown, player);
    }

    @GameTest(template = TEMPLATE)
    public static void theJournalKeepsSecrets(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        Title secret = title(mod, "secret", "Night Walker");
        secret.setHidden(true);
        ServerPlayer player = player(helper, "TitleReader");
        helper.assertTrue(mod.getPlayerTitles().rowsFor(player).stream()
                .noneMatch(row -> row.titleId().equals(secret.getId().toString())), "nobody is told");
        mod.getApplicationService().earnTitle(player.getUUID(), secret.getId());
        helper.assertTrue(mod.getPlayerTitles().rowsFor(player).getFirst().titleId().equals(secret.getId().toString()),
                "until it is earned");
        finish(helper, secret, player);
    }

    // ---- fixtures ----

    private static Title title(StoryNpcs mod, String id, String name) {
        Title title = new Title(NamespacedId.of("storynpcs:test/title_" + id), name);
        mod.getRegistry().registerTitle(title);
        return title;
    }

    private static void finish(GameTestHelper helper, Title title, ServerPlayer player) {
        StoryNpcsAccess.mod(helper.getLevel()).getRegistry().removeTitle(title.getId());
        player.getServer().getPlayerList().remove(player);
        helper.succeed();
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
}

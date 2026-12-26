package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcInventory.LootFor;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.panel.PlayerPanels.PartyRowKind;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.entity.OwnedLoot;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.party.PartyHudState.Reach;
import com.storynpcs.service.QuestProgressionMutationRequest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Several players in one party: what counts for whom, and whose loot it is. */
@GameTestHolder(StoryNpcs.MOD_ID)
@PrefixGameTestTemplate(false)
public class PartyGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aKillCountsForMembersNearby(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId quest = quest(helper, mod, "kill",
                new QuestObjective("kill", QuestObjective.Type.KILL_ENTITY, "minecraft:husk", 1));
        ServerPlayer hero = player(helper, "Hero");
        ServerPlayer friend = player(helper, "Friend");
        ServerPlayer farAway = player(helper, "FarAway");
        ServerPlayer stranger = player(helper, "Stranger");
        party(helper, mod, hero, friend, farAway);
        farAway.setNoGravity(true);
        farAway.moveTo(hero.getX() + 200, hero.getY(), hero.getZ());
        for (ServerPlayer player : List.of(hero, friend, farAway, stranger)) start(helper, mod, player, quest);

        var frames = mod.getPartyFrames().membersFor(hero);
        helper.assertTrue(frames.size() == 2, "the screen shows the two others, got " + frames);
        for (var frame : frames) {
            helper.assertTrue(frame.reach() == (frame.name().equals("FarAway") ? Reach.FAR : Reach.NEAR),
                    frame.name() + " is " + frame.reach());
            helper.assertTrue(frame.step().isPresent() && frame.step().get().current() == 0,
                    "with the step of the quest they share");
        }
        var husk = helper.spawn(EntityType.HUSK, new BlockPos(1, 1, 1));
        husk.hurt(hero.damageSources().playerAttack(hero), Float.MAX_VALUE);
        helper.assertTrue(completed(mod, hero, quest), "who did it");
        helper.assertTrue(completed(mod, friend, quest), "a member nearby");
        helper.assertFalse(completed(mod, farAway, quest), "a member far away gets nothing");
        helper.assertFalse(completed(mod, stranger, quest), "nor does somebody who is not in the party");
        leave(hero, friend, farAway, stranger);
        helper.succeed();
    }

    /** A talk counts for both, but nobody pays with the wheat of somebody else. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aTalkCountsForMembersButTakesNothingFromThem(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "elder", LootFor.ANYONE);
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        NamespacedId talk = quest(helper, mod, "talk",
                new QuestObjective("talk", QuestObjective.Type.TALK_TO_NPC, npc.getDefinitionId(), 1));
        QuestObjective wheat = new QuestObjective("wheat", QuestObjective.Type.COLLECT_ITEM, "minecraft:wheat", 3);
        wheat.setConsume(true);
        NamespacedId delivery = quest(helper, mod, "delivery", wheat,
                new QuestObjective("report", QuestObjective.Type.TALK_TO_NPC, npc.getDefinitionId(), 1));
        ServerPlayer hero = player(helper, "Speaker");
        ServerPlayer friend = player(helper, "Listener");
        party(helper, mod, hero, friend);
        for (ServerPlayer player : List.of(hero, friend)) {
            start(helper, mod, player, talk);
            start(helper, mod, player, delivery);
            player.getInventory().add(new ItemStack(Items.WHEAT, 3));
        }
        npc.interact(hero, InteractionHand.MAIN_HAND);
        helper.assertTrue(completed(mod, hero, talk) && completed(mod, friend, talk), "both heard the elder");
        helper.assertTrue(completed(mod, hero, delivery), "the speaker handed over the wheat");
        helper.assertFalse(completed(mod, friend, delivery), "the listener has to hand over their own");
        helper.assertTrue(friend.getInventory().countItem(Items.WHEAT) == 3, "and keeps it until then");
        leave(hero, friend);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void aPlaceFoundByOneIsFoundByAllNearby(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        BlockPos spot = helper.absolutePos(new BlockPos(1, 1, 1));
        NamespacedId quest = quest(helper, mod, "visit", new QuestObjective("spot",
                QuestObjective.Type.VISIT_LOCATION, spot.getX() + "," + spot.getY() + "," + spot.getZ() + ",4", 1));
        ServerPlayer scout = player(helper, "Scout");
        ServerPlayer friend = player(helper, "Follower");
        party(helper, mod, scout, friend);
        friend.setNoGravity(true);
        friend.moveTo(spot.getX() + 30, spot.getY(), spot.getZ());
        start(helper, mod, scout, quest);
        start(helper, mod, friend, quest);
        helper.succeedWhen(() -> {
            helper.assertTrue(completed(mod, scout, quest) && completed(mod, friend, quest), "both found the place");
            leave(scout, friend);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "party_loot")
    public static void lootOfThePartyIsRolledForEachMember(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "party_boss", LootFor.PARTY);
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        ServerPlayer hero = player(helper, "Hero");
        ServerPlayer friend = player(helper, "Friend");
        ServerPlayer rival = player(helper, "Rival");
        party(helper, mod, hero, friend);
        npc.hurt(rival.damageSources().playerAttack(rival), 1);
        npc.hurt(hero.damageSources().playerAttack(hero), Float.MAX_VALUE);
        List<OwnedLoot> loot = loot(npc);
        assertOwners(helper, loot, hero, friend);
        OwnedLoot heros = loot.stream().filter(item -> isFor(item, hero)).findFirst().orElseThrow();
        heros.setPickUpDelay(0);
        for (ServerPlayer other : List.of(friend, rival)) {
            heros.playerTouch(other);
            helper.assertTrue(heros.isAlive() && other.getInventory().countItem(Items.GOLD_NUGGET) == 0,
                    "nobody else can pick it up");
            helper.assertFalse(heros.broadcastToPlayer(other), "or see it");
        }
        heros.playerTouch(hero);
        helper.assertTrue(hero.getInventory().countItem(Items.GOLD_NUGGET) == 2, "its owner can");
        leave(hero, friend, rival);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "party_loot")
    public static void everyoneWhoFoughtOrHealedIsRewarded(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "world_boss", LootFor.FIGHTERS);
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        NamespacedId quest = quest(helper, mod, "world_boss",
                new QuestObjective("kill", QuestObjective.Type.KILL_ENTITY, npc.getDefinitionId(), 1));
        ServerPlayer first = player(helper, "First");
        ServerPlayer last = player(helper, "Last");
        ServerPlayer healer = player(helper, "Healer");
        ServerPlayer watcher = player(helper, "Watcher");
        for (ServerPlayer player : List.of(first, last, healer, watcher)) start(helper, mod, player, quest);
        npc.hurt(first.damageSources().playerAttack(first), 1);
        first.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100), healer);
        npc.invulnerableTime = 0;
        npc.hurt(last.damageSources().playerAttack(last), Float.MAX_VALUE);
        assertOwners(helper, loot(npc), first, last, healer);
        for (ServerPlayer player : List.of(first, last, healer)) {
            helper.assertTrue(completed(mod, player, quest), player.getScoreboardName() + " gets the kill");
        }
        helper.assertFalse(completed(mod, watcher, quest), "watching is not fighting");
        leave(first, last, healer, watcher);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "party_loot")
    public static void theLastHitTakesItAll(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "duelist", LootFor.LAST_HIT);
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        ServerPlayer hero = player(helper, "Hero");
        ServerPlayer friend = player(helper, "Friend");
        party(helper, mod, hero, friend);
        npc.hurt(friend.damageSources().playerAttack(friend), 1);
        npc.invulnerableTime = 0;
        npc.hurt(hero.damageSources().playerAttack(hero), Float.MAX_VALUE);
        assertOwners(helper, loot(npc), hero);
        leave(hero, friend);
        helper.succeed();
    }

    /** Owners set the rule for all NPCs that have none, and can turn parties off. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "party_settings")
    public static void serverSettingsDecideForTheRest(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "follower_of_rules", LootFor.DEFAULT);
        StoryNpcEntity own = npc(helper, "own_rule", LootFor.ANYONE);
        StoryNpcs mod = StoryNpcsAccess.mod(npc);
        ServerPlayer hero = player(helper, "Hero");
        ServerPlayer friend = player(helper, "Friend");
        party(helper, mod, hero, friend);
        try {
            set(helper, mod, "loot.default.rule", "2");
            npc.hurt(hero.damageSources().playerAttack(hero), Float.MAX_VALUE);
            assertOwners(helper, loot(npc), hero, friend);
            own.hurt(hero.damageSources().playerAttack(hero), Float.MAX_VALUE);
            helper.assertTrue(loot(npc).size() == 2, "the NPC's own rule comes first");
            set(helper, mod, "party.enabled", "0");
            helper.assertTrue(mod.getParties().of(hero).isEmpty(), "no parties while they are off");
            helper.assertFalse(mod.getPartyActions().invite(hero, friend), "nor new ones");
        } finally {
            set(helper, mod, "loot.default.rule", "0");
            set(helper, mod, "party.enabled", "1");
        }
        helper.assertTrue(mod.getParties().of(hero).isPresent(), "turned on again, the party is still there");
        leave(hero, friend);
        helper.succeed();
    }

    private static void set(GameTestHelper helper, StoryNpcs mod, String key, String value) {
        var result = mod.getApplicationService().mutateRuntimeTunables(new com.storynpcs.service.MutationRequest(
                "config.mutate", "command", "config.mutate", NamespacedId.of("storynpcs:config"),
                mod.getRuntimeTunables().revision(), UUID.randomUUID(), 2), java.util.Map.of(key, value));
        helper.assertTrue(result.applied(), key + " should be set: " + result.formatReport(3));
    }

    /** An NPC from before 1.6 keeps dropping for whoever is first. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100, batch = "party_loot")
    public static void withoutASettingAnyoneCanTakeTheDrops(GameTestHelper helper) {
        StoryNpcEntity npc = npc(helper, "bandit", LootFor.DEFAULT);
        ServerPlayer hero = player(helper, "Hero");
        npc.hurt(hero.damageSources().playerAttack(hero), Float.MAX_VALUE);
        var items = npc.level().getEntitiesOfClass(ItemEntity.class, npc.getBoundingBox().inflate(3));
        helper.assertTrue(items.size() == 1 && !(items.getFirst() instanceof OwnedLoot), "one drop for all: " + items);
        leave(hero);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void partiesAreMadeLedAndLeft(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        var actions = mod.getPartyActions();
        var parties = mod.getParties();
        ServerPlayer a = player(helper, "Anna");
        ServerPlayer b = player(helper, "Ben");
        ServerPlayer c = player(helper, "Cleo");
        helper.assertFalse(actions.invite(a, a), "nobody invites themselves");
        helper.assertFalse(actions.accept(b, a.getUUID()), "no invitation, no party");
        helper.assertTrue(actions.invite(a, b), "Anna invites Ben");
        helper.assertFalse(actions.invite(a, b), "but not twice in a moment");
        helper.assertTrue(parties.of(a).isEmpty(), "an invitation alone is no party");
        helper.assertTrue(mod.getPartyWindow().viewFor(b, null).rows().stream()
                .anyMatch(row -> row.kind() == PartyRowKind.INVITES_YOU && row.name().equals("Anna")),
                "Ben sees the invitation");
        helper.assertTrue(actions.accept(b, a.getUUID()), "Ben joins");
        helper.assertTrue(parties.of(a).orElseThrow().members().size() == 2, "two in the party");

        helper.assertFalse(actions.invite(b, c), "only the leader invites");
        helper.assertTrue(actions.invite(a, c) && actions.decline(c, a.getUUID()), "Cleo declines");
        helper.assertFalse(actions.accept(c, a.getUUID()), "a declined invitation is gone");
        helper.assertFalse(actions.remove(b, a.getUUID()), "a member cannot remove the leader");
        helper.assertTrue(actions.makeLeader(a, b.getUUID()), "Anna hands over");
        helper.assertTrue(actions.invite(b, c) && actions.accept(c, b.getUUID()), "now Ben invites");
        helper.assertTrue(actions.remove(b, a.getUUID()) && parties.of(a).isEmpty(), "and removes Anna");

        // The leader is away: the others are not stuck.
        leave(b);
        helper.assertTrue(actions.invite(c, a), "Cleo takes over while Ben is away");
        helper.assertTrue(actions.leave(c), "Cleo leaves");
        leave(a, c);
        helper.succeed();
    }

    // ---- fixtures ----

    private static void party(GameTestHelper helper, StoryNpcs mod, ServerPlayer leader, ServerPlayer... others) {
        for (ServerPlayer other : others) {
            helper.assertTrue(mod.getPartyActions().invite(leader, other)
                    && mod.getPartyActions().accept(other, leader.getUUID()), other.getScoreboardName() + " should join");
        }
    }

    private static StoryNpcEntity npc(GameTestHelper helper, String name, LootFor lootFor) {
        NamespacedId id = NamespacedId.of("storynpcs:test/party_" + name);
        NpcDefinition definition = new NpcDefinition(id, name);
        var inventory = new NpcInventory();
        inventory.setDrops(List.of(new NpcInventory.DropEntry(
                NpcItemStack.of(NamespacedId.of("minecraft:gold_nugget"), 2, ""), 100)));
        inventory.setLootFor(lootFor);
        definition.setInventory(inventory);
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), new BlockPos(1, 1, 1));
        var service = StoryNpcsAccess.mod(npc).getApplicationService();
        service.deleteNpc(id);
        service.createNpc(definition);
        npc.setDefinitionId(id.toString());
        return npc;
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), name), false);
        var server = helper.getLevel().getServer();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(),
                cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        return player;
    }

    private static void leave(ServerPlayer... players) {
        for (ServerPlayer player : players) player.getServer().getPlayerList().remove(player);
    }

    private static List<OwnedLoot> loot(StoryNpcEntity npc) {
        return npc.level().getEntitiesOfClass(OwnedLoot.class, npc.getBoundingBox().inflate(3));
    }

    private static boolean isFor(OwnedLoot loot, ServerPlayer player) {
        return loot.broadcastToPlayer(player);
    }

    private static void assertOwners(GameTestHelper helper, List<OwnedLoot> loot, ServerPlayer... owners) {
        helper.assertTrue(loot.size() == owners.length, "one drop per player, got " + loot);
        for (ServerPlayer owner : owners) {
            helper.assertTrue(loot.stream().filter(item -> isFor(item, owner)).count() == 1,
                    "one drop for " + owner.getScoreboardName());
        }
    }

    private static NamespacedId quest(GameTestHelper helper, StoryNpcs mod, String name, QuestObjective... objectives) {
        NamespacedId id = NamespacedId.of("storynpcs:test/party_" + name);
        Quest quest = new Quest(id, name);
        quest.setObjectives(List.of(objectives));
        var saved = mod.getApplicationService().saveQuest(quest);
        helper.assertFalse(saved.hasErrors(), "quest should save: " + saved.getErrors());
        return id;
    }

    private static void start(GameTestHelper helper, StoryNpcs mod, ServerPlayer player, NamespacedId quest) {
        var service = mod.getApplicationService();
        UUID id = player.getUUID();
        var result = service.mutateQuestProgression(QuestProgressionMutationRequest.start("system", null, id,
                quest, service.currentQuestProgressionRevision(id), UUID.randomUUID()));
        helper.assertTrue(result.applied(), "quest should start: " + result.diagnostics().getErrors());
    }

    private static boolean completed(StoryNpcs mod, ServerPlayer player, NamespacedId quest) {
        return mod.getProgressionRepository().getOrCreate(player.getUUID()).getQuests().get(quest).getStatus()
                == QuestProgressState.Status.COMPLETED;
    }
}

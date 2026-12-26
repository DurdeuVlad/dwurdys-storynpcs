package com.storynpcs.gametest;

import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.util.ProblemReporter;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.LocationBlockEntity;
import com.storynpcs.block.StoryBlocks;
import com.storynpcs.domain.block.LocationSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.quest.QuestGuide;
import com.storynpcs.runtime.quest.RememberedPlaces;
import com.storynpcs.runtime.quest.Whereabouts;
import com.storynpcs.service.QuestProgressionMutationRequest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** The arrow of the quest tracker leads to where things really are, and the journal knows what is open. */
public final class QuestGuideGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";
    /** Nothing ever loads this far out. */
    private static final BlockPos FAR = new BlockPos(1_000_008, 70, 1_000_008);

    private QuestGuideGameTests() {}

    @GameTest(template = TEMPLATE)
    public static void offeredQuestLeadsToItsGiverAndThenToTheEnemy(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        String enemyId = "storynpcs:test/guide_enemy";
        define(mod, enemyId, npc -> { });
        NamespacedId quest = quest(helper, mod, "hunt", false,
                new QuestObjective("kill", QuestObjective.Type.KILL_ENTITY, enemyId, 1),
                new QuestObjective("back", QuestObjective.Type.TALK_TO_NPC, "storynpcs:test/guide_giver", 1));
        StoryNpcEntity giver = giver(helper, mod, "giver", quest, new BlockPos(1, 1, 1));
        RememberedPlaces places = RememberedPlaces.of(helper.getLevel().getServer());
        UUID enemy = UUID.randomUUID();
        places.remember(enemy, new RememberedPlaces.NpcPlace(enemyId, dimension(helper), FAR));
        ServerPlayer player = player(helper);
        QuestGuide guide = guide(mod);

        var offer = guide.offers(player).stream().filter(o -> o.quest().getId().equals(quest)).findFirst();
        helper.assertTrue(offer.isPresent(), "a quest that its giver offers is open");
        helper.assertTrue(isAt(offer.get().spot(), giver.blockPosition()), "it leads to the giver");
        helper.assertTrue(guide.follow(player, QuestGuide.QUEST + quest), "it can be followed");
        helper.assertTrue(guide.destination(player).isPresent(), "the tracker shows where to start it");

        start(helper, mod, player, quest);
        helper.assertTrue(guide.offers(player).stream().noneMatch(o -> o.quest().getId().equals(quest)),
                "a running quest is not offered");
        helper.assertTrue(guide.destination(player).isEmpty(), "a running quest leads to its own steps");
        var step = mod.getQuestWorldTracker().nextSpot(player, quest);
        helper.assertTrue(step.filter(s -> isAt(s, FAR)).isPresent(),
                "the enemy is far away in a chunk that is not loaded, got " + step);

        places.forget(enemy);
        leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void secretQuestsAreNotGivenAway(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId quest = quest(helper, mod, "secret", true,
                new QuestObjective("a", QuestObjective.Type.CUSTOM, "a", 1));
        giver(helper, mod, "whisperer", quest, new BlockPos(1, 1, 1));
        ServerPlayer player = player(helper);
        QuestGuide guide = guide(mod);
        helper.assertTrue(guide.offers(player).stream().noneMatch(o -> o.quest().getId().equals(quest)),
                "a secret quest is not in the journal");
        helper.assertFalse(guide.follow(player, QuestGuide.QUEST + quest), "and nobody can ask for the way");
        leave(player);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void anNpcThatIsGoneIsForgotten(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        String id = "storynpcs:test/guide_ghost";
        define(mod, id, npc -> { });
        var server = helper.getLevel().getServer();
        RememberedPlaces places = RememberedPlaces.of(server);
        UUID ghost = UUID.randomUUID();
        // The chunk is loaded and the NPC is not in it, as after an edit from outside the game.
        places.remember(ghost, new RememberedPlaces.NpcPlace(id, dimension(helper),
                helper.absolutePos(new BlockPos(1, 1, 1))));
        Whereabouts whereabouts = guide(mod).whereabouts();
        helper.succeedWhen(() -> {
            whereabouts.forgetLastLook();
            helper.assertTrue(whereabouts.npcs(server).getOrDefault(id, List.of()).isEmpty(), "nobody is there");
            helper.assertFalse(places.npcs().containsKey(ghost), "and it is not looked for again");
        });
    }

    @GameTest(template = TEMPLATE)
    public static void anNpcOutOfSightIsRememberedAndARemovedOneIsNot(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        var places = RememberedPlaces.of(helper.getLevel().getServer());
        String id = "storynpcs:test/guide_unloaded";
        define(mod, id, npc -> { });
        StoryNpcEntity away = spawn(helper, id, new BlockPos(1, 1, 1));
        StoryNpcEntity removed = spawn(helper, id, new BlockPos(2, 1, 1));
        away.setRemoved(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
        removed.discard();
        // At once: this chunk stays loaded, so the next look around finds that the NPC is not in it.
        var place = places.npcs().get(away.getUUID());
        helper.assertTrue(place != null && place.pos().equals(away.blockPosition()), "remembered, got " + place);
        helper.assertFalse(places.npcs().containsKey(removed.getUUID()), "a removed NPC is not");
        places.forget(away.getUUID());
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void questLocationBlocksAreFoundByName(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, StoryBlocks.QUEST_LOCATION.get());
        LocationSettings settings = new LocationSettings();
        settings.setName("Guide Test Mine");
        helper.getBlockEntity(pos, LocationBlockEntity.class).apply(settings);
        ServerPlayer player = player(helper);
        QuestObjective visit = new QuestObjective("v", QuestObjective.Type.VISIT_LOCATION, "place:guide test mine", 1);
        var spot = guide(mod).spotOf(player, visit);
        helper.assertTrue(spot.filter(s -> isAt(s, helper.absolutePos(pos))).isPresent(), "found, got " + spot);
        visit.setGuide("none");
        helper.assertTrue(guide(mod).spotOf(player, visit).isEmpty(), "the author turned the arrow off");
        visit.setGuide("5,6,7");
        helper.assertTrue(guide(mod).spotOf(player, visit).filter(s -> s.y() == 6).isPresent(), "or sent it elsewhere");
        visit.setGuide("");
        var tag = helper.getBlockEntity(pos, LocationBlockEntity.class).saveWithoutMetadata(helper.getLevel().registryAccess());
        tag.putString("Settings", tag.getStringOr("Settings", "").replace("Guide Test Mine", "Guide Test Cave"));
        helper.getBlockEntity(pos, LocationBlockEntity.class).loadWithComponents(TagValueInput.create(
                ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag));
        visit.setTarget("place:Guide Test Cave");
        helper.assertTrue(guide(mod).spotOf(player, visit).isPresent(), "a name that a command gave it counts too");
        helper.destroyBlock(pos);
        helper.assertTrue(guide(mod).spotOf(player, visit).isEmpty(), "a broken block is no place");
        leave(player);
        helper.succeed();
    }

    // ---- helpers ----

    private static QuestGuide guide(StoryNpcs mod) {
        QuestGuide guide = mod.getQuestWorldTracker().guide();
        guide.whereabouts().forgetLastLook();
        return guide;
    }

    private static String dimension(GameTestHelper helper) { return Whereabouts.dimension(helper.getLevel()); }

    private static boolean isAt(GuideSpot spot, BlockPos pos) {
        return Math.abs(spot.x() - pos.getX() - 0.5) < 1 && Math.abs(spot.z() - pos.getZ() - 0.5) < 1;
    }

    private static void define(StoryNpcs mod, String id, Consumer<NpcDefinition> setup) {
        NpcDefinition definition = new NpcDefinition(NamespacedId.of(id), id.substring(id.lastIndexOf('/') + 1));
        setup.accept(definition);
        mod.getApplicationService().deleteNpc(definition.getId()); // the test world is kept between runs
        mod.getApplicationService().createNpc(definition);
    }

    private static StoryNpcEntity spawn(GameTestHelper helper, String id, BlockPos pos) {
        StoryNpcEntity npc = helper.spawn(StoryNpcRegistry.STORY_NPC.get(), pos);
        npc.setDefinitionId(id);
        return npc;
    }

    private static StoryNpcEntity giver(GameTestHelper helper, StoryNpcs mod, String name, NamespacedId quest,
                                        BlockPos pos) {
        var talk = new DialogueGraph(NamespacedId.of("storynpcs:test/guide_talk_" + name), name, "hello");
        var hello = new DialogueNode("hello", "Will you help?");
        var yes = new DialogueEdge("Yes", "thanks");
        yes.setActions(List.of(new DialogueAction(DialogueAction.Type.START_QUEST, quest.toString(), "")));
        hello.getOptions().add(yes);
        talk.addNode(hello);
        talk.addNode(new DialogueNode("thanks", "Thank you"));
        var saved = mod.getApplicationService().saveDialogue(talk.getId(), talk);
        helper.assertFalse(saved.hasErrors(), "the conversation should save: " + saved.getErrors());
        String id = "storynpcs:test/guide_" + name;
        define(mod, id, npc -> npc.setDialogueId(talk.getId()));
        return spawn(helper, id, pos);
    }

    private static NamespacedId quest(GameTestHelper helper, StoryNpcs mod, String name, boolean secret,
                                      QuestObjective... objectives) {
        Quest quest = new Quest(NamespacedId.of("storynpcs:test/guide_" + name), name);
        quest.setSecret(secret);
        quest.setObjectives(List.of(objectives));
        var saved = mod.getApplicationService().saveQuest(quest);
        helper.assertFalse(saved.hasErrors(), "the quest should save: " + saved.getErrors());
        return quest.getId();
    }

    private static void start(GameTestHelper helper, StoryNpcs mod, ServerPlayer player, NamespacedId quest) {
        var service = mod.getApplicationService();
        var result = service.mutateQuestProgression(QuestProgressionMutationRequest.start("system", null,
                player.getUUID(), quest, service.currentQuestProgressionRevision(player.getUUID()), UUID.randomUUID()));
        helper.assertTrue(result.applied(), "the quest should start: " + result.diagnostics().getErrors());
    }

    @SuppressWarnings("removal")
    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.snapTo(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        return player;
    }

    private static void leave(ServerPlayer player) { player.level().getServer().getPlayerList().remove(player); }
}

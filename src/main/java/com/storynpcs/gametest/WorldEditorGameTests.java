package com.storynpcs.gametest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.editor.world.DefinitionForm;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.ClientboundHistoryPayload;
import com.storynpcs.network.ClientboundWorldListPayload;
import com.storynpcs.network.ClientboundWorldResultPayload;
import com.storynpcs.network.ServerboundWorldPayload;
import com.storynpcs.network.ServerboundWorldPayload.Action;
import com.storynpcs.network.WorldEditor;
import com.storynpcs.network.WorldHistory;
import com.storynpcs.runtime.actor.NpcRemote;
import com.storynpcs.runtime.spawner.NpcSpawnerRuntime;
import com.storynpcs.service.MutationRequest;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** The StoryNPCs screen from the server's side: what an operator clicks happens in the world. */
@GameTestHolder("storynpcs")
@PrefixGameTestTemplate(false)
public final class WorldEditorGameTests {

    private static final String TEMPLATE = "gametest/empty_3x3x3";

    private WorldEditorGameTests() {}

    @GameTest(template = TEMPLATE, batch = "world_editor")
    public static void travelPlaceIsMadeChangedAndDeleted(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId id = NamespacedId.of("storynpcs:game_test_mill");
        withOperator(helper, player -> {
            act(player, Action.DELETE, WorldSection.TRAVEL, id.toString(), "", 0);
            var place = new TransportLocation(id, "Game Test Mill", "minecraft:overworld", 5, 70, 5);
            act(player, Action.SAVE, WorldSection.TRAVEL, "", DefinitionForm.write(place), 0);
            var saved = mod.getRegistry().getTransportLocation(id).orElse(null);
            helper.assertTrue(saved != null, "the place gets its id from its name");

            long revision = mod.getApplicationService().currentRevision("transport", id);
            saved = DefinitionForm.read(TransportLocation.class, DefinitionForm.write(saved)).orElseThrow();
            saved.setName("Burnt Mill");
            act(player, Action.SAVE, WorldSection.TRAVEL, id.toString(), DefinitionForm.write(saved), revision);
            Checks.assertValueEqual(helper, mod.getRegistry().getTransportLocation(id).orElseThrow().getName(), "Burnt Mill",
                    "name");
            saved.setName("Too Late");
            helper.assertFalse(act(player, Action.SAVE, WorldSection.TRAVEL, id.toString(),
                    DefinitionForm.write(saved), revision), "the operator hears that it was not saved");
            Checks.assertValueEqual(helper, mod.getRegistry().getTransportLocation(id).orElseThrow().getName(), "Burnt Mill",
                    "a screen opened before the last change does not undo it");

            player.getServer().getPlayerList().getOps().remove(player.getGameProfile());
            act(player, Action.DELETE, WorldSection.TRAVEL, id.toString(), "", 0);
            helper.assertTrue(mod.getRegistry().getTransportLocation(id).isPresent(), "only operators may delete");
            makeOperator(player);
            act(player, Action.DELETE, WorldSection.TRAVEL, id.toString(), "", 0);
            helper.assertTrue(mod.getRegistry().getTransportLocation(id).isEmpty(), "the place is deleted");
        });
        helper.succeed();
    }

    /** Under a roof on purpose: an NPC of a cellar's spawner belongs in the cellar. */
    @GameTest(template = TEMPLATE, timeoutTicks = 1200, batch = "world_editor")
    public static void spawnerOfAnNpcWorksUnderARoofAndTakesItsNpcsAlong(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                helper.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            }
        }
        NamespacedId npcId = define(helper, mod, "cellar_rat");
        BlockPos anchor = helper.absolutePos(new BlockPos(1, 1, 1));
        var rule = new SpawnerRule();
        rule.setTemplateId(npcId);
        rule.setQuota(1);
        rule.setPlacementRadiusBlocks(1);
        rule.setSpawnIntervalTicks(20);
        rule.setDimension(level.dimension().location().toString());
        rule.setAnchorX(anchor.getX());
        rule.setAnchorY(anchor.getY());
        rule.setAnchorZ(anchor.getZ());
        String id = "storynpcs:cellar_rat_spawner";
        withOperator(helper, player -> {
            act(player, Action.DELETE, WorldSection.SPAWNERS, id, "", 0);
            act(player, Action.SAVE, WorldSection.SPAWNERS, "", DefinitionForm.write(rule), 0);
        });
        helper.startSequence()
                .thenWaitUntil(() -> Checks.assertValueEqual(helper, ownedBy(level, anchor, id).size(), 1, "spawned NPCs"))
                .thenExecute(() -> {
                    StoryNpcEntity npc = ownedBy(level, anchor, id).get(0);
                    Checks.assertValueEqual(helper, npc.getDefinitionId(), npcId.toString(), "the NPC itself, not a copy");
                    helper.assertTrue(npc.getY() < anchor.getY() + 2, "it stands under the roof, not on it");
                    withOperator(helper, player -> act(player, Action.DELETE, WorldSection.SPAWNERS, id, "", 0));
                    helper.assertTrue(ownedBy(level, anchor, id).isEmpty(), "its NPC goes with the spawner");
                    helper.assertTrue(mod.getRegistry().getNpc(npcId).isPresent(), "the author's NPC stays");
                    forget(mod, npcId);
                    BlockPos.betweenClosed(new BlockPos(0, 3, 0), new BlockPos(2, 3, 2))
                            .forEach(pos -> helper.setBlock(pos, Blocks.AIR));
                })
                .thenSucceed();
    }

    @GameTest(template = TEMPLATE, batch = "world_editor")
    public static void resetNpcIsFreshButStillTheSame(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        NamespacedId id = define(helper, mod, "reset_me");
        StoryNpcEntity npc = spawn(helper, id, new BlockPos(1, 1, 1));
        StoryNpcEntity follower = spawn(helper, id, new BlockPos(2, 1, 1));
        npc.getPersistentData().putString(NpcSpawnerRuntime.OWNER_KEY, "storynpcs:its_spawner");
        npc.setHealth(1);
        UUID uuid = npc.getUUID();
        withOperator(helper, player -> {
            act(player, Action.FOLLOW, WorldSection.NPCS, follower.getUUID().toString(), uuid.toString(), 0);
            act(player, Action.FREEZE, WorldSection.NPCS, uuid.toString(), "", 0);
            helper.assertTrue(npc.isNoAi(), "held still");
            act(player, Action.RESET, WorldSection.NPCS, uuid.toString(), "", 0);
        });
        helper.assertTrue(level.getEntity(uuid) instanceof StoryNpcEntity, "it has the same id");
        StoryNpcEntity fresh = (StoryNpcEntity) level.getEntity(uuid);
        helper.assertTrue(fresh != npc && fresh.getHealth() > 1 && !fresh.isNoAi(), "healed and moving again");
        Checks.assertValueEqual(helper, fresh.getPersistentData().getString(NpcSpawnerRuntime.OWNER_KEY),
                "storynpcs:its_spawner", "spawner");
        Checks.assertValueEqual(helper, mod.getLinkedNpcRuntime().links().get(follower.getUUID()), uuid, "whom it follows");
        helper.assertTrue(NpcRemote.follow(mod, uuid, follower.getUUID()) != null, "two cannot follow each other");
        withOperator(helper, player -> {
            act(player, Action.FOLLOW, WorldSection.NPCS, follower.getUUID().toString(), "", 0);
            act(player, Action.DELETE, WorldSection.NPCS, uuid.toString(), "", 0);
        });
        helper.assertTrue(!mod.getLinkedNpcRuntime().links().containsKey(follower.getUUID()), "follows nobody");
        helper.assertTrue(fresh.isRemoved(), "deleted from the world");
        follower.discard();
        forget(mod, id);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "world_editor")
    public static void playedAgainASceneHasItsActorsOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        NamespacedId actor = define(helper, mod, "scene_actor");
        var scene = new SceneDefinition();
        scene.setName("Encore");
        scene.setParticipantTemplateIds(List.of(actor));
        scene.setSteps(List.of(new SceneStep(0, actor, SceneStep.Action.SAY, "Hello", null, null)));
        String id = "storynpcs:encore";
        withOperator(helper, player -> {
            act(player, Action.DELETE, WorldSection.SCENES, id, "", 0);
            helper.assertTrue(act(player, Action.SAVE, WorldSection.SCENES, "", DefinitionForm.write(scene), 0), "saved");
            var saved = mod.getRegistry().getScene(NamespacedId.of(id)).orElseThrow();
            Checks.assertValueEqual(helper, DefinitionForm.write(saved), DefinitionForm.write(scene), "the scene after saving");
            for (int i = 0; i < 2; i++) {
                helper.assertTrue(act(player, Action.PLAY, WorldSection.SCENES, id, "", 0), "it plays");
                Checks.assertValueEqual(helper, near(helper, actor), 1, "actors after playing it");
            }
            act(player, Action.DELETE, WorldSection.SCENES, id, "", 0);
            Checks.assertValueEqual(helper, near(helper, actor), 0, "actors after deleting the scene");
        });
        forget(mod, actor);
        helper.succeed();
    }

    /** As an owner who tries a new raid out, and as a player who finds it in the journal. */
    @GameTest(template = TEMPLATE, batch = "world_editor_event")
    public static void anEventIsMadeStartedFoundAndStopped(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        String id = "storynpcs:editor_raid";
        withOperator(helper, player -> {
            WorldEvent event = new WorldEvent(null, "Editor raid");
            event.startAsRaid(NamespacedId.of("minecraft:overworld"),
                    new EventPoint(player.getX() + 40, player.getY(), player.getZ()));
            act(player, Action.DELETE, WorldSection.EVENTS, id, "", 0);
            helper.assertTrue(act(player, Action.SAVE, WorldSection.EVENTS, "", DefinitionForm.write(event), 0), "saved");
            var guide = mod.getQuestWorldTracker().guide();
            helper.assertTrue(guide.events(player).isEmpty(), "nobody knows when it comes");
            helper.assertTrue(!guide.follow(player, "event:" + id), "nor where");
            helper.assertTrue(act(player, Action.PLAY, WorldSection.EVENTS, id, "", 0), "it starts");
            helper.assertTrue(!act(player, Action.PLAY, WorldSection.EVENTS, id, "", 0), "but not twice");
            helper.assertTrue(guide.events(player).get(0).isNow(), "now the journal shows it");
            helper.assertTrue(guide.follow(player, "event:" + id) && guide.destination(player).isPresent(), "and the way");
            helper.assertTrue(act(player, Action.GO_THERE, WorldSection.EVENTS, id, "", 0), "the owner goes there");
            helper.assertTrue(guide.destination(player).isEmpty() && guide.followed(player).isEmpty(), "who is there needs no arrow");
            helper.assertTrue(act(player, Action.STOP, WorldSection.EVENTS, id, "", 0), "it stops");
            helper.assertTrue(!act(player, Action.STOP, WorldSection.EVENTS, id, "", 0), "once");
            helper.assertTrue(act(player, Action.DELETE, WorldSection.EVENTS, id, "", 0), "deleted");
        });
        helper.succeed();
    }

    private static int near(GameTestHelper helper, NamespacedId id) {
        return helper.getLevel().getEntities(EntityTypeTest.forClass(StoryNpcEntity.class),
                new AABB(helper.absolutePos(new BlockPos(1, 1, 1))).inflate(16),
                npc -> id.toString().equals(npc.getDefinitionId())).size();
    }

    /** As an owner who notices a mistake in an NPC that everybody can see. */
    @GameTest(template = TEMPLATE, batch = "world_editor")
    public static void anEarlierVersionShowsOnTheNpcAtOnce(GameTestHelper helper) {
        StoryNpcs mod = StoryNpcsAccess.mod(helper.getLevel());
        NamespacedId id = define(helper, mod, "history_npc");
        StoryNpcEntity npc = spawn(helper, id, new BlockPos(1, 1, 1));
        npc.applyDefinition();
        var service = mod.getApplicationService();
        String file = "npcs/history_npc.yaml";
        withOperator(helper, player -> {
            String actor = "player:" + player.getUUID();
            service.mutateNpc(id, one -> one.getDisplay().setName("Typing Eror"));
            npc.applyDefinition();
            assertValueEqual(helper, npc.getDisplayName().getString(), "Typing Eror", "name after the mistake");
            var versions = service.fileHistory().entry(file).orElseThrow().versions();
            String earlier = String.valueOf(versions.get(1).number());
            travels(helper, ClientboundHistoryPayload.STREAM_CODEC, new WorldHistory(player.getServer(), mod)
                    .versions(service.fileHistory().entry(file).orElseThrow()));

            player.getServer().getPlayerList().getOps().remove(player.getGameProfile());
            helper.assertFalse(act(player, Action.RESTORE, WorldSection.HISTORY, file, earlier, 0), "only operators may");
            makeOperator(player);
            helper.assertFalse(act(player, Action.RESTORE, WorldSection.HISTORY, file, "nonsense", 0), "a broken packet");
            helper.assertFalse(act(player, Action.RESTORE, WorldSection.HISTORY, "../level.dat", "1", 0), "other files");
            helper.assertTrue(act(player, Action.RESTORE, WorldSection.HISTORY, file, earlier, 0), "it is restored");
            assertValueEqual(helper, npc.getDisplayName().getString(), "history_npc", "name of the NPC in the world");
            assertValueEqual(helper, service.fileHistory().entry(file).orElseThrow().newest().author(),
                    player.getGameProfile().getName(), "who did it");

            service.deleteNpc(new MutationRequest("npc.delete", actor, "npc.delete", id,
                    service.currentRevision("npc", id), UUID.randomUUID(), 2));
            helper.assertTrue(mod.getRegistry().getNpc(id).isEmpty(), "deleted");
            assertValueEqual(helper, new WorldHistory(player.getServer(), mod).name(file).getString(), "history_npc",
                    "it is still called by its name");
            helper.assertTrue(WorldEditor.answer(player, new ServerboundWorldPayload(UUID.randomUUID(), Action.VERSIONS,
                    WorldSection.NPCS, npc.getUUID().toString(), "", 0)) == null, "its versions open from the NPC left behind");
            helper.assertTrue(act(player, Action.RESTORE, WorldSection.HISTORY, file, earlier, 0), "and brought back");
            assertValueEqual(helper, mod.getRegistry().getNpc(id).orElseThrow().getDisplay().getName(), "history_npc", "name");
        });
        npc.discard();
        forget(mod, id);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "world_editor")
    public static void listsAndAnswersTravel(GameTestHelper helper) {
        travels(helper, ClientboundWorldListPayload.STREAM_CODEC, new ClientboundWorldListPayload(
                WorldSection.SPAWNERS, List.of(new ClientboundWorldListPayload.Row("storynpcs:goblins",
                Component.literal("Goblin"), Component.translatable("gui.storynpcs.world.detail.every", "5"), true))));
        travels(helper, ClientboundWorldResultPayload.STREAM_CODEC, new ClientboundWorldResultPayload(
                UUID.randomUUID(), Action.SAVE, false, Component.literal("No"), "", 0));
        var row = new ClientboundWorldListPayload.Row("storynpcs:q", Component.literal("Quest"), Component.empty(), false);
        var many = new ClientboundWorldListPayload(WorldSection.QUESTS, java.util.Collections.nCopies(5000, row));
        Checks.assertValueEqual(helper, many.rows().size(), ClientboundWorldListPayload.MAX_ROWS, "rows of a very long list");
        travels(helper, ClientboundWorldListPayload.STREAM_CODEC, many);
        helper.succeed();
    }

    private static <T> void travels(GameTestHelper helper, StreamCodec<ByteBuf, T> codec, T payload) {
        ByteBuf wire = Unpooled.buffer();
        codec.encode(wire, payload);
        Checks.assertValueEqual(helper, codec.decode(wire), payload, "payload after the trip");
    }

    private static boolean act(ServerPlayer player, Action action, WorldSection section, String id, String text,
                               long revision) {
        return WorldEditor.answer(player, new ServerboundWorldPayload(
                UUID.randomUUID(), action, section, id, text, revision)).success();
    }

    private static NamespacedId define(GameTestHelper helper, StoryNpcs mod, String name) {
        NamespacedId id = NamespacedId.of("storynpcs:" + name);
        var service = mod.getApplicationService();
        // The test world is kept between runs; start from a clean definition.
        forget(mod, id);
        var made = service.createNpc(new MutationRequest("npc.create", "system", "npc.mutate", id,
                service.currentRevision("npc", id), UUID.randomUUID()), new NpcDefinition(id, name));
        helper.assertTrue(made.applied(), "NPC is made: " + made.formatReport(3));
        return id;
    }

    private static void forget(StoryNpcs mod, NamespacedId id) {
        var service = mod.getApplicationService();
        service.deleteNpc(new MutationRequest("npc.delete", "system", "npc.delete", id,
                service.currentRevision("npc", id), UUID.randomUUID()));
    }

    private static StoryNpcEntity spawn(GameTestHelper helper, NamespacedId id, BlockPos at) {
        StoryNpcEntity npc = helper.spawn(com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get(), at);
        npc.setDefinitionId(id.toString());
        npc.setStartPosition(helper.absolutePos(at));
        return npc;
    }

    private static List<StoryNpcEntity> ownedBy(ServerLevel level, BlockPos around, String spawner) {
        return List.copyOf(level.getEntities(EntityTypeTest.forClass(StoryNpcEntity.class), new AABB(around).inflate(16),
                npc -> spawner.equals(npc.getPersistentData().getString(NpcSpawnerRuntime.OWNER_KEY))));
    }

    private static void makeOperator(ServerPlayer player) {
        // The test server gives its own operators level 0, so ask for level 2 by name.
        player.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 2, false));
    }

    private static void withOperator(GameTestHelper helper, Consumer<ServerPlayer> body) {
        ServerPlayer player = MockPlayers.join(helper);
        player.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 1.5)));
        makeOperator(player);
        try {
            body.accept(player);
        } finally {
            player.getServer().getPlayerList().getOps().remove(player.getGameProfile());
            player.getServer().getPlayerList().remove(player);
        }
    }

    private static <T> void assertValueEqual(GameTestHelper helper, T is, T wanted, String what) {
        helper.assertTrue(java.util.Objects.equals(is, wanted), what + ": wanted " + wanted + ", got " + is);
    }
}

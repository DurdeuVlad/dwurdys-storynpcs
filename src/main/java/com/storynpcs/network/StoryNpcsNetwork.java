package com.storynpcs.network;

import com.storynpcs.runtime.interaction.PlayerService;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.DiagnosticHints;
import com.storynpcs.permission.ContentCommands;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.quest.QuestText;
import com.storynpcs.service.DialogueView;
import com.storynpcs.service.MutationRequest;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;

public class StoryNpcsNetwork {
    /**
     * Client and server only connect when this is the same on both sides. Raise it with every minor
     * version of the mod: an older editor drops the settings it does not know and saves without them.
     */
    public static final String VERSION = "1.10.0";

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(StoryNpcs.MOD_ID).versioned(VERSION);

        WorldEditor.register(registrar);

        registrar.playToServer(
                ServerboundDialogueChoosePayload.TYPE,
                ServerboundDialogueChoosePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleDialogueChoose(serverPlayer, payload));
                    }
                }
        );

        registrar.playToClient(
                ClientboundDialogueOpenPayload.TYPE,
                ClientboundDialogueOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openDialogue(payload));
                }
        );

        registrar.playToClient(
                ClientboundDialogueClosePayload.TYPE,
                ClientboundDialogueClosePayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(com.storynpcs.client.StoryNpcsClient::closeDialogue);
                }
        );

        registrar.playToClient(ClientboundCheckRollPayload.TYPE, ClientboundCheckRollPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showCheckRoll(payload.roll())));

        // VULN-49: register editor-open payload so /storynpcs dialogue edit actually opens the GUI
        registrar.playToClient(
                ClientboundDialogueEditorOpenPayload.TYPE,
                ClientboundDialogueEditorOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openDialogueEditor(payload));
                }
        );

        registrar.playToServer(
                ServerboundDialogueSavePayload.TYPE,
                ServerboundDialogueSavePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleDialogueSave(serverPlayer, payload));
                    }
                }
        );

        registrar.playToClient(
                ClientboundDialogueSaveResultPayload.TYPE,
                ClientboundDialogueSaveResultPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.handleDialogueSaveResult(payload));
                }
        );

        registrar.playToClient(ClientboundWalletPayload.TYPE, ClientboundWalletPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> payload.accept(context.player())));
        registrar.playToClient(ClientboundAnimationsPayload.TYPE, ClientboundAnimationsPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.updateAnimations(payload)));
        registrar.playToClient(ClientboundAnimationEditorPayload.TYPE, ClientboundAnimationEditorPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.openAnimations(payload)));
        registrar.playToServer(ServerboundAnimationSavePayload.TYPE, ServerboundAnimationSavePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleAnimationSave(serverPlayer, payload));
                    }
                });
        registrar.playToClient(ClientboundAnimationSaveResultPayload.TYPE,
                ClientboundAnimationSaveResultPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.handleAnimationSaveResult(payload)));

        // NPC Editor payloads
        registrar.playToClient(
                ClientboundNpcEditorOpenPayload.TYPE,
                ClientboundNpcEditorOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openNpcEditor(payload));
                }
        );

        registrar.playToServer(
                ServerboundNpcSavePayload.TYPE,
                ServerboundNpcSavePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleNpcSave(serverPlayer, payload));
                    }
                }
        );

        registrar.playToClient(
                ClientboundNpcSaveResultPayload.TYPE,
                ClientboundNpcSaveResultPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.handleNpcSaveResult(payload));
                }
        );

        // Placed blocks
        registrar.playToClient(ClientboundBlockEditorOpenPayload.TYPE, ClientboundBlockEditorOpenPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.openBlockEditor(payload)));
        registrar.playToServer(ServerboundBlockEditPayload.TYPE, ServerboundBlockEditPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleBlockEdit(serverPlayer, payload));
                    }
                });
        registrar.playToClient(ClientboundBlockEditResultPayload.TYPE, ClientboundBlockEditResultPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.handleBlockEditResult(payload)));
        registrar.playToClient(ClientboundBenchRecipesPayload.TYPE, ClientboundBenchRecipesPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showBenchRecipes(payload)));

        // Trader/banker role interaction payloads
        registrar.playToClient(
                ClientboundTradeOpenPayload.TYPE,
                ClientboundTradeOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openTrade(payload));
                }
        );

        registrar.playToServer(
                ServerboundTradeExecutePayload.TYPE,
                ServerboundTradeExecutePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleTradeExecute(serverPlayer, payload));
                    }
                }
        );

        registrar.playToClient(
                ClientboundBankOpenPayload.TYPE,
                ClientboundBankOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openBank(payload));
                }
        );

        registrar.playToServer(
                ServerboundBankActionPayload.TYPE,
                ServerboundBankActionPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleBankAction(serverPlayer, payload));
                    }
                }
        );

        registrar.playToClient(
                ClientboundQuestEditorOpenPayload.TYPE,
                ClientboundQuestEditorOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openQuestEditor(payload));
                }
        );

        registrar.playToServer(
                ServerboundQuestSavePayload.TYPE,
                ServerboundQuestSavePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleQuestSave(serverPlayer, payload));
                    }
                }
        );

        registrar.playToServer(
                ServerboundQuestDeletePayload.TYPE,
                ServerboundQuestDeletePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleQuestDelete(serverPlayer, payload));
                    }
                }
        );

        registrar.playToClient(
                ClientboundQuestSaveResultPayload.TYPE,
                ClientboundQuestSaveResultPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.handleQuestSaveResult(payload));
                }
        );

        registrar.playToClient(
                ClientboundFactionEditorOpenPayload.TYPE,
                ClientboundFactionEditorOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openFactionEditor(payload));
                }
        );

        registrar.playToServer(
                ServerboundFactionSavePayload.TYPE,
                ServerboundFactionSavePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleFactionSave(serverPlayer, payload));
                    }
                }
        );

        registrar.playToServer(
                ServerboundFactionDeletePayload.TYPE,
                ServerboundFactionDeletePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleFactionDelete(serverPlayer, payload));
                    }
                }
        );

        registrar.playToClient(
                ClientboundFactionSaveResultPayload.TYPE,
                ClientboundFactionSaveResultPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.handleFactionSaveResult(payload));
                }
        );

        // NBT book (#148): read view for holders; allowlisted edits are
        // session-bound + permission-gated server-side.
        registrar.playToClient(
                ClientboundNbtBookOpenPayload.TYPE,
                ClientboundNbtBookOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openNbtBook(payload));
                }
        );

        // Player-facing panels (issue #150): quest log, faction panel, mail,
        // transport picker. Views are server-built JSON; commits carry the
        // panel session id + idempotent request id.
        registrar.playToClient(
                ClientboundPlayerPanelPayload.TYPE,
                ClientboundPlayerPanelPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openPlayerPanel(payload));
                }
        );

        registrar.playToServer(ServerboundSkinRequestPayload.TYPE, ServerboundSkinRequestPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        context.enqueueWork(() -> {
                            var skins = StoryNpcsAccess.mod(player) == null ? null
                                    : StoryNpcsAccess.mod(player).getSkinSync();
                            if (skins != null) skins.requested(player, payload.id());
                        });
                    }
                });
        registrar.playToClient(ClientboundSkinPayload.TYPE, ClientboundSkinPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.render.PaintedSkins.receive(payload)));

        registrar.playToClient(ClientboundQuestTrackerPayload.TYPE, ClientboundQuestTrackerPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.updateQuestTracker(payload)));
        registrar.playToClient(ClientboundQuestGuidePayload.TYPE, ClientboundQuestGuidePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.updateQuestGuide(payload)));
        registrar.playToClient(ClientboundPartyPayload.TYPE, ClientboundPartyPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.updateParty(payload)));
        registrar.playToClient(ClientboundPlayerLevelPayload.TYPE, ClientboundPlayerLevelPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.updateLevel(payload)));
        registrar.playToClient(ClientboundRegionNamePayload.TYPE, ClientboundRegionNamePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.hud.RegionNameLayer.show(payload)));
        registrar.playToClient(ClientboundRegionMusicPayload.TYPE, ClientboundRegionMusicPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.storynpcs.client.NpcMusic.play(
                        com.storynpcs.client.NpcMusic.Slot.REGION, payload.sound())));
        registrar.playToClient(ClientboundRegionShapesPayload.TYPE, ClientboundRegionShapesPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.region.RegionOutlines.show(payload)));
        registrar.playToClient(ClientboundFadePayload.TYPE, ClientboundFadePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.storynpcs.client.hud.FadeLayer.start(payload)));
        registrar.playToClient(ClientboundCutscenePayload.TYPE, ClientboundCutscenePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.cutscene.CutsceneView.receive(payload)));
        registrar.playToClient(ClientboundCutsceneLinePayload.TYPE, ClientboundCutsceneLinePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.cutscene.CutsceneView.receive(payload)));
        registrar.playToClient(ClientboundSiteLightPayload.TYPE, ClientboundSiteLightPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> com.storynpcs.client.site.SiteLight.receive(payload)));
        registrar.playToServer(ServerboundSkipCutscenePayload.TYPE, ServerboundSkipCutscenePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
                        com.storynpcs.StoryNpcsAccess.require(player.level()).getSceneRuntime().cutscenes()
                                .skip(player, payload.showsNone());
                    }
                }));
        registrar.playToClient(ClientboundTitlePayload.TYPE, ClientboundTitlePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.title.TitlePlates.set(payload)));
        registrar.playToClient(ClientboundUpgradeRulesPayload.TYPE, ClientboundUpgradeRulesPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.updateUpgradeRules(payload)));
        registrar.playToClient(ClientboundRankingPayload.TYPE, ClientboundRankingPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showRanking(payload)));
        registrar.playToClient(ClientboundNpcSpeechPayload.TYPE, ClientboundNpcSpeechPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.render.NpcSpeechBubbles.show(payload)));
        registrar.playToClient(ClientboundBossWarningPayload.TYPE, ClientboundBossWarningPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.boss.BossWarnings.show(payload)));
        registrar.playToClient(ClientboundFightMusicPayload.TYPE, ClientboundFightMusicPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.NpcMusic.play(
                                payload.event() ? com.storynpcs.client.NpcMusic.Slot.EVENT
                                        : com.storynpcs.client.NpcMusic.Slot.FIGHT, payload.sound())));
        registrar.playToClient(ClientboundQuestToastPayload.TYPE, ClientboundQuestToastPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showQuestToast(payload)));

        registrar.playToClient(ClientboundRewardChoicePayload.TYPE, ClientboundRewardChoicePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.offerRewards(payload)));
        registrar.playToServer(ServerboundPickRewardPayload.TYPE, ServerboundPickRewardPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    var mod = StoryNpcsAccess.mod(context.player());
                    if (mod != null && mod.getApplicationService() != null && context.player() instanceof ServerPlayer player) {
                        mod.getQuestWorldTracker().rewardChoices().pick(player, payload.choice(), payload.index());
                    }
                }));

        registrar.playToClient(ClientboundBoardPayload.TYPE, ClientboundBoardPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showBoard(payload)));
        registrar.playToServer(ServerboundBoardPayload.TYPE, ServerboundBoardPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    var mod = StoryNpcsAccess.mod(context.player());
                    if (mod != null && mod.getApplicationService() != null && context.player() instanceof ServerPlayer player) {
                        mod.getQuestBoards().act(player, payload.action(), payload.board(), payload.task());
                    }
                }));

        registrar.playToClient(ClientboundDungeonPayload.TYPE, ClientboundDungeonPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showDungeon(payload)));
        registrar.playToServer(ServerboundDungeonPayload.TYPE, ServerboundDungeonPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    var mod = StoryNpcsAccess.mod(context.player());
                    if (mod != null && mod.getApplicationService() != null && context.player() instanceof ServerPlayer player) {
                        mod.getDungeons().act(player, payload.action(), payload.dungeon(), payload.difficulty());
                    }
                }));
        registrar.playToClient(ClientboundAuctionPayload.TYPE, ClientboundAuctionPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showAuction(payload)));
        registrar.playToServer(ServerboundAuctionPayload.TYPE, ServerboundAuctionPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    var mod = StoryNpcsAccess.mod(context.player());
                    if (mod != null && context.player() instanceof ServerPlayer player) mod.getAuctions().act(player, payload);
                }));

        // The StoryNPCs screen, with the lists that the player may use.
        registrar.playToClient(
                ClientboundHubOpenPayload.TYPE,
                ClientboundHubOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openHub(payload.sections()));
                }
        );

        registrar.playToServer(
                ServerboundNbtBookEditPayload.TYPE,
                ServerboundNbtBookEditPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleNbtBookEdit(serverPlayer, payload));
                    }
                }
        );

        registrar.playToServer(
                ServerboundMailActionPayload.TYPE,
                ServerboundMailActionPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleMailAction(serverPlayer, payload));
                    }
                }
        );

        registrar.playToServer(
                ServerboundToolSessionClosePayload.TYPE,
                ServerboundToolSessionClosePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleToolSessionClose(serverPlayer, payload));
                    }
                }
        );

        registrar.playToServer(
                ServerboundTransportSelectPayload.TYPE,
                ServerboundTransportSelectPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleTransportSelect(serverPlayer, payload));
                    }
                }
        );

        registrar.playToServer(
                ServerboundPanelActionPayload.TYPE,
                ServerboundPanelActionPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handlePanelAction(serverPlayer, payload));
                    }
                }
        );

        // Authored custom-GUI runtime (issue #150): server pushes the layout,
        // button/input commits come back session-bound and publish
        // CustomGuiActionEvent on the mod's event bus.
        registrar.playToClient(
                ClientboundCustomGuiOpenPayload.TYPE,
                ClientboundCustomGuiOpenPayload.STREAM_CODEC,
                (payload, context) -> {
                    context.enqueueWork(() -> com.storynpcs.client.StoryNpcsClient.openCustomGui(payload));
                }
        );

        registrar.playToServer(
                ServerboundCustomGuiActionPayload.TYPE,
                ServerboundCustomGuiActionPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer serverPlayer) {
                        context.enqueueWork(() -> handleCustomGuiAction(serverPlayer, payload));
                    }
                }
        );
    }

    /**
     * Opens the NBT book view for the clicked entity; issues the edit session.
     * Throttled like role actions (a full entity serialize + view build per
     * call), and reading a <em>player</em> target requires operator level 2 —
     * their saved tag exposes inventory, ender chest, and recipe state.
     */
    public static void sendNbtBookOpen(ServerPlayer player, net.minecraft.world.entity.Entity target) {
        sendNbtBookOpen(player, target, true);
    }

    private static void sendNbtBookOpen(ServerPlayer player, net.minecraft.world.entity.Entity target,
                                        boolean applyThrottle) {
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null || target == null) {
            return;
        }
        if (applyThrottle && mod.getRuntimeSessions(player.level().getServer()).throttleToolAction(
                player.getUUID(), System.currentTimeMillis(), 250L)) {
            return;
        }
        if (target instanceof net.minecraft.world.entity.player.Player && !Right.ADMIN.has(player)) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.reading_a_players_nbt_requires_operator"));
            return;
        }
        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING, target.registryAccess());
        target.saveWithoutId(output);
        CompoundTag tag = output.buildResult();
        var entries = com.storynpcs.domain.support.NbtBookService.buildView(tag);
        boolean canEdit = Right.ADMIN.has(player);
        var sessionId = mod.getRuntimeSessions(player.level().getServer()).openEntitySession(
                player.getUUID(), com.storynpcs.item.NbtBookItem.SESSION_KIND, target.getId());
        PacketDistributor.sendToPlayer(player, new ClientboundNbtBookOpenPayload(
                target.getId(), target.getName().getString(),
                com.storynpcs.domain.support.NbtBookService.entriesToJsonBounded(
                        entries, MutationProtocolCodecs.MAX_EDITOR_DOCUMENT_BYTES / 2),
                canEdit, sessionId));
    }

    /** Closes an entity-targeted tool session when its screen is dismissed. */
    private static void handleToolSessionClose(ServerPlayer player, ServerboundToolSessionClosePayload payload) {
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null) {
            return;
        }
        if (ServerboundToolSessionClosePayload.DIALOGUE.equals(payload.kind())) {
            // Without this the NPC would wait for a player who has already left the talk.
            var service = mod.getApplicationService();
            if (service != null && service.getActiveSession(player.getUUID())
                    .filter(talk -> talk.getSessionId().equals(payload.sessionId())).isPresent()) {
                service.closeDialogue(player.getUUID());
            }
            return;
        }
        mod.getRuntimeSessions(player.level().getServer()).closeEntitySession(
                player.getUUID(), payload.kind(), payload.sessionId());
    }

    /**
     * Applies one allowlisted NBT-book edit. Defense-in-depth: permission 2,
     * alive non-spectator sender in interaction range of the target, live
     * entity session bound to this entity, allowlist plan — all must pass,
     * and only typed entity setters are used (never {@code load()}).
     */
    private static void handleNbtBookEdit(ServerPlayer player, ServerboundNbtBookEditPayload payload) {
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null) {
            return;
        }
        if (!Right.ADMIN.has(player)) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.nbt_book_edits_require_operator_level"));
            return;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        if (!mod.getRuntimeSessions(player.level().getServer()).isEntitySession(player.getUUID(),
                com.storynpcs.item.NbtBookItem.SESSION_KIND, payload.entityId(), payload.sessionId())) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.nbt_book_session_is_stale_reopen"));
            return;
        }
        net.minecraft.world.entity.Entity target = player.level().getEntity(payload.entityId());
        if (target == null || !target.isAlive()
                || target.distanceToSqr(player) > 64.0 * 64.0) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.target_entity_is_no_longer_available"));
            return;
        }
        var edit = com.storynpcs.domain.support.NbtBookService.planEdit(payload.path(), payload.value());
        if (edit.isEmpty()) {
            var result = com.storynpcs.domain.support.NbtBookService.describeEdit(
                    payload.path(), payload.value());
            player.sendSystemMessage(Component.translatableEscape("message.storynpcs.text", result.message()));
            return;
        }
        com.storynpcs.domain.support.NbtBookService.applyEdit(target, edit.get());
        player.sendSystemMessage(Component.translatableEscape("message.storynpcs.applied", payload.path(), payload.value().strip()));
        sendNbtBookOpen(player, target, false); // refresh the open view (unthrottled)
    }

    // ---- Player panels (issue #150) ----

    /**
     * Opens (or refreshes) a player panel for {@code player}. The view JSON is
     * built server-side from the player's durable progression + the definition
     * registry; a panel id outside {@link com.storynpcs.service.PlayerPanelViews#PANEL_IDS}
     * is rejected before a session token is minted.
     */
    public static void sendPlayerPanel(ServerPlayer player, String panel) {
        var mod = StoryNpcsAccess.mod(player);
        if (com.storynpcs.service.PlayerPanelViews.PANEL_MAIL.equals(panel)
                && mod != null && mod.getApplicationService() != null) {
            // The window lists letters only: it would say "empty" while a parcel waits.
            com.storynpcs.runtime.quest.KeptItems.handOver(player, mod.getApplicationService());
        }
        sendPlayerPanel(player, panel, null);
    }

    /**
     * {@code requestId} echoes the action request this refresh answers so the
     * client can ack the matching pending attempt (issue #219); unsolicited
     * pushes pass {@code null}.
     */
    public static void sendPlayerPanel(ServerPlayer player, String panel, java.util.UUID requestId) {
        sendPlayerPanel(player, panel, requestId, null);
    }

    /** Opens a panel at a live NPC: its offers, fees, and row are shown first. */
    public static void sendNpcPanel(ServerPlayer player, String panel,
                                    com.storynpcs.entity.StoryNpcEntity npc) {
        sendPlayerPanel(player, panel, null, npc);
    }

    /** Opens the party window with this player selected; null for nobody in particular. */
    public static void sendPartyPanel(ServerPlayer player, @org.jetbrains.annotations.Nullable java.util.UUID focus) {
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null || mod.getApplicationService() == null || mod.getPartyActions().refusedAsOff(player)) return;
        var sessionId = mod.getRuntimeSessions(player.level().getServer()).openPanelSession(
                player.getUUID(), com.storynpcs.service.PlayerPanelViews.PANEL_PARTY, null);
        PacketDistributor.sendToPlayer(player, new ClientboundPlayerPanelPayload(
                com.storynpcs.service.PlayerPanelViews.PANEL_PARTY,
                com.storynpcs.domain.role.RoleSerde.toJson(mod.getPartyWindow().viewFor(player, focus)), sessionId));
    }

    private static void handlePartyAction(ServerPlayer player, com.storynpcs.StoryNpcs mod,
                                          ServerboundPanelActionPayload payload) {
        java.util.UUID target;
        try {
            target = java.util.UUID.fromString(payload.target());
        } catch (IllegalArgumentException e) {
            return;
        }
        var party = mod.getPartyActions();
        switch (payload.action()) {
            case ServerboundPanelActionPayload.ACTION_INVITE -> {
                var other = player.level().getServer().getPlayerList().getPlayer(target);
                if (other != null) party.invite(player, other);
            }
            case ServerboundPanelActionPayload.ACTION_ACCEPT -> party.accept(player, target);
            case ServerboundPanelActionPayload.ACTION_DECLINE -> party.decline(player, target);
            case ServerboundPanelActionPayload.ACTION_REMOVE -> party.remove(player, target);
            case ServerboundPanelActionPayload.ACTION_MAKE_LEADER -> party.makeLeader(player, target);
            case ServerboundPanelActionPayload.ACTION_LEAVE -> party.leave(player);
            default -> {
                return;
            }
        }
        sendPartyPanel(player, target);
    }

    private static void sendPlayerPanel(ServerPlayer player, String panel, java.util.UUID requestId,
                                        com.storynpcs.entity.StoryNpcEntity npc) {
        if (com.storynpcs.service.PlayerPanelViews.PANEL_PARTY.equals(panel)) {
            sendPartyPanel(player, null);
            return;
        }
        String focus = npc == null ? "" : npc.getUUID().toString();
        var mod = StoryNpcsAccess.mod(player);
        var service = mod != null ? mod.getApplicationService() : null;
        if (mod == null || service == null
                || !com.storynpcs.service.PlayerPanelViews.PANEL_IDS.contains(panel)) {
            return;
        }
        var sessions = mod.getRuntimeSessions(player.level().getServer());
        var progression = mod.getProgressionRepository() != null
                ? mod.getProgressionRepository().getOrCreate(player.getUUID()) : null;
        if (progression == null) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.player_data_is_unavailable_right_now"), true);
            return;
        }
        if (switch (panel) {
            case com.storynpcs.service.PlayerPanelViews.PANEL_TRANSPORT -> refusesTravel(player, npc != null);
            case com.storynpcs.service.PlayerPanelViews.PANEL_FOLLOWER_HIRE -> PlayerService.HIRING.refused(player);
            case com.storynpcs.service.PlayerPanelViews.PANEL_TRAINER -> PlayerService.TRAINERS.refused(player);
            case com.storynpcs.service.PlayerPanelViews.PANEL_BLACKSMITH -> PlayerService.BLACKSMITHS.refused(player);
            default -> false;
        }) return;
        String viewJson = switch (panel) {
            case com.storynpcs.service.PlayerPanelViews.PANEL_QUEST_LOG ->
                    com.storynpcs.domain.role.RoleSerde.toJson(QuestJournal.of(mod, player, progression));
            case com.storynpcs.service.PlayerPanelViews.PANEL_FACTIONS ->
                    com.storynpcs.domain.role.RoleSerde.toJson(
                            com.storynpcs.service.PlayerPanelViews.factionPanel(
                                    mod.getRegistry(), progression));
            case com.storynpcs.service.PlayerPanelViews.PANEL_MAIL ->
                    com.storynpcs.domain.role.RoleSerde.toJson(
                            com.storynpcs.service.PlayerPanelViews.mail(
                                    service.getMailbox(player.getUUID()), postmanOf(npc)));
            case com.storynpcs.service.PlayerPanelViews.PANEL_TRANSPORT -> {
                var via = npc == null ? null : npc.getDefinition()
                        .map(com.storynpcs.domain.npc.NpcDefinition::getTransporter).orElse(null);
                // A transporter shows what it sells; the remote menu shows the
                // destinations nobody sells (operators see everything).
                var visible = service.listTransports(player.getUUID()).stream()
                        .filter(l -> via != null ? via.offers(l.getId()) && !l.getId().equals(via.getStationId())
                                : Right.TRAVEL.has(player) || !service.isSoldByTransporter(l.getId()))
                        .toList();
                var unlocked = new java.util.HashSet<com.storynpcs.domain.common.NamespacedId>();
                for (var l : service.listAvailableTransportLocations(player.getUUID())) {
                    unlocked.add(l.getId());
                }
                yield com.storynpcs.domain.role.RoleSerde.toJson(
                        com.storynpcs.service.PlayerPanelViews.transport(visible, unlocked,
                                via));
            }
            case com.storynpcs.service.PlayerPanelViews.PANEL_COMPANIONS ->
                    com.storynpcs.domain.role.RoleSerde.toJson(
                            com.storynpcs.service.PlayerPanelViews.companions(
                                    companionRows(player), focus));
            case com.storynpcs.service.PlayerPanelViews.PANEL_FOLLOWER_HIRE ->
                    com.storynpcs.domain.role.RoleSerde.toJson(
                            com.storynpcs.service.PlayerPanelViews.followerHire(
                                    hireRows(player), focus));
            case com.storynpcs.service.PlayerPanelViews.PANEL_ACHIEVEMENTS ->
                    com.storynpcs.domain.role.RoleSerde.toJson(
                            com.storynpcs.service.PlayerPanelViews.achievements(
                                    mod.getRegistry(), progression,
                                    companionRows(player).size()));
            case com.storynpcs.service.PlayerPanelViews.PANEL_CARPENTRY ->
                    com.storynpcs.domain.role.RoleSerde.toJson(
                            com.storynpcs.service.PlayerPanelViews.carpentry(
                                    mod.getRegistry() == null ? java.util.List.of()
                                            : mod.getRegistry().getAllRecipes()));
            case com.storynpcs.service.PlayerPanelViews.PANEL_TRAINER -> isTrainer(npc)
                    ? com.storynpcs.domain.role.RoleSerde.toJson(
                            new com.storynpcs.runtime.trainer.Lessons(mod, player, npc).view())
                    : null;
            case com.storynpcs.service.PlayerPanelViews.PANEL_BLACKSMITH -> isBlacksmith(npc)
                    ? com.storynpcs.domain.role.RoleSerde.toJson(
                            new com.storynpcs.runtime.smith.Smithy(mod, player, npc).view(null))
                    : null;
            default -> null;
        };
        if (viewJson == null) {
            return;
        }
        var sessionId = sessions.openPanelSession(player.getUUID(), panel,
                npc == null ? null : npc.getUUID());
        PacketDistributor.sendToPlayer(player,
                new ClientboundPlayerPanelPayload(panel, viewJson, sessionId, requestId));
    }

    private static boolean isTrainer(@org.jetbrains.annotations.Nullable com.storynpcs.entity.StoryNpcEntity npc) {
        return npc != null && npc.isAlive() && npc.getDefinition()
                .map(com.storynpcs.domain.npc.NpcDefinition::getTrainer).isPresent();
    }

    private static boolean isBlacksmith(@org.jetbrains.annotations.Nullable com.storynpcs.entity.StoryNpcEntity npc) {
        return npc != null && npc.isAlive() && npc.getDefinition()
                .map(com.storynpcs.domain.npc.NpcDefinition::getBlacksmith).isPresent();
    }

    /** Tells the player so when the server does not let them travel, or not without an NPC. */
    public static boolean refusesTravel(ServerPlayer player, boolean atNpc) {
        return PlayerService.TRAVEL.refused(player)
                || !atNpc && !Right.TRAVEL.has(player) && PlayerService.TRAVEL_WITHOUT_NPC.refused(player);
    }

    private static com.storynpcs.domain.role.social.PostmanRole postmanOf(
            @org.jetbrains.annotations.Nullable com.storynpcs.entity.StoryNpcEntity npc) {
        return npc == null ? null : npc.getDefinition()
                .map(com.storynpcs.domain.npc.NpcDefinition::getPostman).orElse(null);
    }

    /**
     * The player of that name, if they ever joined this world. The name cache alone is not enough:
     * without online mode it makes up an account for any name, and with it any Minecraft account
     * passes, so a typing mistake would send the letter to nobody.
     */
    @org.jetbrains.annotations.Nullable
    public static java.util.UUID playerWhoWasHere(net.minecraft.server.MinecraftServer server, String name) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return online.getUUID();
        if (name.isBlank()) return null;
        return server.services().nameToIdCache().get(name).map(net.minecraft.server.players.NameAndId::id)
                .filter(id -> java.nio.file.Files.exists(server.getWorldPath(
                        net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat")))
                .orElse(null);
    }

    private static void handleMailAction(ServerPlayer player, ServerboundMailActionPayload payload) {
        if (!player.isAlive() || player.isSpectator()) return;
        if (isRoleActionThrottled(player)) return;
        var mod = StoryNpcsAccess.mod(player);
        var service = mod != null ? mod.getApplicationService() : null;
        if (mod == null || service == null) return;
        var sessions = mod.getRuntimeSessions(player.level().getServer());
        if (!sessions.isPanelSession(player.getUUID(),
                com.storynpcs.service.PlayerPanelViews.PANEL_MAIL, payload.sessionId())) {
            return; // stale session — fail closed
        }
        // Duplicate request ids still reach the canonical service so a lost
        // response is classified as REPLAYED rather than silently dropped.
        sessions.admitRequest(player.getUUID(), payload.requestId());
        var request = new com.storynpcs.service.PlayerProgressionActionRequest(
                switch (payload.action()) {
                    case ServerboundMailActionPayload.ACTION_MARK_READ -> "mail.read";
                    case ServerboundMailActionPayload.ACTION_DELETE -> "mail.delete";
                    case ServerboundMailActionPayload.ACTION_SEND -> "mail.send";
                    default -> "mail.unknown";
                },
                "player", player.getUUID(), player.getUUID(), payload.requestId(),
                Right.PLAYERS.has(player) ? 2 : 0);
        // The postman whose mailbox this is; none when it was opened with the command.
        var officeId = sessions.panelNpc(player.getUUID());
        var office = officeId != null && player.level().getEntity(officeId)
                instanceof com.storynpcs.entity.StoryNpcEntity npc ? npc : null;
        com.storynpcs.service.AuthorizedActionResult result;
        switch (payload.action()) {
            case ServerboundMailActionPayload.ACTION_MARK_READ -> {
                java.util.UUID mailId;
                try {
                    mailId = java.util.UUID.fromString(payload.target());
                } catch (IllegalArgumentException e) {
                    return;
                }
                result = service.markMailRead(request, mailId);
            }
            case ServerboundMailActionPayload.ACTION_DELETE -> {
                java.util.UUID mailId;
                try {
                    mailId = java.util.UUID.fromString(payload.target());
                } catch (IllegalArgumentException e) {
                    return;
                }
                result = service.deleteMail(request, mailId);
            }
            case ServerboundMailActionPayload.ACTION_SEND -> {
                java.util.UUID recipient = playerWhoWasHere(player.level().getServer(), payload.target());
                if (recipient == null) {
                    player.sendSystemMessage(Component.translatableEscape(
                            "message.storynpcs.mail_no_such_player", payload.target()), true);
                    return;
                }
                var postman = postmanOf(office);
                int fee = postman == null ? 0 : postman.getFeePerMessage();
                if (postman != null && (!office.isAlive()
                        || player.distanceToSqr(office) > postman.getDeliveryRangeBlocks() * postman.getDeliveryRangeBlocks())) {
                    player.sendSystemMessage(Component.translatable("message.storynpcs.postman.too_far", office.getName()), true);
                    return;
                }
                if (com.storynpcs.item.Payment.held(player, postman == null
                        ? com.storynpcs.domain.common.ItemKind.EMERALD : postman.getFeeItem()) < fee) {
                    player.sendSystemMessage(Component.translatable("message.storynpcs.postman.cannot_afford", office.getName(),
                            com.storynpcs.item.Payment.amount(player.registryAccess(), postman.getFeeItem(), fee)), true);
                    return;
                }
                result = service.sendMail(request, recipient,
                        player.getGameProfile().name(), payload.subject(), payload.body());
                if (postman != null && result.applied() && !result.duplicate()) {
                    if (fee > 0) com.storynpcs.item.Payment.take(player, postman.getFeeItem(), fee);
                    com.storynpcs.runtime.NpcGestures.deliver(office, player);
                }
            }
            default -> {
                return;
            }
        }
        if (result != null && result.applied()) {
            if (ServerboundMailActionPayload.ACTION_SEND.equals(payload.action())) {
                // The sender's own mailbox is unchanged, but the refreshed
                // payload is the client's pending-action ack (issue #201).
                // Like mark_read/delete, a screen closed mid-flight reopens —
                // the refresh payload carries no open/refresh discriminator.
                player.sendSystemMessage(Component.translatable("message.storynpcs.mail_sent"), true);
            }
            sendPlayerPanel(player, com.storynpcs.service.PlayerPanelViews.PANEL_MAIL, payload.requestId(), office);
        } else if (result != null && result.decision() != null && !result.decision().allowed()) {
            player.sendSystemMessage(switch (result.decision().code()) {
                case "MAIL_BETWEEN_PLAYERS_OFF" -> PlayerText.of("message.storynpcs.mail_between_players_off");
                case "MAIL_SENDER_QUOTA_EXCEEDED" -> PlayerText.of("message.storynpcs.mail_too_many", payload.target());
                default -> Component.translatableEscape("message.storynpcs.mail_action_rejected", result.decision().code());
            }, true);
        }
    }

    /**
     * Companion-panel rows: every live {@code StoryNpcEntity} whose follower
     * role is owned by {@code player}. The whole-level scan is bounded by the
     * entity index and runs only on panel open (already a heavyweight op);
     * companions stranded in unloaded chunks are simply absent, matching how
     * the target lists only live entities.
     */
    private static java.util.List<com.storynpcs.domain.panel.PlayerPanels.CompanionRow>
            companionRows(ServerPlayer player) {
        var rows = new java.util.ArrayList<com.storynpcs.domain.panel.PlayerPanels.CompanionRow>();
        for (var entity : player.level().getAllEntities()) {
            if (!(entity instanceof com.storynpcs.entity.StoryNpcEntity npc)) {
                continue;
            }
            var role = npc.getFollowerRole();
            if (role == null || !role.isOwnedBy(player.getUUID())) {
                continue;
            }
            var profile = npc.getCompanionProfile();
            var stage = profile != null ? profile.activeStage(npc.companionAgeTicks()) : null;
            rows.add(new com.storynpcs.domain.panel.PlayerPanels.CompanionRow(
                    npc.getUUID().toString(),
                    npc.getName().getString(),
                    npc.getHealth(), npc.getMaxHealth(),
                    stage != null && stage.getId() != null ? stage.getId().toString() : "",
                    profile != null ? profile.getTalents().size() : 0,
                    npc.companionCarryCapacity(),
                    npc.isCompanionPaused(), role.getState().name(),
                    profile != null ? profile.getWageAmount() : 0,
                    profile != null ? profile.getWageItem() : com.storynpcs.domain.common.ItemKind.EMERALD,
                    profile != null ? profile.getWageIntervalTicks() : 0));
        }
        return rows;
    }

    /**
     * Hire candidates: nearby (≤32 blocks) StoryNPCs with a follower role that
     * no player owns. Wage preview comes from the authored companion profile.
     */
    private static java.util.List<com.storynpcs.domain.panel.PlayerPanels.HireRow>
            hireRows(ServerPlayer player) {
        var rows = new java.util.ArrayList<com.storynpcs.domain.panel.PlayerPanels.HireRow>();
        var box = player.getBoundingBox().inflate(32.0);
        for (var npc : player.level().getEntitiesOfClass(
                com.storynpcs.entity.StoryNpcEntity.class, box)) {
            if (!npc.isHireable()) {
                continue; // only unowned NPCs are hireable
            }
            var profile = npc.getCompanionProfile();
            rows.add(new com.storynpcs.domain.panel.PlayerPanels.HireRow(
                    npc.getUUID().toString(),
                    npc.getName().getString(),
                    profile != null ? profile.getWageAmount() : 0,
                    profile != null ? profile.getWageItem() : com.storynpcs.domain.common.ItemKind.EMERALD,
                    profile != null ? profile.getWageIntervalTicks() : 0));
        }
        return rows;
    }

    /**
     * Player-panel commits that are not mail or transport (issue #150):
     * {@code follower_hire/hire} assigns the panel owner through the canonical
     * follower-owner mutation; {@code carpentry/craft} verifies and consumes
     * ingredients through {@link com.storynpcs.creator.recipe.CarpentryBench}.
     * Session + request-id validation precede all state access — stale
     * sessions fail closed before any mutation is attempted.
     */
    private static void handlePanelAction(ServerPlayer player, ServerboundPanelActionPayload payload) {
        if (!player.isAlive() || player.isSpectator()) return;
        if (isRoleActionThrottled(player)) return;
        var mod = StoryNpcsAccess.mod(player);
        var service = mod != null ? mod.getApplicationService() : null;
        if (mod == null || service == null) return;
        var sessions = mod.getRuntimeSessions(player.level().getServer());
        if (!sessions.isPanelSession(player.getUUID(), payload.panel(), payload.sessionId())) {
            return; // stale session — fail closed
        }
        // These verbs have no durable replay journal (unlike mail/transport),
        // so a retransmitted commit must not reach the mutator a second time —
        // a duplicated craft would consume ingredients twice.
        if (sessions.admitRequest(player.getUUID(), payload.requestId())
                != com.storynpcs.runtime.session.RuntimeSessionRegistry.RequestAdmission.NEW) {
            return;
        }
        // Custom-GUI screens close by posting a "close" action on their
        // "custom_gui:<layoutId>" session — the token check above already ran.
        if (payload.panel().startsWith("custom_gui:")
                && "close".equals(payload.action())) {
            sessions.closePanelSession(player.getUUID(), payload.panel(), payload.sessionId());
            if (mod.getEventPublisher() != null) {
                try {
                    mod.getEventPublisher().publish(
                            new com.storynpcs.api.event.P86GuiEvents.CustomGuiClosedEvent(
                                    com.storynpcs.domain.common.NamespacedId.of(
                                            payload.panel().substring("custom_gui:".length())),
                                    player.getUUID(), payload.sessionId(), "client_close"));
                } catch (IllegalArgumentException ignored) { }
            }
            return;
        }
        switch (payload.panel()) {
            case com.storynpcs.service.PlayerPanelViews.PANEL_FOLLOWER_HIRE -> {
                if (!ServerboundPanelActionPayload.ACTION_HIRE.equals(payload.action())) {
                    return;
                }
                handleFollowerHire(player, service, payload);
            }
            case com.storynpcs.service.PlayerPanelViews.PANEL_COMPANIONS ->
                    handleCompanionOrder(player, service, payload);
            case com.storynpcs.service.PlayerPanelViews.PANEL_PARTY -> handlePartyAction(player, mod, payload);
            case com.storynpcs.service.PlayerPanelViews.PANEL_CARPENTRY -> {
                if (!ServerboundPanelActionPayload.ACTION_CRAFT.equals(payload.action())) {
                    return;
                }
                handleCarpentryCraft(player, mod, payload);
            }
            case com.storynpcs.service.PlayerPanelViews.PANEL_QUEST_LOG -> {
                switch (payload.action()) {
                    case ServerboundPanelActionPayload.ACTION_LEAD -> handleLead(player, mod, payload);
                    case ServerboundPanelActionPayload.ACTION_WEAR -> handleWear(player, mod, payload.target());
                    default -> { }
                }
            }
            case com.storynpcs.service.PlayerPanelViews.PANEL_TRAINER -> {
                if (!ServerboundPanelActionPayload.ACTION_LEARN.equals(payload.action())) {
                    return;
                }
                handleLesson(player, mod, sessions.panelNpc(player.getUUID()), payload.target());
            }
            case com.storynpcs.service.PlayerPanelViews.PANEL_BLACKSMITH -> {
                boolean isProtected = ServerboundPanelActionPayload.ACTION_UPGRADE_PROTECTED.equals(payload.action());
                if (isProtected || ServerboundPanelActionPayload.ACTION_UPGRADE.equals(payload.action())) {
                    handleUpgrade(player, mod, sessions.panelNpc(player.getUUID()), payload.target(), isProtected);
                }
            }
            default -> { /* unknown panel verb — fail closed */ }
        }
    }

    /** The trainer that the window was opened at must still be there. */
    private static void handleLesson(ServerPlayer player, com.storynpcs.StoryNpcs mod,
                                     @org.jetbrains.annotations.Nullable java.util.UUID trainer, String lessonId) {
        if (trainer == null || PlayerService.TRAINERS.refused(player)) return;
        var npc = panelNpc(player, trainer);
        if (!isTrainer(npc)) {
            tooFar(player);
            return;
        }
        var lessons = new com.storynpcs.runtime.trainer.Lessons(mod, player, npc);
        sendPanelAgain(player, mod, com.storynpcs.service.PlayerPanelViews.PANEL_TRAINER, npc,
                lessons.view(lessons.learn(lessonId)));
    }

    /** The blacksmith that the window was opened at must still be there. */
    private static void handleUpgrade(ServerPlayer player, com.storynpcs.StoryNpcs mod,
                                      @org.jetbrains.annotations.Nullable java.util.UUID smith, String offer,
                                      boolean isProtected) {
        if (smith == null || PlayerService.BLACKSMITHS.refused(player)) return;
        var npc = panelNpc(player, smith);
        if (!isBlacksmith(npc)) {
            tooFar(player);
            return;
        }
        var smithy = new com.storynpcs.runtime.smith.Smithy(mod, player, npc);
        sendPanelAgain(player, mod, com.storynpcs.service.PlayerPanelViews.PANEL_BLACKSMITH, npc,
                smithy.view(smithy.upgrade(offer, isProtected)));
    }

    /** The NPC of a window, as long as the player is near it. */
    @org.jetbrains.annotations.Nullable
    private static com.storynpcs.entity.StoryNpcEntity panelNpc(ServerPlayer player, java.util.UUID id) {
        return player.level().getEntity(id) instanceof com.storynpcs.entity.StoryNpcEntity npc
                && npc.distanceToSqr(player) <= 12.0 * 12.0 ? npc : null;
    }

    private static void tooFar(ServerPlayer player) {
        player.sendSystemMessage(Component.translatable("message.storynpcs.npc_too_far")
                .withStyle(net.minecraft.ChatFormatting.RED), true);
    }

    /** Shows what came of a click in the window of an NPC. */
    private static void sendPanelAgain(ServerPlayer player, com.storynpcs.StoryNpcs mod, String panel,
                                       com.storynpcs.entity.StoryNpcEntity npc, Object view) {
        PacketDistributor.sendToPlayer(player, new ClientboundPlayerPanelPayload(panel,
                com.storynpcs.domain.role.RoleSerde.toJson(view),
                mod.getRuntimeSessions(player.level().getServer()).openPanelSession(player.getUUID(), panel, npc.getUUID())));
    }

    /** The player put on a title in the journal, or took it off with a blank one. */
    private static void handleWear(ServerPlayer player, com.storynpcs.StoryNpcs mod, String title) {
        var id = com.storynpcs.domain.common.NamespacedId.parse(title);
        if (!com.storynpcs.config.ServerSettings.TITLES_ENABLED.get() || id.isEmpty() && !title.isBlank()) return;
        mod.getApplicationService().wearTitle(player.getUUID(), id.orElse(null));
        sendPlayerPanel(player, com.storynpcs.service.PlayerPanelViews.PANEL_QUEST_LOG);
    }

    /** The player picked something in the journal to be led to; a blank target stops that. */
    private static void handleLead(ServerPlayer player, com.storynpcs.StoryNpcs mod,
                                   ServerboundPanelActionPayload payload) {
        var tracker = mod.getQuestWorldTracker();
        if (!tracker.guide().follow(player, payload.target())) {
            player.sendSystemMessage(Component.translatable("quest.storynpcs.guide.gone"), true);
        }
        tracker.refresh(player);
        if (payload.target().isBlank()) {
            sendPlayerPanel(player, com.storynpcs.service.PlayerPanelViews.PANEL_QUEST_LOG);
        }
    }

    /**
     * Hire flow: the client names a candidate entity UUID; the server resolves
     * it, requires the NPC to be alive, within reach, and still unowned, then
     * assigns ownership through the canonical follower-owner mutation so the
     * wage ledger and FollowerOwnerChange event fire exactly once.
     */
    private static void handleFollowerHire(ServerPlayer player,
                                           com.storynpcs.service.StoryNpcsApplicationService service,
                                           ServerboundPanelActionPayload payload) {
        if (PlayerService.HIRING.refused(player)) return;
        java.util.UUID entityUuid;
        try {
            entityUuid = java.util.UUID.fromString(payload.target());
        } catch (IllegalArgumentException e) {
            return;
        }
        var entity = player.level().getEntity(entityUuid);
        if (!(entity instanceof com.storynpcs.entity.StoryNpcEntity npc) || !npc.isAlive()
                || !npc.isHireable() || npc.distanceToSqr(player) > 32.0 * 32.0) {
            player.sendSystemMessage(Component.translatable(
                    "message.storynpcs.companion.not_hireable").withStyle(net.minecraft.ChatFormatting.RED), true);
            return;
        }
        var role = npc.getFollowerRole();
        com.storynpcs.domain.common.NamespacedId npcId;
        try {
            npcId = com.storynpcs.domain.common.NamespacedId.of(npc.getDefinitionId());
        } catch (IllegalArgumentException e) {
            return;
        }
        var request = com.storynpcs.service.FollowerStateMutationRequest.setOwner(
                "player", player.getUUID(), player.getUUID(), npcId,
                player.getUUID(), payload.requestId(), 0);
        var profile = npc.getCompanionProfile();
        var result = service.hireFollower(request, role, profile);
        if (result.applied()) {
            player.sendSystemMessage(Component.translatable(
                    "message.storynpcs.companion.hired", npc.getName())
                    .withStyle(net.minecraft.ChatFormatting.GREEN), true);
            sendNpcPanel(player, com.storynpcs.service.PlayerPanelViews.PANEL_COMPANIONS, npc);
        } else {
            boolean unaffordable = result.diagnostics().getErrors().stream()
                    .anyMatch(e -> "WAGE_UNAFFORDABLE".equals(e.code()));
            player.sendSystemMessage((unaffordable
                    ? Component.translatable("message.storynpcs.companion.cannot_afford",
                            npc.getName(), com.storynpcs.item.Payment.amount(
                                    player.registryAccess(), profile.getWageItem(), profile.getWageAmount()))
                    : Component.translatable("message.storynpcs.companion.not_hireable"))
                    .withStyle(net.minecraft.ChatFormatting.RED), true);
        }
    }

    /** Follow / stay / guard / dismiss orders from the companions panel. */
    private static void handleCompanionOrder(ServerPlayer player,
                                             com.storynpcs.service.StoryNpcsApplicationService service,
                                             ServerboundPanelActionPayload payload) {
        com.storynpcs.domain.common.NamespacedId npcId;
        if (!(resolveEntity(player, payload.target()) instanceof com.storynpcs.entity.StoryNpcEntity npc)
                || !npc.isAlive() || npc.getFollowerRole() == null) {
            return;
        }
        try {
            npcId = com.storynpcs.domain.common.NamespacedId.of(npc.getDefinitionId());
        } catch (IllegalArgumentException e) {
            return;
        }
        var id = player.getUUID();
        var state = switch (payload.action()) {
            case ServerboundPanelActionPayload.ACTION_FOLLOW ->
                    com.storynpcs.domain.role.follower.FollowerRole.State.FOLLOWING;
            case ServerboundPanelActionPayload.ACTION_STAY ->
                    com.storynpcs.domain.role.follower.FollowerRole.State.STAYING;
            case ServerboundPanelActionPayload.ACTION_GUARD ->
                    com.storynpcs.domain.role.follower.FollowerRole.State.GUARDING;
            default -> null;
        };
        boolean dismiss = ServerboundPanelActionPayload.ACTION_DISMISS.equals(payload.action());
        if (state == null && !dismiss) {
            return;
        }
        var request = dismiss
                ? com.storynpcs.service.FollowerStateMutationRequest.release(
                        "player", id, id, npcId, payload.requestId())
                : com.storynpcs.service.FollowerStateMutationRequest.setState(
                        "player", id, id, npcId, state, payload.requestId());
        if (service.mutateFollowerState(request, npc.getFollowerRole()).applied()) {
            player.sendSystemMessage(dismiss
                    ? Component.translatable("message.storynpcs.companion.dismissed", npc.getName())
                    : npc.orderMessage(state), true);
        }
        sendNpcPanel(player, com.storynpcs.service.PlayerPanelViews.PANEL_COMPANIONS,
                dismiss ? null : npc);
    }

    private static net.minecraft.world.entity.Entity resolveEntity(ServerPlayer player, String rawUuid) {
        try {
            return player.level().getEntity(java.util.UUID.fromString(rawUuid));
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    /** Carpentry commit: resolve the authored recipe, then two-phase craft. */
    private static void handleCarpentryCraft(ServerPlayer player, com.storynpcs.StoryNpcs mod,
                                             ServerboundPanelActionPayload payload) {
        com.storynpcs.domain.common.NamespacedId recipeId;
        try {
            recipeId = com.storynpcs.domain.common.NamespacedId.of(payload.target());
        } catch (IllegalArgumentException e) {
            return;
        }
        var recipe = mod.getRegistry() != null
                ? mod.getRegistry().getRecipe(recipeId).orElse(null) : null;
        var outcome = com.storynpcs.creator.recipe.CarpentryBench.craft(player, recipe);
        switch (outcome) {
            case CRAFTED -> {
                player.sendSystemMessage(Component.translatable("message.storynpcs.crafted"), true);
                sendPlayerPanel(player, com.storynpcs.service.PlayerPanelViews.PANEL_CARPENTRY);
            }
            case MISSING_INGREDIENTS -> player.sendSystemMessage(Component.translatable("message.storynpcs.missing_ingredients_for_that_recipe"), true);
            case INVENTORY_FULL -> player.sendSystemMessage(Component.translatable("message.storynpcs.no_room_for_the_crafted_result"), true);
            default -> player.sendSystemMessage(Component.translatable("message.storynpcs.unknown_carpentry_recipe"), true);
        }
    }

    /**
     * Opens an authored {@link com.storynpcs.creator.gui.CustomGuiLayout} as a
     * player-facing screen. The serialized layout + fresh panel session ride
     * in one payload; a {@code CustomGuiOpenedEvent} fires once the session is
     * minted. Only op-level callers can reach this (the {@code layout open}
     * command is permission-2-gated).
     */
    public static void sendCustomGuiOpen(ServerPlayer player,
                                         com.storynpcs.creator.gui.CustomGuiLayout layout) {
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null || layout == null) {
            return;
        }
        var sessionId = mod.getRuntimeSessions(player.level().getServer())
                .openPanelSession(player.getUUID(), "custom_gui:" + layout.getId());
        String layoutJson = com.storynpcs.domain.role.RoleSerde.toJson(layout);
        PacketDistributor.sendToPlayer(player, new ClientboundCustomGuiOpenPayload(
                layout.getId() == null ? "" : layout.getId().toString(),
                layoutJson == null ? "" : layoutJson, sessionId));
        if (mod.getEventPublisher() != null) {
            mod.getEventPublisher().publish(
                    new com.storynpcs.api.event.P86GuiEvents.CustomGuiOpenedEvent(
                            layout.getId(), player.getUUID(), sessionId));
        }
    }

    /**
     * Authored custom-GUI button/input commit. Validates the layout session,
     * admits the request id, then publishes {@code CustomGuiActionEvent} with
     * the element path and collected inputs — scripts are the consumers; no
     * definition state is mutated here.
     */
    private static void handleCustomGuiAction(ServerPlayer player,
                                              ServerboundCustomGuiActionPayload payload) {
        if (!player.isAlive() || player.isSpectator()) return;
        if (isRoleActionThrottled(player)) return;
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null || mod.getEventPublisher() == null) return;
        var sessions = mod.getRuntimeSessions(player.level().getServer());
        String sessionKey = "custom_gui:" + payload.layoutId();
        if (!sessions.isPanelSession(player.getUUID(), sessionKey, payload.sessionId())) {
            return; // stale session — fail closed
        }
        if (sessions.admitRequest(player.getUUID(), payload.requestId())
                != com.storynpcs.runtime.session.RuntimeSessionRegistry.RequestAdmission.NEW) {
            return; // replay of a delivered commit — do not re-fire the event
        }
        com.storynpcs.domain.common.NamespacedId layoutId;
        try {
            layoutId = com.storynpcs.domain.common.NamespacedId.of(payload.layoutId());
        } catch (IllegalArgumentException e) {
            return;
        }
        mod.getEventPublisher().publish(
                new com.storynpcs.api.event.P86GuiEvents.CustomGuiActionEvent(
                        layoutId, player.getUUID(),
                        payload.elementPath(), "button", payload.inputsJson()));
    }

    private static void handleTransportSelect(ServerPlayer player,
                                              ServerboundTransportSelectPayload payload) {
        if (!player.isAlive() || player.isSpectator()) return;
        if (isRoleActionThrottled(player)) return;
        var mod = StoryNpcsAccess.mod(player);
        var service = mod != null ? mod.getApplicationService() : null;
        if (mod == null || service == null) return;
        var sessions = mod.getRuntimeSessions(player.level().getServer());
        if (!sessions.isPanelSession(player.getUUID(),
                com.storynpcs.service.PlayerPanelViews.PANEL_TRANSPORT, payload.sessionId())) {
            return; // stale session — fail closed
        }
        // Duplicates reach the canonical service so a lost transport response
        // is classified as REPLAYED from the durable journal.
        sessions.admitRequest(player.getUUID(), payload.requestId());
        com.storynpcs.domain.common.NamespacedId locationId;
        try {
            locationId = com.storynpcs.domain.common.NamespacedId.of(payload.locationId());
        } catch (Exception e) {
            return;
        }
        var request = new com.storynpcs.service.PlayerProgressionActionRequest(
                "transport.request", "player", player.getUUID(), player.getUUID(),
                payload.requestId(), Right.TRAVEL.has(player) ? 2 : 0);
        // The trip is bought from the NPC the panel was opened at, so that NPC
        // must still be there and still sell it.
        var npcUuid = sessions.panelNpc(player.getUUID());
        if (refusesTravel(player, npcUuid != null)) return;
        com.storynpcs.domain.role.transporter.TransporterRole via = null;
        if (npcUuid != null) {
            var seller = player.level().getEntity(npcUuid);
            via = seller instanceof com.storynpcs.entity.StoryNpcEntity npc && npc.isAlive()
                    && npc.distanceToSqr(player) <= 12.0 * 12.0
                    ? npc.getDefinition().map(com.storynpcs.domain.npc.NpcDefinition::getTransporter).orElse(null)
                    : null;
            if (via == null) {
                player.sendSystemMessage(Component.translatable("message.storynpcs.npc_too_far")
                        .withStyle(net.minecraft.ChatFormatting.RED), true);
                return;
            }
        }
        var result = service.requestTransport(request, locationId, via);
        if (result == null) {
            return;
        }
        if (result.approved()) {
            player.sendSystemMessage(Component.translatableEscape("message.storynpcs.transporting_to",
                    result.destinationName(), result.feeCharged() > 0
                            ? Component.literal(" (").append(com.storynpcs.item.Payment.amount(player.registryAccess(),
                                    transportFeeItem(mod, locationId, via), result.feeCharged())).append(")")
                            : ""), true);
        } else {
            player.sendSystemMessage(Component.translatableEscape("message.storynpcs.transport_denied", result.detail()), true);
        }
    }

    private static com.storynpcs.domain.common.ItemKind transportFeeItem(
            com.storynpcs.StoryNpcs mod, com.storynpcs.domain.common.NamespacedId locationId,
            com.storynpcs.domain.role.transporter.TransporterRole via) {
        var own = mod.getRegistry().getTransportLocation(locationId)
                .map(com.storynpcs.domain.transport.TransportLocation::getFeeItem)
                .orElse(com.storynpcs.domain.common.ItemKind.EMERALD);
        return via == null ? own : via.effectiveFeeItem(own);
    }

    private static final String NEEDS_ADMIN = "Commands in quests and conversations need operator level 2 or the permission "
            + Right.ADMIN.nodeName() + ".";

    private static void handleFactionSave(ServerPlayer player, ServerboundFactionSavePayload payload) {
        if (!Right.FACTIONS.has(player)) {
            sendFactionSaveResult(player, false, "Insufficient permissions - faction editing requires operator level 2 or the permission "
                    + Right.FACTIONS.nodeName() + ".",
                    payload.requestId(), "PERMISSION_DENIED", payload.expectedRevision());
            return;
        }
        var service = StoryNpcsAccess.mod(player) != null ? StoryNpcsAccess.mod(player).getApplicationService() : null;
        if (service == null) {
            sendFactionSaveResult(player, false, "StoryNPCs service is not available on this server.",
                    payload.requestId(), "SERVICE_UNAVAILABLE", payload.expectedRevision());
            return;
        }
        var factionOpt = com.storynpcs.domain.faction.FactionSerde.fromJson(payload.factionJson());
        if (factionOpt.isEmpty() || factionOpt.get().getId() == null) {
            sendFactionSaveResult(player, false, "Malformed faction data - save rejected.",
                    payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
            return;
        }
        var mutation = service.replaceFaction(new MutationRequest(
                "faction.replace", "player:" + player.getUUID(), "faction.edit", factionOpt.get().getId(),
                payload.expectedRevision(), payload.requestId(), 2),
                factionOpt.get());
        var result = mutation.diagnostics();
        if (result.hasErrors()) {
            String first = result.getErrors().isEmpty() ? "validation failed"
                    : result.getErrors().get(0).toString() + " - " + DiagnosticHints.hintFor(result.getErrors().get(0));
            sendFactionSaveResult(player, false, "Save rejected: " + first + (result.getErrors().size() > 1
                    ? " (+" + (result.getErrors().size() - 1) + " more)" : ""),
                    payload.requestId(), "VALIDATION_REJECTED", mutation.revision());
        } else {
            sendFactionSaveResult(player, true, "Faction '" + factionOpt.get().getId() + "' saved to disk and updated.",
                    payload.requestId(), mutation.duplicate() ? "DUPLICATE" : "APPLIED", mutation.revision());
        }
    }

    private static void handleFactionDelete(ServerPlayer player, ServerboundFactionDeletePayload payload) {
        if (!Right.FACTIONS.has(player)) {
            sendFactionSaveResult(player, false, "Insufficient permissions - faction deletion requires operator level 2 or the permission "
                    + Right.FACTIONS.nodeName() + ".",
                    payload.requestId(), "PERMISSION_DENIED", payload.expectedRevision());
            return;
        }
        var service = StoryNpcsAccess.mod(player) != null ? StoryNpcsAccess.mod(player).getApplicationService() : null;
        if (service == null) {
            sendFactionSaveResult(player, false, "StoryNPCs service is not available on this server.",
                    payload.requestId(), "SERVICE_UNAVAILABLE", payload.expectedRevision());
            return;
        }
        com.storynpcs.domain.common.NamespacedId id;
        try {
            id = com.storynpcs.domain.common.NamespacedId.of(payload.factionId());
        } catch (Exception e) {
            sendFactionSaveResult(player, false, "Malformed faction id: '" + payload.factionId() + "'",
                    payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
            return;
        }
        var referencing = service.findNpcsReferencingFaction(id);
        var deleteResult = service.deleteFaction(new MutationRequest(
                "faction.delete", "player:" + player.getUUID(), "faction.delete", id,
                payload.expectedRevision(), payload.requestId(), 2));
        if (deleteResult.applied()) {
            String msg = "Faction '" + id + "' deleted from registry and disk."
                    + (referencing.isEmpty() ? "" : " Warning: NPC(s) " + referencing + " were bound to it - reassign with /storynpcs npc set faction.");
            sendFactionSaveResult(player, true, msg, payload.requestId(), "APPLIED", deleteResult.revision());
        } else {
            sendFactionSaveResult(player, false, "Faction deletion rejected: " + deleteResult.diagnostics().formatReport(3),
                    payload.requestId(), "MUTATION_REJECTED", deleteResult.revision());
        }
    }

    private static void sendFactionSaveResult(ServerPlayer player, boolean success, String message,
                                               java.util.UUID requestId, String code, long revision) {
        var registry = StoryNpcsAccess.mod(player) != null ? StoryNpcsAccess.mod(player).getRegistry() : null;
        String factionsJson = registry != null
                ? com.storynpcs.domain.faction.FactionSerde.toJsonList(List.copyOf(registry.getAllFactions()))
                : "[]";
        PacketDistributor.sendToPlayer(player, new ClientboundFactionSaveResultPayload(
                success, message, factionsJson, code, requestId, revision));
        player.sendSystemMessage(Component.literal((success ? "§a[StoryNPCs] " : "§c[StoryNPCs] ") + message));
    }

    private static void handleQuestSave(ServerPlayer player, ServerboundQuestSavePayload payload) {
        if (!Right.QUESTS.has(player)) {
            sendQuestSaveResult(player, false, "Insufficient permissions - quest editing requires operator level 2 or the permission "
                    + Right.QUESTS.nodeName() + ".",
                    payload.requestId(), "PERMISSION_DENIED", payload.expectedRevision());
            return;
        }
        var service = StoryNpcsAccess.mod(player) != null ? StoryNpcsAccess.mod(player).getApplicationService() : null;
        if (service == null) {
            sendQuestSaveResult(player, false, "StoryNPCs service is not available on this server.",
                    payload.requestId(), "SERVICE_UNAVAILABLE", payload.expectedRevision());
            return;
        }
        var questOpt = com.storynpcs.domain.quest.QuestSerde.fromJson(payload.questJson());
        if (questOpt.isEmpty() || questOpt.get().getId() == null) {
            sendQuestSaveResult(player, false, "Malformed quest data - save rejected.",
                    payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
            return;
        }
        if (!Right.ADMIN.has(player) && ContentCommands.addsAny(
                StoryNpcsAccess.mod(player).getRegistry().getQuest(questOpt.get().getId()).orElse(null), questOpt.get())) {
            sendQuestSaveResult(player, false, NEEDS_ADMIN, payload.requestId(), "PERMISSION_DENIED", payload.expectedRevision());
            return;
        }
        var mutation = service.replaceQuest(new MutationRequest(
                "quest.replace", "player:" + player.getUUID(), "quest.edit", questOpt.get().getId(),
                payload.expectedRevision(), payload.requestId(), 2),
                questOpt.get());
        var result = mutation.diagnostics();
        if (result.hasErrors()) {
            String first = result.getErrors().isEmpty() ? "validation failed"
                    : result.getErrors().get(0).toString() + " - " + DiagnosticHints.hintFor(result.getErrors().get(0));
            sendQuestSaveResult(player, false, "Save rejected: " + first + (result.getErrors().size() > 1
                    ? " (+" + (result.getErrors().size() - 1) + " more)" : ""),
                    payload.requestId(), "VALIDATION_REJECTED", mutation.revision());
        } else {
            sendQuestSaveResult(player, true, "Quest '" + questOpt.get().getId() + "' saved to disk and updated.",
                    payload.requestId(), mutation.duplicate() ? "DUPLICATE" : "APPLIED", mutation.revision());
        }
    }

    private static void handleQuestDelete(ServerPlayer player, ServerboundQuestDeletePayload payload) {
        if (!Right.QUESTS.has(player)) {
            sendQuestSaveResult(player, false, "Insufficient permissions - quest deletion requires operator level 2 or the permission "
                    + Right.QUESTS.nodeName() + ".",
                    payload.requestId(), "PERMISSION_DENIED", payload.expectedRevision());
            return;
        }
        var service = StoryNpcsAccess.mod(player) != null ? StoryNpcsAccess.mod(player).getApplicationService() : null;
        if (service == null) {
            sendQuestSaveResult(player, false, "StoryNPCs service is not available on this server.",
                    payload.requestId(), "SERVICE_UNAVAILABLE", payload.expectedRevision());
            return;
        }
        com.storynpcs.domain.common.NamespacedId id;
        try {
            id = com.storynpcs.domain.common.NamespacedId.of(payload.questId());
        } catch (Exception e) {
            sendQuestSaveResult(player, false, "Malformed quest id: '" + payload.questId() + "'",
                    payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
            return;
        }
        var referencing = service.findDialoguesStartingQuest(id);
        var deleteResult = service.deleteQuest(new MutationRequest(
                "quest.delete", "player:" + player.getUUID(), "quest.delete", id,
                payload.expectedRevision(), payload.requestId(), 2));
        if (deleteResult.applied()) {
            String msg = "Quest '" + id + "' deleted from registry and disk."
                    + (referencing.isEmpty() ? "" : " Warning: dialogue(s) " + referencing + " still reference it via START_QUEST.");
            sendQuestSaveResult(player, true, msg, payload.requestId(), "APPLIED", deleteResult.revision());
        } else {
            sendQuestSaveResult(player, false, "Quest deletion rejected: " + deleteResult.diagnostics().formatReport(3),
                    payload.requestId(), "MUTATION_REJECTED", deleteResult.revision());
        }
    }

    private static void sendQuestSaveResult(ServerPlayer player, boolean success, String message,
                                            java.util.UUID requestId, String code, long revision) {
        var registry = StoryNpcsAccess.mod(player) != null ? StoryNpcsAccess.mod(player).getRegistry() : null;
        String questsJson = registry != null
                ? com.storynpcs.domain.quest.QuestSerde.toJsonList(List.copyOf(registry.getAllQuests()))
                : "[]";
        PacketDistributor.sendToPlayer(player, new ClientboundQuestSaveResultPayload(
                success, message, questsJson, code, requestId, revision));
        player.sendSystemMessage(Component.literal((success ? "§a[StoryNPCs] " : "§c[StoryNPCs] ") + message));
    }

    private static void handleDialogueSave(ServerPlayer player, ServerboundDialogueSavePayload payload) {
        // Editor saves are an admin operation — same gate as /storynpcs dialogue edit.
        if (!Right.DIALOGUES.has(player)) {
            sendSaveResult(player, false, "Insufficient permissions - dialogue editing requires operator level 2 or the permission "
                    + Right.DIALOGUES.nodeName() + ".",
                    payload.requestId(), "PERMISSION_DENIED", payload.expectedRevision());
            return;
        }
        var service = StoryNpcsAccess.mod(player) != null ? StoryNpcsAccess.mod(player).getApplicationService() : null;
        if (service == null) {
            sendSaveResult(player, false, "StoryNPCs service is not available on this server.",
                    payload.requestId(), "SERVICE_UNAVAILABLE", payload.expectedRevision());
            return;
        }
        com.storynpcs.domain.common.NamespacedId id;
        try {
            id = com.storynpcs.domain.common.NamespacedId.of(payload.dialogueId());
        } catch (Exception e) {
            sendSaveResult(player, false, "Malformed dialogue id: '" + payload.dialogueId() + "'",
                    payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
            return;
        }
        var graphOpt = com.storynpcs.domain.dialogue.DialogueGraphSerde.fromJson(payload.graphJson());
        if (graphOpt.isEmpty()) {
            sendSaveResult(player, false, "Malformed graph data - save rejected.",
                    payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
            return;
        }
        if (!Right.ADMIN.has(player) && ContentCommands.addsAny(
                StoryNpcsAccess.mod(player).getRegistry().getDialogue(id).orElse(null), graphOpt.get())) {
            sendSaveResult(player, false, NEEDS_ADMIN, payload.requestId(), "PERMISSION_DENIED", payload.expectedRevision());
            return;
        }
        var mutation = service.replaceDialogue(new MutationRequest(
                "dialogue.replace", "player:" + player.getUUID(), "dialogue.edit", id,
                payload.expectedRevision(), payload.requestId(), 2),
                graphOpt.get());
        var result = mutation.diagnostics();
        if (result.hasErrors()) {
            String first = result.getErrors().isEmpty() ? "validation failed"
                    : result.getErrors().get(0).toString() + " - " + DiagnosticHints.hintFor(result.getErrors().get(0));
            sendSaveResult(player, false, "Save rejected: " + first + (result.getErrors().size() > 1
                    ? " (+" + (result.getErrors().size() - 1) + " more)" : ""),
                    payload.requestId(), "VALIDATION_REJECTED", mutation.revision());
        } else {
            sendSaveResult(player, true, "Dialogue '" + id + "' saved to disk and reloaded.",
                    payload.requestId(), mutation.duplicate() ? "DUPLICATE" : "APPLIED", mutation.revision());
        }
    }

    private static void sendSaveResult(ServerPlayer player, boolean success, String message,
                                       java.util.UUID requestId, String code, long revision) {
        PacketDistributor.sendToPlayer(player, new ClientboundDialogueSaveResultPayload(
                success, message, code, requestId, revision));
        player.sendSystemMessage(Component.literal((success ? "§a[StoryNPCs] " : "§c[StoryNPCs] ") + message));
    }

    private static void handleBlockEdit(ServerPlayer player, ServerboundBlockEditPayload payload) {
        com.storynpcs.service.BlockEditService.edit(player, payload.pos(), payload.kind(), payload.action(),
                payload.json(), result -> PacketDistributor.sendToPlayer(player, new ClientboundBlockEditResultPayload(
                        payload.requestId(), result.success(), result.text(), result.detail(),
                        com.storynpcs.service.BlockEditService.status(player, payload.pos()))));
    }

    private static void handleAnimationSave(ServerPlayer player, ServerboundAnimationSavePayload payload) {
        if (!Right.NPCS.has(player)) {
            sendAnimationResult(player, payload, false, "Only operators (level 2) and players with the permission " + Right.NPCS.nodeName()
                    + " can change animations.",
                    payload.expectedRevision());
            return;
        }
        var mod = StoryNpcsAccess.mod(player);
        var service = mod == null ? null : mod.getApplicationService();
        if (service == null) {
            sendAnimationResult(player, payload, false, "StoryNPCs is not available on this server.",
                    payload.expectedRevision());
            return;
        }
        boolean delete = payload.json().isEmpty();
        var animation = com.storynpcs.domain.animation.NpcAnimationSerde.fromJson(payload.json()).orElse(null);
        com.storynpcs.domain.common.NamespacedId id;
        try {
            id = com.storynpcs.domain.common.NamespacedId.of(payload.animationId());
        } catch (RuntimeException malformed) {
            id = null;
        }
        if (id == null || !delete && (animation == null || !id.equals(animation.getId()))) {
            sendAnimationResult(player, payload, false, "The server cannot read this animation.",
                    payload.expectedRevision());
            return;
        }
        var request = new MutationRequest(delete ? "animation.delete" : "animation.replace",
                "player:" + player.getUUID(), delete ? "animation.delete" : "animation.edit", id,
                payload.expectedRevision(), payload.requestId(), 2);
        var mutation = delete ? service.deleteAnimation(request) : service.saveAnimation(request, animation);
        var errors = mutation.diagnostics().getErrors();
        sendAnimationResult(player, payload, errors.isEmpty(), errors.isEmpty() ? ""
                : errors.get(0).message(), mutation.revision());
    }

    private static void sendAnimationResult(ServerPlayer player, ServerboundAnimationSavePayload request,
                                            boolean success, String message, long revision) {
        PacketDistributor.sendToPlayer(player, new ClientboundAnimationSaveResultPayload(
                success, message, request.requestId(), revision));
    }

    private static void handleNpcSave(ServerPlayer player, ServerboundNpcSavePayload payload) {
        if (!Right.NPCS.has(player)) {
            sendNpcSaveResult(player, false, "Insufficient permissions - NPC editing requires operator level 2 or the permission "
                    + Right.NPCS.nodeName() + ".",
                    payload.requestId(), "PERMISSION_DENIED", payload.expectedRevision());
            return;
        }
        var service = StoryNpcsAccess.mod(player) != null ? StoryNpcsAccess.mod(player).getApplicationService() : null;
        if (service == null) {
            sendNpcSaveResult(player, false, "StoryNPCs service is not available on this server.",
                    payload.requestId(), "SERVICE_UNAVAILABLE", payload.expectedRevision());
            return;
        }
        com.storynpcs.domain.common.NamespacedId id;
        try {
            id = com.storynpcs.domain.common.NamespacedId.of(payload.npcId());
        } catch (Exception e) {
            sendNpcSaveResult(player, false, "Malformed NPC id: '" + payload.npcId() + "'",
                    payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
            return;
        }
        var npcOpt = com.storynpcs.domain.npc.NpcDefinitionSerde.fromJson(payload.npcJson());
        if (npcOpt.isEmpty()) {
            sendNpcSaveResult(player, false, "Malformed NPC data - save rejected.",
                    payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
            return;
        }
        com.storynpcs.domain.npc.NpcDefinition def = npcOpt.get();
        // #123: a requested name randomization is generated server-side —
        // clients never supply the generated text. Unknown cultures reject
        // the whole save rather than silently saving without a name.
        String generatedName = null;
        if (!payload.randomizeNameCulture().isBlank()) {
            var nameService = StoryNpcsAccess.mod(player)
                    .getNameGenerationService(player.level().getServer());
            long seed = player.level().getGameTime();
            // "*" lets the server pick a culture — deterministic under the
            // same seed and catalog.
            if ("*".equals(payload.randomizeNameCulture().trim())) {
                var cultures = nameService != null
                        ? nameService.cultures().stream().sorted(
                                java.util.Comparator.comparing(
                                        com.storynpcs.domain.common.NamespacedId::asString)).toList()
                        : java.util.List.<com.storynpcs.domain.common.NamespacedId>of();
                if (cultures.isEmpty()) {
                    sendNpcSaveResult(player, false,
                            "No name dictionaries loaded - save rejected.",
                            payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
                    return;
                }
                var picked = cultures.get((int) Math.floorMod(seed, cultures.size()));
                var suggested = nameService.suggest(picked, seed);
                if (suggested.isEmpty()) {
                    sendNpcSaveResult(player, false,
                            "Name generation produced no name - save rejected.",
                            payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
                    return;
                }
                generatedName = suggested.get();
            } else {
                com.storynpcs.domain.common.NamespacedId cultureId;
                try {
                    cultureId = com.storynpcs.domain.common.NamespacedId.of(payload.randomizeNameCulture());
                } catch (Exception e) {
                    sendNpcSaveResult(player, false,
                            "Malformed name culture '" + payload.randomizeNameCulture() + "' - save rejected.",
                            payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
                    return;
                }
                var suggested = nameService != null
                        ? nameService.suggest(cultureId, seed)
                        : java.util.Optional.<String>empty();
                if (suggested.isEmpty()) {
                    sendNpcSaveResult(player, false,
                            "Unknown or empty name culture '" + payload.randomizeNameCulture() + "' - save rejected.",
                            payload.requestId(), "INVALID_PAYLOAD", payload.expectedRevision());
                    return;
                }
                generatedName = suggested.get();
            }
            if (def.getDisplay() == null) {
                def.setDisplay(new com.storynpcs.domain.npc.NpcDisplay());
            }
            def.getDisplay().setName(generatedName);
        }
        var mutation = service.replaceNpc(new MutationRequest(
                "npc.replace", "player:" + player.getUUID(), "npc.edit", id,
                payload.expectedRevision(), payload.requestId(), 2), def, payload.skin());
        var result = mutation.diagnostics();
        if (mutation.newlyApplied() && payload.skin().length > 0) {
            StoryNpcsAccess.mod(player).getSkinSync().changed(player.level().getServer(), id);
        }
        if (result.hasErrors()) {
            String first = result.getErrors().isEmpty() ? "validation failed"
                    : result.getErrors().get(0).toString() + " - " + DiagnosticHints.hintFor(result.getErrors().get(0));
            sendNpcSaveResult(player, false, "Save rejected: " + first,
                    payload.requestId(), "VALIDATION_REJECTED", mutation.revision());
        } else {
            // Live refresh all in-world entities of this definition
            if (mutation.newlyApplied() && player.level().getServer() != null) {
                for (net.minecraft.server.level.ServerLevel level : player.level().getServer().getAllLevels()) {
                    for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
                        if (entity instanceof com.storynpcs.entity.StoryNpcEntity npc && id.toString().equals(npc.getDefinitionId())) {
                            npc.applyDefinition();
                        }
                    }
                }
            }
            String message = mutation.duplicate()
                    ? "NPC '" + id + "' was already saved; the duplicate request was acknowledged without refreshing entities."
                    : "NPC '" + id + "' saved to disk and updated in world."
                            + (generatedName != null ? " Random name applied: '" + generatedName + "'." : "");
            sendNpcSaveResult(player, true, message,
                    payload.requestId(), mutation.duplicate() ? "DUPLICATE" : "APPLIED", mutation.revision());
        }
    }

    private static void sendNpcSaveResult(ServerPlayer player, boolean success, String message,
                                          java.util.UUID requestId, String code, long revision) {
        PacketDistributor.sendToPlayer(player, new ClientboundNpcSaveResultPayload(
                success, message, code, requestId, revision));
        player.sendSystemMessage(Component.literal((success ? "§a[StoryNPCs] " : "§c[StoryNPCs] ") + message));
    }

    // VULN-48 companion: trade/bank action packets mutate inventories and trigger
    // bank-repo disk writes — throttle them like dialogue choices (100 ms).
    private static final long ROLE_ACTION_MIN_INTERVAL_MILLIS = 100;

    /** Returns true when the player's trade/bank action should be dropped as spam. */
    private static boolean isRoleActionThrottled(ServerPlayer player) {
        long now = System.currentTimeMillis();
        var mod = StoryNpcsAccess.mod(player);
        return mod != null && mod.getRuntimeSessions(player.level().getServer()).throttleRoleAction(
                player.getUUID(), now, ROLE_ACTION_MIN_INTERVAL_MILLIS);
    }

    private static void handleDialogueChoose(ServerPlayer player, ServerboundDialogueChoosePayload payload) {
        // Prevent dead or spectator player exploiting dialogue (VULN-12)
        if (!player.isAlive() || player.isSpectator()) {
            var service = StoryNpcsAccess.mod(player) != null ? StoryNpcsAccess.mod(player).getApplicationService() : null;
            if (service != null) service.closeDialogue(player.getUUID());
            sendCloseDialogue(player);
            return;
        }

        // Rate-limit incoming choice packets to prevent main-thread disk I/O DoS (VULN-13)
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null) {
            sendCloseDialogue(player);
            return;
        }
        var service = mod.getApplicationService();
        var activeSession = service != null ? service.getActiveSession(player.getUUID()) : java.util.Optional.<com.storynpcs.domain.dialogue.DialogueSession>empty();
        if (activeSession.isEmpty() || !activeSession.get().getSessionId().equals(payload.sessionId())) {
            sendCloseDialogue(player);
            return;
        }
        if (!mod.getRuntimeSessions(player.level().getServer()).acceptRequest(player.getUUID(), payload.requestId())) {
            return;
        }
        if (mod != null && mod.getRuntimeSessions(player.level().getServer()).throttleDialogueChoice(
                player.getUUID(), System.currentTimeMillis(), 100)) {
            return;
        }

        try {
            service = mod.getApplicationService();
            if (service != null) {
                // Validate interaction distance and dimension (VULN-11)
                var sessionOpt = service.getActiveSession(player.getUUID());
                if (sessionOpt.isPresent()) {
                    var session = sessionOpt.get();
                    if (session.hasLocation()) {
                        String currentDim = player.level().dimension().identifier().toString();
                        if (!currentDim.equals(session.getDimensionId())) {
                            service.closeDialogue(player.getUUID());
                            sendCloseDialogue(player);
                            player.sendSystemMessage(Component.translatable("message.storynpcs.you_cannot_continue_dialogue_across_dimensions"), true);
                            return;
                        }
                        double distSq = player.distanceToSqr(session.getOriginX(), session.getOriginY(), session.getOriginZ());
                        if (distSq > 144.0) { // 12 block interaction leash
                            service.closeDialogue(player.getUUID());
                            sendCloseDialogue(player);
                            player.sendSystemMessage(Component.translatable("message.storynpcs.you_walked_too_far_away_from"), true);
                            return;
                        }
                    }
                }

                // Before the choice, or it would seem to have come after an order that the answer gives.
                sessionOpt.map(com.storynpcs.domain.dialogue.DialogueSession::getNpcEntityUuid).map(player.level()::getEntity)
                        .filter(com.storynpcs.entity.StoryNpcEntity.class::isInstance)
                        .ifPresent(npc -> ((com.storynpcs.entity.StoryNpcEntity) npc).hear(player));

                // Choice is authorized by the opaque single-use token (P5-2), never by index
                DialogueView view = service.chooseDialogueOption(player.getUUID(), payload.choiceToken());
                service.consumeCheckRoll(player.getUUID()).ifPresent(roll -> sendCheckRoll(player, roll));
                var boardRequest = service.consumeBoardOpenRequest(player.getUUID());
                if (boardRequest.isPresent()) {
                    service.closeDialogue(player.getUUID());
                    sendCloseDialogue(player);
                    StoryNpcsAccess.require(player.level()).getQuestBoards().open(player, boardRequest.get());
                    return;
                }
                var dungeonRequest = service.consumeDungeonOpenRequest(player.getUUID());
                if (dungeonRequest.isPresent()) {
                    service.closeDialogue(player.getUUID());
                    sendCloseDialogue(player);
                    StoryNpcsAccess.require(player.level()).getDungeons().open(player, dungeonRequest.get());
                    return;
                }
                var roleRequest = service.consumeRoleOpenRequest(player.getUUID());
                if (roleRequest.isPresent()) {
                    // "Show me your wares": the conversation hands over to the
                    // shop, bank, travel, or hiring screen of the same NPC.
                    service.closeDialogue(player.getUUID());
                    sendCloseDialogue(player);
                    var npcUuid = roleRequest.get().npcEntityUuid();
                    var speaker = npcUuid == null ? null : player.level().getEntity(npcUuid);
                    if (!(speaker instanceof com.storynpcs.entity.StoryNpcEntity npc)
                            || !com.storynpcs.runtime.interaction.NpcRoleOpener.open(
                                    player, npc, roleRequest.get().kind())) {
                        player.sendSystemMessage(Component.translatable(
                                "message.storynpcs.role_unavailable")
                                .withStyle(net.minecraft.ChatFormatting.RED), true);
                    }
                    return;
                }
                if (view.isTerminal()) {
                    if (view.options().isEmpty()) {
                        if (view.nodeId().isEmpty()) {
                            sendCloseDialogue(player);
                        } else {
                            // Show final completion text cleanly (VULN-14)
                            sendOpenDialogue(player, view);
                        }
                    } else {
                        sendOpenDialogue(player, view);
                    }
                } else {
                    sendOpenDialogue(player, view);
                }
            }
        } catch (Throwable t) {
            System.err.println("Error processing dialogue option for player " + player.getName().getString() + ": " + t.getMessage());
            sendCloseDialogue(player);
            player.sendSystemMessage(Component.translatable("message.storynpcs.a_dialogue_error_occurred_dialogue_closed"), true);
        }
    }

    public static void clearPlayer(net.minecraft.server.MinecraftServer server, java.util.UUID playerUuid) {
        var mod = StoryNpcsAccess.mod(server);
        if (mod != null) {
            mod.getRuntimeSessions(server).clearPlayer(playerUuid);
        }
    }

    public static void sendOpenDialogue(ServerPlayer player, DialogueView view) {
        List<String> sanitizedOptions = view.options() != null
                ? view.options().stream().map(s -> s != null ? s : "").toList()
                : java.util.List.of();

        List<String> sanitizedHints = view.optionHints() != null
                ? view.optionHints().stream().map(s -> s != null ? s : "").toList()
                : java.util.List.of();

        PacketDistributor.sendToPlayer(
                player,
                new ClientboundDialogueOpenPayload(
                        view.dialogueId() != null ? view.dialogueId().toString() : "",
                        view.nodeId() != null ? view.nodeId() : "",
                        view.text() != null ? view.text() : "",
                        view.sound() != null ? view.sound() : "",
                        sanitizedOptions,
                        view.isTerminal(),
                        view.npcName() != null ? view.npcName() : "",
                        sanitizedHints,
                        StoryNpcsAccess.require(player).getApplicationService().getActiveSession(player.getUUID())
                                .map(com.storynpcs.domain.dialogue.DialogueSession::getSessionId)
                                .orElse(new java.util.UUID(0L, 0L)),
                        view.optionTokens() != null ? view.optionTokens() : java.util.List.of(),
                        view.optionChecks()
                )
        );
    }

    /** Shows the player their dice. A stand-in for a player has nobody to see them. */
    public static void sendCheckRoll(ServerPlayer player, com.storynpcs.service.CheckRoll roll) {
        if (!player.connection.hasChannel(ClientboundCheckRollPayload.TYPE)) return;
        PacketDistributor.sendToPlayer(player, new ClientboundCheckRollPayload(roll));
    }

    public static void sendCloseDialogue(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, ClientboundDialogueClosePayload.INSTANCE);
    }

    // ---- Trader / banker interaction ----

    /** Opens the trade screen for an NPC whose definition has a trader role. */
    public static void sendTradeOpen(ServerPlayer player, com.storynpcs.domain.npc.NpcDefinition npc) {
        sendTradeOpen(player, npc, null);
    }

    /** {@code requestId} is echoed so the client acks the matching pending attempt (#219). */
    public static void sendTradeOpen(ServerPlayer player, com.storynpcs.domain.npc.NpcDefinition npc,
                                     java.util.UUID requestId) {
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null || npc.getTrader() == null || PlayerService.SHOPS.refused(player)) return;
        var shop = mod.getApplicationService().shopOf(npc).orElse(null);
        if (shop == null) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.shop_closed"), true);
            return;
        }
        var stockId = shop.ownerId().toString();
        var trader = com.storynpcs.domain.role.RoleSerde.copyTrader(shop.trader());
        var tradeState = mod.getTradeStateRepository();
        var server = player.level().getServer();
        if (tradeState != null) {
            for (var listing : trader.getListings()) {
                try {
                    // P7-1: the screen shows post-restock availability — a due
                    // boundary resets durable uses before they are read. The
                    // listing's own interval wins; the role default applies
                    // when the listing does not set one.
                    if (server != null) {
                        tradeState.restockIfDue(stockId, listing.getListingId(),
                                trader.effectiveRestockInterval(listing),
                                server.overworld().getGameTime());
                    }
                    listing.setUses(tradeState.getUsesOrMigrateLegacy(
                            stockId, listing.getListingId(),
                            listing.legacyListingIdForMigration().orElse(null)));
                } catch (java.io.IOException | RuntimeException ignored) {
                    // The service will fail closed if the durable projection is unavailable.
                }
            }
        }
        var sessionId = mod.getRuntimeSessions(player.level().getServer()).openRoleSession(
                player.getUUID(), "trade", npc.getId());
        java.util.Map<String, Integer> scores = new java.util.HashMap<>();
        if (mod.getProgressionRepository() != null) {
            var progression = mod.getProgressionRepository().getOrCreate(player.getUUID());
            for (var listing : trader.getListings()) {
                var faction = listing.getRequiredFaction();
                if (faction != null) {
                    int defaultPts = mod.getRegistry().getFaction(faction)
                            .map(com.storynpcs.domain.faction.Faction::getDefaultPoints).orElse(0);
                    scores.put(faction.toString(), progression.getFactionScore(faction, defaultPts));
                }
            }
        }
        PacketDistributor.sendToPlayer(player, new ClientboundTradeOpenPayload(
                npc.getId().toString(), npc.getDisplay().getName(),
                com.storynpcs.domain.role.RoleSerde.toJson(trader),
                com.storynpcs.domain.role.RoleSerde.toJson(scores), sessionId, requestId));
    }

    /** Opens the bank screen for an NPC whose definition has a banker role. */
    public static void sendBankOpen(ServerPlayer player, com.storynpcs.domain.npc.NpcDefinition npc) {
        sendBankOpen(player, npc, null);
    }

    /** {@code requestId} is echoed so the client acks the matching pending attempt (#219). */
    public static void sendBankOpen(ServerPlayer player, com.storynpcs.domain.npc.NpcDefinition npc,
                                    java.util.UUID requestId) {
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null || npc.getBanker() == null || mod.getBankRepository() == null
                || PlayerService.BANKS.refused(player)) return;
        // The vault owner resolves from the authored banker role — never from a
        // client field — so a member can only reach a shared vault they are
        // authorized for, and cannot select an arbitrary vault owner.
        java.util.UUID vaultOwner = resolveBankVaultOwner(npc, player.getUUID());
        var vault = mod.getBankRepository().getOrCreate(vaultOwner);
        if (!vaultOwner.equals(player.getUUID())
                && !vault.canAccess(player.getUUID())
                && !Right.PLAYERS.has(player)) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.you_are_not_a_member_of"), true);
            return;
        }
        var sessionId = mod.getRuntimeSessions(player.level().getServer()).openRoleSession(
                player.getUUID(), "bank", npc.getId());
        PacketDistributor.sendToPlayer(player, new ClientboundBankOpenPayload(
                npc.getId().toString(),
                com.storynpcs.domain.role.RoleSerde.toJson(npc.getBanker()),
                com.storynpcs.domain.role.RoleSerde.toJson(vault), sessionId, requestId));
    }

    /**
     * Resolves the durable vault identity served by a banker NPC: the authored
     * {@code vaultOwnerUuid} when present, otherwise the interacting player.
     */
    private static java.util.UUID resolveBankVaultOwner(
            com.storynpcs.domain.npc.NpcDefinition npc, java.util.UUID playerUuid) {
        var banker = npc.getBanker();
        if (banker == null) return playerUuid;
        return banker.authoredVaultOwner().orElse(playerUuid);
    }

    /** True when a live entity of the given definition is within interaction range of the player. */
    private static boolean isNpcNearby(ServerPlayer player, com.storynpcs.domain.common.NamespacedId npcId) {
        var box = player.getBoundingBox().inflate(8.0);
        return !player.level().getEntitiesOfClass(
                com.storynpcs.entity.StoryNpcEntity.class, box,
                e -> npcId.toString().equals(e.getDefinitionId())).isEmpty();
    }

    private static com.storynpcs.domain.npc.NpcDefinition resolveRoleNpc(
            ServerPlayer player, String npcIdRaw) {
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null) return null;
        com.storynpcs.domain.common.NamespacedId npcId;
        try {
            npcId = com.storynpcs.domain.common.NamespacedId.of(npcIdRaw);
        } catch (Exception e) {
            return null;
        }
        var npcOpt = mod.getRegistry().getNpc(npcId);
        if (npcOpt.isEmpty()) {
            player.sendSystemMessage(Component.translatableEscape("message.storynpcs.npc_not_found", npcIdRaw));
            return null;
        }
        if (!isNpcNearby(player, npcId)) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.that_npc_is_too_far_away"), true);
            return null;
        }
        return npcOpt.get();
    }

    private static void handleTradeExecute(ServerPlayer player, ServerboundTradeExecutePayload payload) {
        if (isRoleActionThrottled(player) || PlayerService.SHOPS.refused(player)) return;
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null) return;
        com.storynpcs.domain.common.NamespacedId requestedNpc;
        try {
            requestedNpc = com.storynpcs.domain.common.NamespacedId.of(payload.npcId());
        } catch (Exception e) {
            return;
        }
        if (!mod.getRuntimeSessions(player.level().getServer()).isRoleSession(
                player.getUUID(), "trade", requestedNpc, payload.sessionId())) {
            return;
        }
        // Trade has a durable request journal; duplicate IDs must reach the
        // canonical service so a lost response can be classified as REPLAYED.
        mod.getRuntimeSessions(player.level().getServer()).admitRequest(player.getUUID(), payload.requestId());
        var npc = resolveRoleNpc(player, payload.npcId());
        if (npc == null) return;
        var shop = mod.getApplicationService().shopOf(npc).orElse(null);
        if (shop == null) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.that_npc_is_not_a_trader"), true);
            return;
        }
        var listings = shop.trader().getListings();
        int idx = payload.listingIndex();
        if (idx < 0 || idx >= listings.size()) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.that_listing_no_longer_exists"), true);
            sendTradeOpen(player, npc, payload.requestId());
            return;
        }
        try {
            var listing = listings.get(idx);
            var npcId = requestedNpc;
            boolean ok = mod.getApplicationService()
                    .executeTrade(new com.storynpcs.service.TradeExecutionRequest(
                            "player", player.getUUID(), player.getUUID(), shop.ownerId(), idx,
                            payload.requestId(), -1), listing)
                    .applied();
            if (ok) {
                // Trades are made with a definition; the NPC in front of the player hands it over.
                player.level().getEntitiesOfClass(com.storynpcs.entity.StoryNpcEntity.class,
                                player.getBoundingBox().inflate(8), seller -> seller.isAlive()
                                        && seller.getDefinition().filter(def -> npcId.equals(def.getId())).isPresent())
                        .stream().min(java.util.Comparator.comparingDouble(player::distanceToSqr))
                        .ifPresent(seller -> seller.gesture(player));
                player.sendSystemMessage(PlayerText.of("message.storynpcs.trade.done", Math.max(1, listing.getOfferCount()),
                        soldName(player, listing)).withStyle(ChatFormatting.GREEN), true);
            } else {
                player.sendSystemMessage(whyNoTrade(player, mod, listing).withStyle(ChatFormatting.RED), true);
            }
            sendTradeOpen(player, npc, payload.requestId()); // refresh listing availability/uses
        } catch (RuntimeException failure) {
            // A malformed or stale packet must fail closed here — an uncaught
            // throw escapes enqueueWork onto the server thread.
            System.err.println("Error processing trade for player " + player.getName().getString()
                    + ": " + failure.getMessage());
            player.sendSystemMessage(Component.translatable("message.storynpcs.trade_request_could_not_be_processed"), true);
        }
    }

    /** Scrolls and potions have a different name for each spell and brew. */
    private static Component soldName(ServerPlayer player, com.storynpcs.domain.role.trader.TradeListing listing) {
        var id = net.minecraft.resources.Identifier.tryParse(listing.getOfferItemId());
        var item = id == null ? null : com.storynpcs.item.SavedItemData.item(id).orElse(null);
        return item == null ? QuestText.item(listing.getOfferItemId())
                : com.storynpcs.item.SavedItemData.stack(player.registryAccess(), item, 1, listing.getOfferItemData())
                        .getHoverName();
    }

    /** The first thing that stands in the way of a refused trade. */
    private static net.minecraft.network.chat.MutableComponent whyNoTrade(ServerPlayer player, StoryNpcs mod,
            com.storynpcs.domain.role.trader.TradeListing listing) {
        if (listing.getMaxUses() > 0 && listing.getUses() >= listing.getMaxUses()) {
            return PlayerText.of("message.storynpcs.trade.sold_out");
        }
        var factionId = listing.getRequiredFaction();
        if (factionId != null && mod.getProgressionRepository() != null) {
            var faction = mod.getRegistry().getFaction(factionId);
            int score = mod.getProgressionRepository().getOrCreate(player.getUUID()).getFactionScore(factionId,
                    faction.map(com.storynpcs.domain.faction.Faction::getDefaultPoints).orElse(0));
            if (score < listing.getRequiredFactionPoints()) {
                return PlayerText.of("message.storynpcs.trade.reputation", listing.getRequiredFactionPoints(),
                        faction.map(com.storynpcs.domain.faction.Faction::getName).orElse(factionId.toString()), score);
            }
        }
        var missing = missingPayment(player, listing.getPriceItemId(), listing.getPriceItemData(),
                Math.max(1, listing.getPriceCount()));
        if (missing == null && listing.hasTwoInputs()) {
            missing = missingPayment(player, listing.getSecondaryPriceItemId(), listing.getSecondaryPriceItemData(),
                    listing.getSecondaryPriceCount());
        }
        return missing != null ? missing : PlayerText.of("message.storynpcs.trade.failed");
    }

    private static net.minecraft.network.chat.MutableComponent missingPayment(ServerPlayer player, String itemId,
            String data, int needed) {
        try {
            return com.storynpcs.item.Payment.missing(player, new com.storynpcs.domain.common.ItemKind(
                    com.storynpcs.domain.common.ItemKind.of(itemId).itemId(), data), needed).orElse(null);
        } catch (IllegalArgumentException noSuchItem) {
            return null;
        }
    }

    /** A refused bank action in words; the code stays visible only where a player can do nothing about it. */
    private static Component bankProblem(String code) {
        String key = switch (code) {
            case "EMPTY_MAIN_HAND" -> "empty_hand";
            case "TAB_LOCKED_OR_FULL" -> "tab_full";
            case "TAB_LOCKED" -> "tab_locked";
            case "SLOT_EMPTY", "STALE_VAULT" -> "changed";
            case "VAULT_ACCESS_DENIED" -> "not_yours";
            default -> "failed";
        };
        return PlayerText.of("message.storynpcs.bank." + key, code).withStyle(ChatFormatting.RED);
    }

    private static void handleBankAction(ServerPlayer player, ServerboundBankActionPayload payload) {
        if (isRoleActionThrottled(player) || PlayerService.BANKS.refused(player)) return;
        var mod = StoryNpcsAccess.mod(player);
        if (mod == null) return;
        com.storynpcs.domain.common.NamespacedId requestedNpc;
        try {
            requestedNpc = com.storynpcs.domain.common.NamespacedId.of(payload.npcId());
        } catch (Exception e) {
            return;
        }
        if (!mod.getRuntimeSessions(player.level().getServer()).isRoleSession(
                player.getUUID(), "bank", requestedNpc, payload.sessionId())) {
            return;
        }
        var requestAdmission = mod.getRuntimeSessions(player.level().getServer())
                .admitRequest(player.getUUID(), payload.requestId());
        // Journaled actions (deposits, withdrawals, unlocks) bypass the
        // in-memory duplicate window: the durable journal classifies the
        // replay itself and the handler still sends the refresh the retrying
        // client waits for. Swallowing an unlock retry here wedged the client
        // in "Unlocking…" until an unrelated refresh cleared pending (#220).
        if (requestAdmission != com.storynpcs.runtime.session.RuntimeSessionRegistry.RequestAdmission.NEW
                && !"deposit_held".equals(payload.action())
                && !"withdraw".equals(payload.action())
                && !"unlock_tab".equals(payload.action())) {
            return;
        }
        var npc = resolveRoleNpc(player, payload.npcId());
        if (npc == null) return;
        var banker = npc.getBanker();
        if (banker == null) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.that_npc_is_not_a_banker"), true);
            return;
        }
        var bankRepo = mod.getBankRepository();
        if (bankRepo == null) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.banking_is_unavailable_right_now"), true);
            return;
        }
        // Bound client-controlled indices before constructing canonical
        // requests: BankOperationRequest's contract throws on out-of-range
        // values, and an uncaught throw here escapes enqueueWork onto the
        // server thread (VULN-class: malformed packet crashes the server).
        int tab = payload.tab();
        int slot = payload.slot();
        if (!com.storynpcs.service.BankOperationRequest.isValidTab(tab)
                || !com.storynpcs.service.BankOperationRequest.isValidSlot(slot)) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.malformed_bank_action_rejected"), true);
            return;
        }
        var service = mod.getApplicationService();
        var npcId = requestedNpc;
        // Authored shared-vault target — resolved server-side from the banker
        // definition; the packet never carries a vault owner.
        java.util.UUID vaultOwner = resolveBankVaultOwner(npc, player.getUUID());

        try {
            switch (payload.action()) {
            case "deposit_held" -> {
                var held = player.getMainHandItem().copy();
                var deposit = service.depositToBank(new com.storynpcs.service.BankOperationRequest(
                        "player", player.getUUID(), player.getUUID(), npcId,
                        com.storynpcs.service.BankOperationRequest.Action.DEPOSIT_HELD,
                        payload.tab(), -1, null, 0, payload.requestId(), -1, vaultOwner), bankRepo, null);
                if (!deposit.accepted()) {
                    player.sendSystemMessage(bankProblem(deposit.code()), true);
                    break;
                }
                if (held.isEmpty()) break; // a repeated request, already answered
                player.sendSystemMessage(PlayerText.of("message.storynpcs.bank.stored", held.getCount(),
                        held.getHoverName()).withStyle(ChatFormatting.GREEN), true);
            }
            case "withdraw" -> {
                var withdrawal = service.withdrawFromBank(new com.storynpcs.service.BankOperationRequest(
                        "player", player.getUUID(), player.getUUID(), npcId,
                        com.storynpcs.service.BankOperationRequest.Action.WITHDRAW_STACK,
                        payload.tab(), payload.slot(), null, 0, payload.requestId(), -1, vaultOwner), bankRepo);
                if ("REPLAYED".equals(withdrawal.code())) {
                    player.sendSystemMessage(Component.translatable("message.storynpcs.withdrawal_already_applied_no_duplicate_item"), true);
                    break;
                }
                if (!withdrawal.accepted() || withdrawal.item() == null) {
                    player.sendSystemMessage(bankProblem(withdrawal.code()), true);
                    break;
                }
                player.sendSystemMessage(PlayerText.of("message.storynpcs.bank.taken", withdrawal.item().getCount(),
                        QuestText.item(withdrawal.item().getItemId())).withStyle(ChatFormatting.GREEN), true);
            }
            case "unlock_tab" -> {
                boolean ok = service.unlockBankTab(new com.storynpcs.service.BankOperationRequest(
                        "player", player.getUUID(), player.getUUID(), npcId,
                        com.storynpcs.service.BankOperationRequest.Action.UNLOCK_TAB,
                        payload.tab(), -1, null, 0, payload.requestId(), -1, vaultOwner), bankRepo, banker)
                        .applied();
                if (!ok) {
                    var missing = com.storynpcs.item.Payment.missing(player, banker.getTabUpgradeItem(),
                            banker.getTabUpgradeCost());
                    player.sendSystemMessage(missing.map(text -> text.withStyle(ChatFormatting.RED)).orElseGet(() ->
                            Component.translatable("message.storynpcs.tab_unlock_failed_max_tabs_reached")), true);
                    break;
                }
                player.sendSystemMessage(Component.translatableEscape("message.storynpcs.unlocked_a_new_vault_tab_in", banker.getBankName()), true);
            }
            default -> player.sendSystemMessage(Component.translatable("message.storynpcs.unknown_bank_action"), true);
            }
            sendBankOpen(player, npc, payload.requestId()); // refresh vault view
        } catch (RuntimeException failure) {
            // Same fail-closed boundary as the trade handler: a malformed or
            // stale packet must never escape onto the server thread.
            System.err.println("Error processing bank action for player " + player.getName().getString()
                    + ": " + failure.getMessage());
            player.sendSystemMessage(Component.translatable("message.storynpcs.bank_action_could_not_be_processed"), true);
        }
    }

}

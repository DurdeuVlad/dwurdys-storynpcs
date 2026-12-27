package com.storynpcs.client;

import com.storynpcs.client.gui.animation.AnimationsScreen;
import com.storynpcs.client.gui.animation.AnimatorScreen;
import com.storynpcs.client.gui.ChildScreen;
import com.storynpcs.client.gui.DialogueEditorScreen;
import com.storynpcs.client.cutscene.CutsceneView;
import com.storynpcs.client.gui.DialogueScreen;
import com.storynpcs.client.gui.NpcEditorScreen;
import com.storynpcs.client.gui.WorldFormScreen;
import com.storynpcs.client.gui.HistoryScreen;
import com.storynpcs.client.gui.WorldScreen;
import com.storynpcs.client.render.StoryNpcRenderer;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.network.ClientboundDialogueEditorOpenPayload;
import com.storynpcs.network.ClientboundDialogueOpenPayload;
import com.storynpcs.network.ClientboundNpcEditorOpenPayload;
import com.storynpcs.network.ClientboundNpcSaveResultPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

public final class StoryNpcsClient {

    private StoryNpcsClient() {}

    /** Client-only wiring: renderers, quest tracker, keys, settings screen. */
    public static void init(net.neoforged.bus.api.IEventBus modBus, net.neoforged.fml.ModContainer container) {
        modBus.addListener(StoryNpcsClient::registerRenderers);
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent event) ->
                com.storynpcs.client.gui.SkinModelRenderer.register(event));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent event) -> {
            com.storynpcs.client.gui.SkinModelRenderer.register(event);
            com.storynpcs.client.boss.BossWarnings.register(event);
        });
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) -> event.register(
                com.storynpcs.block.BenchMenu.type(), com.storynpcs.client.gui.BenchScreen::new));
        modBus.addListener(StoryNpcsKeys::register);
        modBus.addListener(com.storynpcs.client.title.TitlePlates::register);
        modBus.addListener((net.neoforged.neoforge.client.event.AddClientReloadListenersEvent event) ->
                event.addListener(net.minecraft.resources.Identifier.fromNamespaceAndPath(
                        com.storynpcs.StoryNpcs.MOD_ID, "npc_skins"),
                        (net.minecraft.server.packs.resources.ResourceManagerReloadListener)
                        manager -> com.storynpcs.client.render.NpcSkins.clear()));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) ->
                event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.BOSS_OVERLAY,
                        net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                com.storynpcs.StoryNpcs.MOD_ID, "quest_tracker"),
                        new com.storynpcs.client.hud.QuestTrackerLayer()));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) ->
                event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.BOSS_OVERLAY,
                        net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                com.storynpcs.StoryNpcs.MOD_ID, "party"),
                        new com.storynpcs.client.hud.PartyLayer()));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) ->
                event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.BOSS_OVERLAY,
                        net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                com.storynpcs.StoryNpcs.MOD_ID, "region_name"),
                        new com.storynpcs.client.hud.RegionNameLayer()));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) ->
                event.registerAboveAll(net.minecraft.resources.Identifier.fromNamespaceAndPath(
                        com.storynpcs.StoryNpcs.MOD_ID, "fade"), new com.storynpcs.client.hud.FadeLayer()));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) ->
                event.registerBelow(net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                com.storynpcs.StoryNpcs.MOD_ID, "fade"),
                        net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                com.storynpcs.StoryNpcs.MOD_ID, "cutscene"),
                        new com.storynpcs.client.cutscene.CutsceneLayer()));
        com.storynpcs.client.cutscene.CutsceneView.register(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        com.storynpcs.client.site.SiteLight.register(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) ->
                event.registerAboveAll(net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                com.storynpcs.StoryNpcs.MOD_ID, "check_roll"),
                        (graphics, delta) -> {
                            if (Minecraft.getInstance().screen == null) com.storynpcs.client.check.CheckRollView.drawAlone(graphics);
                        }));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ScreenEvent.Render.Post event) ->
                        com.storynpcs.client.check.CheckRollView.drawAlone(event.getGuiGraphics()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                com.storynpcs.client.region.RegionOutlines::onSubmitGeometry);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(StoryNpcsKeys::onClientTick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(UpgradeNames::onTooltip);
        NpcMusic.register(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                com.storynpcs.client.render.NpcSpeechBubbles::onSubmitGeometry);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                com.storynpcs.client.boss.BossWarnings::onSubmitGeometry);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingIn event) -> {
                    var mod = com.storynpcs.StoryNpcsAccess.mod(event.getPlayer().level());
                    if (mod != null) {
                        mod.getQuestHud().clear();
                        mod.getPartyHud().set(java.util.List.of());
                        mod.getLevelHud().set(0);
                        mod.getAnimationLibrary().clear();
                        mod.getUpgradeBonus().received(null);
                    }
                    com.storynpcs.client.hud.RegionNameLayer.clear();
                    com.storynpcs.client.region.RegionOutlines.clear();
                    com.storynpcs.client.title.TitlePlates.clear();
                    com.storynpcs.client.hud.FadeLayer.clear();
                    com.storynpcs.client.cutscene.CutsceneView.clear();
                    com.storynpcs.client.render.NpcSkins.clear();
                    com.storynpcs.client.render.PaintedSkins.clear();
                    com.storynpcs.client.render.NpcSpeechBubbles.clear();
                    com.storynpcs.client.boss.BossWarnings.clear();
                });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ClientTickEvent.Post event) -> openRewardChoice());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ClientChatReceivedEvent.System event) -> {
                    if (event.isOverlay() && Minecraft.getInstance().screen
                            instanceof com.storynpcs.client.ui.UiScreen open) {
                        open.showNotice(event.getMessage());
                    }
                });
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT, StoryNpcsClientConfig.SPEC);
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                (net.neoforged.neoforge.client.gui.IConfigScreenFactory)
                        net.neoforged.neoforge.client.gui.ConfigurationScreen::new);
    }

    public static void updateQuestTracker(com.storynpcs.network.ClientboundQuestTrackerPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        var mod = mc.level == null ? null : com.storynpcs.StoryNpcsAccess.mod(mc.level);
        if (mod != null) mod.getQuestHud().set(payload.entries(), payload.marks());
    }

    public static void updateQuestGuide(com.storynpcs.network.ClientboundQuestGuidePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        var mod = mc.level == null ? null : com.storynpcs.StoryNpcsAccess.mod(mc.level);
        if (mod != null) mod.getQuestHud().setGuide(payload.guide());
    }

    /** What the levels of gear are worth now. In single player the settings themselves are at hand. */
    public static void updateUpgradeRules(com.storynpcs.network.ClientboundUpgradeRulesPayload payload) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        var mod = mc.level == null ? null : com.storynpcs.StoryNpcsAccess.mod(mc.level);
        if (mod != null && !mc.hasSingleplayerServer()) mod.getUpgradeBonus().received(payload.rules());
    }

    public static void updateLevel(com.storynpcs.network.ClientboundPlayerLevelPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        var mod = mc.level == null ? null : com.storynpcs.StoryNpcsAccess.mod(mc.level);
        if (mod != null) mod.getLevelHud().set(payload.level());
    }

    public static void showRanking(com.storynpcs.network.ClientboundRankingPayload payload) {
        Minecraft.getInstance().setScreen(new com.storynpcs.client.gui.player.RankingScreen(payload));
    }

    public static void updateParty(com.storynpcs.network.ClientboundPartyPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        var mod = mc.level == null ? null : com.storynpcs.StoryNpcsAccess.mod(mc.level);
        if (mod == null) return;
        var before = mod.getPartyHud().members();
        mod.getPartyHud().set(payload.members());
        if (mc.screen instanceof com.storynpcs.client.gui.player.PlayerPartyScreen open) {
            open.onPartyChanged(before, payload.members());
        }
    }

    public static void offerRewards(com.storynpcs.network.ClientboundRewardChoicePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        var mod = mc.level == null ? null : com.storynpcs.StoryNpcsAccess.mod(mc.level);
        if (mod != null) mod.getQuestHud().offer(payload);
    }

    public static void showBoard(com.storynpcs.network.ClientboundBoardPayload payload) {
        var view = payload.view();
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof com.storynpcs.client.gui.player.BoardScreen open && open.shows(view.id())) open.update(view);
        else if (payload.opens()) mc.setScreen(new com.storynpcs.client.gui.player.BoardScreen(view));
    }

    public static void showDungeon(com.storynpcs.network.ClientboundDungeonPayload payload) {
        var view = payload.view();
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof com.storynpcs.client.gui.player.DungeonScreen open && open.shows(view.id())) open.update(view);
        else if (payload.opens()) {
            var opened = new com.storynpcs.client.gui.player.DungeonScreen(view);
            mc.setScreen(mc.screen instanceof com.storynpcs.client.gui.player.PlayerQuestLogScreen log ? opened.openedFrom(log) : opened);
        }
    }

    public static void showAuction(com.storynpcs.network.ClientboundAuctionPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (payload.rules().isPresent()) {
            if (mc.screen instanceof com.storynpcs.client.gui.player.AuctionScreen old) old.isReplaced();
            mc.setScreen(new com.storynpcs.client.gui.player.AuctionScreen(payload.rules().get(), payload.entries()));
        } else if (mc.screen instanceof com.storynpcs.client.gui.player.AuctionScreen open) {
            open.update(payload.entries(), payload.gone());
        }
    }

    /** A choice that came while another window was open waits until that one is closed. */
    private static void openRewardChoice() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || isBusy(mc.screen) || mc.player == null || !mc.player.isAlive()) return;
        var mod = com.storynpcs.StoryNpcsAccess.mod(mc.level);
        var choice = mod == null ? null : mod.getQuestHud().takeOffer();
        if (choice != null) mc.setScreen(new com.storynpcs.client.gui.player.PickRewardScreen(choice));
    }

    /** The link to a choice is in the chat, which stays open after a click on it. Only what somebody types there is kept. */
    private static boolean isBusy(net.minecraft.client.gui.screens.Screen screen) {
        return screen != null && !(screen instanceof net.minecraft.client.gui.screens.ChatScreen
                && screen.children().stream().noneMatch(child ->
                        child instanceof net.minecraft.client.gui.components.EditBox box && !box.getValue().isEmpty()));
    }

    /** The animations of the world; null while this client is in none. */
    public static com.storynpcs.domain.animation.AnimationLibrary animations() {
        var level = Minecraft.getInstance().level;
        var mod = level == null ? null : com.storynpcs.StoryNpcsAccess.mod(level);
        return mod == null ? null : mod.getAnimationLibrary();
    }

    public static void updateAnimations(com.storynpcs.network.ClientboundAnimationsPayload payload) {
        var library = animations();
        if (library == null) return;
        if (payload.first()) library.clear();
        var entries = new java.util.ArrayList<com.storynpcs.domain.animation.AnimationLibrary.Entry>();
        for (var entry : payload.entries()) {
            com.storynpcs.domain.animation.NpcAnimationSerde.fromJson(entry.json()).ifPresent(animation -> entries.add(
                    new com.storynpcs.domain.animation.AnimationLibrary.Entry(animation, entry.revision())));
        }
        library.add(entries);
        if (Minecraft.getInstance().screen instanceof AnimationsScreen screen) screen.refresh();
    }

    public static void openAnimations(com.storynpcs.network.ClientboundAnimationEditorPayload payload) {
        var library = animations();
        if (library == null) return;
        AnimationsScreen all = new AnimationsScreen(null, null);
        var id = payload.animationId().isEmpty() ? null
                : com.storynpcs.domain.common.NamespacedId.of(payload.animationId());
        Minecraft.getInstance().setScreen(library.isOwn(id) ? all.editor(id) : all);
    }

    public static void handleAnimationSaveResult(com.storynpcs.network.ClientboundAnimationSaveResultPayload payload) {
        if (Minecraft.getInstance().screen instanceof AnimatorScreen editor) {
            editor.onSaveResult(payload.requestId(), payload.success(), payload.message(), payload.revision());
        }
    }

    public static void showQuestToast(com.storynpcs.network.ClientboundQuestToastPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (!StoryNpcsClientConfig.SHOW_TOASTS.get()) return;
        mc.getToastManager().addToast(new com.storynpcs.client.hud.QuestToast(payload.kind(), payload.title()));
        mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                switch (payload.kind()) {
                    case STARTED -> net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN;
                    case COMPLETED -> net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP;
                    case FAILED -> net.minecraft.sounds.SoundEvents.VILLAGER_NO;
                }, 1.0F, 0.6F));
    }

    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        com.storynpcs.client.render.StoryBlockRenderer.register(event);
        event.registerEntityRenderer(StoryNpcRegistry.STORY_NPC.get(), StoryNpcRenderer::new);
        event.registerEntityRenderer(StoryNpcRegistry.NPC_PROJECTILE.get(),
                com.storynpcs.client.render.NpcProjectileRenderer::new);
        event.registerEntityRenderer(StoryNpcRegistry.NPC_CHAIR_MOUNT.get(),
                net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(StoryNpcRegistry.NPC_FAKE_LIVING.get(),
                com.storynpcs.client.render.FakeLivingRenderer::new);
    }

    /** Opens the NBT book viewer/editor when the server sends the open payload (#148). */
    public static void openNbtBook(com.storynpcs.network.ClientboundNbtBookOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            // A post-edit refresh must update the open screen, not replace it —
            // replacing would drop scroll position and the in-flight edit row.
            if (mc.screen instanceof com.storynpcs.client.gui.NbtBookScreen open
                    && open.matches(payload.entityId(), payload.sessionId())) {
                open.updateEntries(payload.entriesJson());
                return;
            }
            mc.setScreen(new com.storynpcs.client.gui.NbtBookScreen(
                    payload.entityId(), payload.displayName(), payload.entriesJson(),
                    payload.canEdit(), payload.sessionId()));
        });
    }

    /** Goes through the same queue as the line that comes after it, so that this one finds the dice. */
    public static void showCheckRoll(com.storynpcs.service.CheckRoll roll) {
        Minecraft.getInstance().execute(() -> com.storynpcs.client.check.CheckRollView.start(roll));
    }

    public static void openDialogue(ClientboundDialogueOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            DialogueScreen screen = DialogueScreen.create(
                    payload.dialogueId(),
                    payload.nodeId(),
                    payload.text(),
                    payload.sound(),
                    payload.options(),
                    payload.isTerminal(),
                    payload.npcName(),
                    payload.optionHints(),
                    payload.sessionId(),
                    payload.optionTokens(),
                    payload.optionChecks(),
                    com.storynpcs.client.check.CheckRollView.take()
            );
            if (!CutsceneView.keepForLater(screen)) mc.setScreen(screen);
        });
    }

    /**
     * VULN-49: Opens the dialogue editor GUI when the server sends ClientboundDialogueEditorOpenPayload.
     * The payload carries the full graph as JSON — the client has no registry on dedicated servers.
     * Save sends the exported graph back to the server for validation + atomic YAML persistence.
     */
    public static void openDialogueEditor(ClientboundDialogueEditorOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            var graph = com.storynpcs.domain.dialogue.DialogueGraphSerde.fromJson(payload.graphJson()).orElse(null);
            if (graph == null) {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.translatable("gui.storynpcs.story_npcs_client.warning_server_sent_no_graph_data"));
                }
                return;
            }
            long[] expectedRevision = {payload.revision()};
            PayloadBoundRequestId requestIds = new PayloadBoundRequestId();
            var model = new com.storynpcs.editor.DialogueEditorScreenModel(graph, g -> {
                String submittedJson = com.storynpcs.domain.dialogue.DialogueGraphSerde.toJson(g);
                net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                        new com.storynpcs.network.ServerboundDialogueSavePayload(
                                payload.dialogueId(), submittedJson, expectedRevision[0],
                                requestIds.forPayload(submittedJson)));
            });
            var form = new com.storynpcs.editor.dialogue.DialogueForm(model,
                    com.storynpcs.editor.form.EditorCatalog.fromJson(payload.catalogJson()));
            NpcEditorScreen npcEditor = ChildScreen.find(NpcEditorScreen.class, mc.screen);
            mc.setScreen(new DialogueEditorScreen(form, expectedRevision, requestIds,
                    npcEditor != null ? npcEditor : openWorldScreen()));
        });
    }

    /**
     * Applies the server's save verdict to the open editor (status bar) so the UI
     * reflects what actually happened instead of a local "saved" assumption.
     */
    public static void handleDialogueSaveResult(com.storynpcs.network.ClientboundDialogueSaveResultPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            DialogueEditorScreen editor = ChildScreen.find(DialogueEditorScreen.class, mc.screen);
            if (editor != null) {
                editor.onSaveResult(payload.requestId(), payload.success(), payload.message(),
                        payload.revision());
            }
        });
    }

    public static void openNpcEditor(ClientboundNpcEditorOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            var defOpt = NpcDefinitionSerde.fromJson(payload.npcJson());
            if (defOpt.isPresent()) {
                var catalog = com.storynpcs.editor.form.EditorCatalog.fromJson(payload.catalogJson());
                mc.setScreen(payload.created()
                        ? new com.storynpcs.client.gui.NpcStarterScreen(defOpt.get(), payload.revision(), catalog)
                                .openedFrom(openWorldScreen())
                        : new NpcEditorScreen(new com.storynpcs.editor.npc.NpcEditSession(
                                defOpt.get(), payload.revision(), catalog)).openedFrom(openWorldScreen()));
            } else {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.translatable("gui.storynpcs.story_npcs_client.failed_to_parse_npc_data_for"));
                }
            }
        });
    }

    public static void handleNpcSaveResult(ClientboundNpcSaveResultPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            NpcEditorScreen editor = ChildScreen.find(NpcEditorScreen.class, mc.screen);
            if (editor != null) {
                editor.onSaveResult(payload.requestId(), payload.success(), payload.message(),
                        payload.revision());
            } else if (ChildScreen.find(com.storynpcs.client.gui.SkinEditorScreen.class, mc.screen)
                    instanceof com.storynpcs.client.gui.SkinEditorScreen skinEditor) {
                skinEditor.onSaveResult(payload.requestId(), payload.success(), payload.message(),
                        payload.revision());
            } else if (mc.screen instanceof com.storynpcs.client.gui.NpcRulesScreen rulesEditor) {
                rulesEditor.onSaveResult(payload.requestId(), payload.success(), payload.message(),
                        payload.revision());
            } else if (mc.screen instanceof com.storynpcs.client.gui.NpcEquipmentScreen equipmentEditor) {
                equipmentEditor.onSaveResult(payload.requestId(), payload.success(), payload.message(),
                        payload.revision());
            } else if (mc.screen instanceof com.storynpcs.client.gui.TraderBankerAdminScreen traderEditor) {
                traderEditor.onSaveResult(payload.requestId(), payload.success(), payload.message(),
                        payload.revision());
            }
        });
    }

    public static void openBlockEditor(com.storynpcs.network.ClientboundBlockEditorOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.setScreen(new com.storynpcs.client.gui.BlockEditorScreen(payload.pos(),
                new com.storynpcs.editor.block.BlockForm(payload.kind(), payload.json(), payload.status(),
                        com.storynpcs.editor.form.EditorCatalog.fromJson(payload.catalogJson())))));
    }

    public static void handleBlockEditResult(com.storynpcs.network.ClientboundBlockEditResultPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            var editor = ChildScreen.find(com.storynpcs.client.gui.BlockEditorScreen.class, mc.screen);
            if (editor != null) editor.onResult(payload);
        });
    }

    public static void showBenchRecipes(com.storynpcs.network.ClientboundBenchRecipesPayload payload) {
        if (Minecraft.getInstance().screen instanceof com.storynpcs.client.gui.BenchScreen bench) {
            bench.show(payload);
        }
    }

    public static void openQuestEditor(com.storynpcs.network.ClientboundQuestEditorOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            java.util.List<com.storynpcs.domain.quest.Quest> quests =
                    com.storynpcs.domain.quest.QuestSerde.fromJsonList(payload.questsJson());
            mc.setScreen(new com.storynpcs.client.gui.QuestEditorScreen(quests, payload.questId(),
                    payload.revision(), com.storynpcs.editor.EditorRevisions.parse(payload.revisionsJson()),
                    com.storynpcs.editor.form.EditorCatalog.fromJson(payload.catalogJson())).openedFrom(openWorldScreen()));
        });
    }

    public static void handleQuestSaveResult(com.storynpcs.network.ClientboundQuestSaveResultPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            var editor = ChildScreen.find(com.storynpcs.client.gui.QuestEditorScreen.class, mc.screen);
            if (editor != null) {
                editor.onSaveResult(payload.requestId(), payload.success(), payload.message(),
                        com.storynpcs.domain.quest.QuestSerde.fromJsonList(payload.questsJson()),
                        payload.revision());
            }
        });
    }

    public static void openFactionEditor(com.storynpcs.network.ClientboundFactionEditorOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            java.util.List<com.storynpcs.domain.faction.Faction> factions =
                    com.storynpcs.domain.faction.FactionSerde.fromJsonList(payload.factionsJson());
            mc.setScreen(new com.storynpcs.client.gui.FactionEditorScreen(factions, payload.factionId(),
                    payload.revision(), com.storynpcs.editor.EditorRevisions.parse(payload.revisionsJson())).openedFrom(openWorldScreen()));
        });
    }

    public static void handleFactionSaveResult(com.storynpcs.network.ClientboundFactionSaveResultPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.screen instanceof com.storynpcs.client.gui.FactionEditorScreen editor) {
                editor.onSaveResult(payload.requestId(), payload.success(), payload.message(),
                        com.storynpcs.domain.faction.FactionSerde.fromJsonList(payload.factionsJson()),
                        payload.revision());
            }
        });
    }

    /** Opens the trade screen for a trader-role NPC (server pushes role + faction scores as JSON). */
    public static void openTrade(com.storynpcs.network.ClientboundTradeOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            var trader = com.storynpcs.domain.role.RoleSerde.traderFromJson(payload.traderJson()).orElse(null);
            var scores = com.storynpcs.domain.role.RoleSerde.scoresFromJson(payload.factionScoresJson());
            if (trader == null) {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.translatable("gui.storynpcs.story_npcs_client.failed_to_parse_trader_data"));
                }
                return;
            }
            // Refresh contract (#201/#204): a re-issued trade view for the
            // open screen updates it in place — scroll and selection survive
            // a buy, and the pending action is acknowledged.
            if (mc.screen instanceof com.storynpcs.client.gui.NpcTradeScreen open
                    && open.matches(payload.sessionId())) {
                open.updateView(trader, scores, payload.requestId());
                return;
            }
            mc.setScreen(new com.storynpcs.client.gui.NpcTradeScreen(
                    payload.npcId(), payload.npcName(), trader, scores, payload.sessionId()));
        });
    }

    /**
     * Opens a player-facing panel (issue #150). The payload's {@code panel}
     * discriminator selects the screen; the view JSON deserializes into the
     * matching {@code PlayerPanels} record. Unknown panels fail closed.
     */
    public static void openPlayerPanel(
            com.storynpcs.network.ClientboundPlayerPanelPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            // Refresh contract (issue #201): a re-issued mail view for an
            // already-open screen updates it in place — scroll, selection,
            // and compose state survive; pending actions are acknowledged.
            if (com.storynpcs.service.PlayerPanelViews.PANEL_MAIL.equals(payload.panel())
                    && mc.screen instanceof com.storynpcs.client.gui.player.PlayerMailScreen open
                    && open.matches(payload.sessionId())) {
                com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                com.storynpcs.domain.panel.PlayerPanels.MailView.class)
                        .ifPresent(v -> open.updateView(v, payload.requestId()));
                return;
            }
            if (com.storynpcs.service.PlayerPanelViews.PANEL_QUEST_LOG.equals(payload.panel())
                    && mc.screen instanceof com.storynpcs.client.gui.player.PlayerQuestLogScreen open) {
                com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                com.storynpcs.domain.panel.PlayerPanels.QuestLogView.class)
                        .ifPresent(v -> open.updateView(v, payload.sessionId()));
                return;
            }
            net.minecraft.client.gui.screens.Screen screen = switch (payload.panel()) {
                case com.storynpcs.service.PlayerPanelViews.PANEL_QUEST_LOG ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.QuestLogView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerQuestLogScreen(
                                                v, payload.sessionId()))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_FACTIONS ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.FactionPanelView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerFactionPanelScreen(
                                                v, payload.sessionId()))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_MAIL ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.MailView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerMailScreen(
                                                v, payload.sessionId()))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_TRANSPORT ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.TransportView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerTransportScreen(
                                                v, payload.sessionId()))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_COMPANIONS ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.CompanionView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerCompanionScreen(
                                                v, payload.sessionId()))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_PARTY ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.PartyView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerPartyScreen(
                                                v, payload.sessionId()))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_FOLLOWER_HIRE ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.HireView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerFollowerHireScreen(
                                                v, payload.sessionId()))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_TRAINER ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.TrainerView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerTrainerScreen(
                                                v, payload.sessionId(), mc.screen))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_BLACKSMITH ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.SmithView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerSmithScreen(
                                                v, payload.sessionId(), mc.screen))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_ACHIEVEMENTS ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.AchievementView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerAchievementsScreen(
                                                v, payload.sessionId()))
                                .orElse(null);
                case com.storynpcs.service.PlayerPanelViews.PANEL_CARPENTRY ->
                        com.storynpcs.domain.role.RoleSerde.fromJson(payload.viewJson(),
                                        com.storynpcs.domain.panel.PlayerPanels.CarpentryView.class)
                                .<net.minecraft.client.gui.screens.Screen>map(v ->
                                        new com.storynpcs.client.gui.player.PlayerCarpentryScreen(
                                                v, payload.sessionId()))
                                .orElse(null);
                default -> null;
            };
            if (screen == null) {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.translatable("gui.storynpcs.story_npcs_client.panel_data_could_not_be_read"));
                }
                return;
            }
            mc.setScreen(screen);
        });
    }

    /**
     * Opens an authored custom-GUI layout (issue #150). The layout JSON
     * deserializes through the authored schema; a malformed layout fails
     * closed with a chat notice rather than rendering a partial tree.
     */
    public static void openCustomGui(
            com.storynpcs.network.ClientboundCustomGuiOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            var layout = com.storynpcs.domain.role.RoleSerde.fromJson(payload.layoutJson(),
                            com.storynpcs.creator.gui.CustomGuiLayout.class)
                    .orElse(null);
            if (layout == null || layout.getRoot() == null) {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.translatable("gui.storynpcs.story_npcs_client.custom_gui_layout_could_not_be"));
                }
                return;
            }
            mc.setScreen(new com.storynpcs.client.gui.player.CustomGuiScreen(
                    layout, payload.sessionId()));
        });
    }

    /** Opens the bank screen for a banker-role NPC (server pushes role + the player's vault as JSON). */
    public static void openBank(com.storynpcs.network.ClientboundBankOpenPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            var banker = com.storynpcs.domain.role.RoleSerde.bankerFromJson(payload.bankerJson()).orElse(null);
            var vault = com.storynpcs.domain.role.RoleSerde.vaultFromJson(payload.vaultJson()).orElse(null);
            if (banker == null || vault == null) {
                if (mc.player != null) {
                    mc.player.sendSystemMessage(Component.translatable("gui.storynpcs.story_npcs_client.failed_to_parse_bank_data"));
                }
                return;
            }
            if (mc.screen instanceof com.storynpcs.client.gui.NpcBankScreen open
                    && open.matches(payload.sessionId())) {
                open.updateView(banker, vault, payload.requestId());
                return;
            }
            mc.setScreen(new com.storynpcs.client.gui.NpcBankScreen(
                    payload.npcId(), banker, vault, payload.sessionId()));
        });
    }

    /** Opens the screen that lists everything StoryNPCs has in this world. */
    public static void openHub(java.util.List<com.storynpcs.editor.world.WorldSection> sections) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.setScreen(new WorldScreen(sections)));
    }

    public static void showWorldList(com.storynpcs.network.ClientboundWorldListPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            WorldScreen world = ChildScreen.find(WorldScreen.class, mc.screen);
            if (world != null) world.showList(payload);
        });
    }

    public static void openWorldEntry(com.storynpcs.network.ClientboundWorldEntryPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            // Whoever closed the screen in the meantime does not want it back.
            if (payload.byItself()) WorldFormScreen.open(payload, null);
            else if (mc.screen instanceof WorldScreen world) WorldFormScreen.open(payload, world);
        });
    }

    public static void handleWorldResult(com.storynpcs.network.ClientboundWorldResultPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            WorldFormScreen form = ChildScreen.find(WorldFormScreen.class, mc.screen);
            WorldScreen world = ChildScreen.find(WorldScreen.class, mc.screen);
            if (mc.screen instanceof HistoryScreen history) history.onResult(payload);
            else if (form != null) form.onResult(payload);
            else if (world != null) world.onResult(payload);
        });
    }

    public static void showHistory(com.storynpcs.network.ClientboundHistoryPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.screen instanceof HistoryScreen history) {
                if (history.file().equals(payload.file())) history.update(payload);
            } else if (mc.screen instanceof WorldScreen world) {
                mc.setScreen(new HistoryScreen(payload, world));
            }
        });
    }

    public static void showComparison(com.storynpcs.network.ClientboundComparisonPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.screen instanceof HistoryScreen history) history.show(payload);
        });
    }

    /** The StoryNPCs screen when an editor was opened from there, to go back to; else null. */
    private static WorldScreen openWorldScreen() {
        return ChildScreen.find(WorldScreen.class, Minecraft.getInstance().screen);
    }

    public static void closeDialogue() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            CutsceneView.forgetTalk();
            if (mc.screen instanceof DialogueScreen) {
                mc.setScreen(null);
            }
        });
    }
}

package com.storynpcs;

import com.mojang.logging.LogUtils;
import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.command.StoryNpcsCommands;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.lifecycle.WorldLifecycleHandler;
import com.storynpcs.network.StoryNpcsNetwork;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.runtime.actor.ActorLifecycleService;
import com.storynpcs.runtime.actor.ActorProjectionRegistry;
import com.storynpcs.runtime.actor.ActorStateRepository;
import com.storynpcs.runtime.session.RuntimeSessionRegistry;
import com.storynpcs.domain.role.follower.FollowerGroup;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Mod(StoryNpcs.MOD_ID)
public class StoryNpcs {
    public static final String MOD_ID = "storynpcs";
    public static final Logger LOGGER = LogUtils.getLogger();

    private final DefinitionRegistry registry;
    private final YamlDefinitionLoader loader;
    private final EventPublisher eventPublisher;
    private final WorldLifecycleHandler lifecycleHandler;
    private ProgressionRepository progressionRepository;
    private com.storynpcs.persistence.BankRepository bankRepository;
    private com.storynpcs.persistence.TradeStateRepository tradeStateRepository;
    private StoryNpcsApplicationService applicationService;
    private ActorLifecycleService actorLifecycleService;
    private ActorStateRepository actorStateRepository;
    private final RuntimeSessionRegistry runtimeSessions;
    private final FollowerGroup followerGroup;
    private final Map<MinecraftServer, ActorLifecycleService> serverActorServices = new ConcurrentHashMap<>();
    private final Map<MinecraftServer, ActorStateRepository> serverActorRepositories = new ConcurrentHashMap<>();
    private final Map<MinecraftServer, RuntimeSessionRegistry> serverRuntimeSessions = new ConcurrentHashMap<>();
    private final Map<MinecraftServer, com.storynpcs.creator.gui.OverlaySession> serverOverlaySessions =
            new ConcurrentHashMap<>();

    private final Map<MinecraftServer, com.storynpcs.service.NameGenerationService>
            serverNameServices = new ConcurrentHashMap<>();
    private final Map<MinecraftServer, FollowerGroup> serverFollowerGroups = new ConcurrentHashMap<>();
    /** World-scoped quest-mail store; installed by the world lifecycle on open. */
    private volatile com.storynpcs.domain.quest.QuestMailStore questMailStore;
    private volatile com.storynpcs.domain.quest.TeamProgressionStore teamProgressionStore;
    /** World-scoped spawner ledger (P8-1); installed by the world lifecycle on open. */
    private volatile com.storynpcs.persistence.SpawnerRuntimeStore spawnerRuntimeStore;
    private volatile com.storynpcs.persistence.WorldToolBindingStore worldToolBindingStore;
    private volatile com.storynpcs.runtime.worldtool.WorldToolExecutor worldToolExecutor;
    /** P8-5 durable ledgers + runtime drivers — per-instance, never static. */
    private volatile com.storynpcs.persistence.SceneTimerStore sceneTimerStore;
    private volatile com.storynpcs.persistence.LinkedNpcStore linkedNpcStore;
    private final com.storynpcs.runtime.orchestration.TimerRuntime timerRuntime;
    private final com.storynpcs.runtime.orchestration.LinkedNpcRuntime linkedNpcRuntime;
    private final com.storynpcs.runtime.orchestration.SceneRuntime sceneRuntime;
    private final com.storynpcs.runtime.orchestration.NaturalSpawnRuntime naturalSpawnRuntime;
    /** Counts kills, items, places and talks towards quests. */
    private final com.storynpcs.runtime.quest.QuestWorldTracker questWorldTracker =
            new com.storynpcs.runtime.quest.QuestWorldTracker(this);
    /** What other mods know about players and can give them. */
    private final com.storynpcs.integration.Integrations integrations =
            new com.storynpcs.integration.Integrations(this::getQuestWorldTracker);
    /** Who plays together, and who gets what for a kill. */
    private final com.storynpcs.runtime.party.Parties parties = new com.storynpcs.runtime.party.Parties(this);
    private final com.storynpcs.runtime.boss.BossLog bossLog = new com.storynpcs.runtime.boss.BossLog(this);
    private final com.storynpcs.runtime.party.KillCredit killCredit =
            new com.storynpcs.runtime.party.KillCredit(this);
    private final com.storynpcs.runtime.party.PartyActions partyActions =
            new com.storynpcs.runtime.party.PartyActions(this);
    private final com.storynpcs.runtime.party.PartyWindow partyWindow =
            new com.storynpcs.runtime.party.PartyWindow(this);
    private final com.storynpcs.runtime.party.PartyFrames partyFrames =
            new com.storynpcs.runtime.party.PartyFrames(this);
    private final com.storynpcs.runtime.level.PlayerLevels playerLevels =
            new com.storynpcs.runtime.level.PlayerLevels(this);
    private final com.storynpcs.runtime.region.Regions regions = new com.storynpcs.runtime.region.Regions(this);
    private final com.storynpcs.runtime.region.RegionVisits regionVisits =
            new com.storynpcs.runtime.region.RegionVisits(this, regions);
    private final com.storynpcs.runtime.region.RegionShapes regionShapes =
            new com.storynpcs.runtime.region.RegionShapes(this);
    private final com.storynpcs.runtime.title.PlayerTitles playerTitles =
            new com.storynpcs.runtime.title.PlayerTitles(this);
    private final com.storynpcs.runtime.smith.UpgradeBonus upgradeBonus =
            new com.storynpcs.runtime.smith.UpgradeBonus();
    private final com.storynpcs.runtime.ranking.Rankings rankings =
            new com.storynpcs.runtime.ranking.Rankings(this);
    private final com.storynpcs.runtime.coin.Wallets wallets = new com.storynpcs.runtime.coin.Wallets(this);
    /** Client side: the level of this player. */
    private final com.storynpcs.runtime.level.LevelHudState levelHud =
            new com.storynpcs.runtime.level.LevelHudState();
    /** The placed blocks that are loaded now. */
    private final com.storynpcs.runtime.block.StoryBlockRuntime storyBlocks =
            new com.storynpcs.runtime.block.StoryBlockRuntime();
    /** Client side: what the on-screen quest tracker shows. */
    private final com.storynpcs.runtime.quest.QuestHudState questHud =
            new com.storynpcs.runtime.quest.QuestHudState();
    /** Client side: the other members of the party. */
    private final com.storynpcs.runtime.party.PartyHudState partyHud =
            new com.storynpcs.runtime.party.PartyHudState();
    /** Client: the animations of the server this client is on. */
    private final com.storynpcs.domain.animation.AnimationLibrary animationLibrary =
            new com.storynpcs.domain.animation.AnimationLibrary();
    private final com.storynpcs.network.AnimationSync animationSync = new com.storynpcs.network.AnimationSync(this);
    /** Bounded live runtime configuration (P9-4) — shared with the app service. */
    private final com.storynpcs.admin.RuntimeTunables runtimeTunables;
    /** Opens storynpcs-server.toml with each world; null in tests without the game. */
    private final com.storynpcs.config.SafeModConfig settingsFile;
    /** Keeps them and storynpcs-server.toml the same while a world is open. */
    private volatile com.storynpcs.config.TunableSettings tunableSettings;
    /** Bounded script dispatch host (P9-2) — per-instance, never static. */
    private final com.storynpcs.script.ScriptScheduler scriptScheduler;
    /** Sandboxed script runtime (P9-2) — built lazily once the service exists. */
    private volatile com.storynpcs.script.ScriptRuntime scriptRuntime;
    /** The script event bridge registers once per mod instance, not once per world. */
    private boolean scriptEventBridgeRegistered;
    /** Actor simulation-tier scheduler (P4-1) — per-instance, never static. */
    private final com.storynpcs.sim.SimulationScheduler simulationScheduler;
    /**
     * Bounded path-request queue (P4-2). Navigators submit immutable target
     * snapshots; {@link #drainPathRequests} executes a bounded count/time
     * budget per server tick on the server thread — no async world access.
     */
    private final com.storynpcs.sim.PathScheduler pathScheduler;
    /** Bounded schematic build executor (P8-2/#149) — per-instance, never static. */
    private final com.storynpcs.service.SchematicBuildService schematicBuildService;
    private final com.storynpcs.runtime.board.QuestBoards questBoards =
            new com.storynpcs.runtime.board.QuestBoards(this);
    private final com.storynpcs.runtime.site.Sites sites = new com.storynpcs.runtime.site.Sites(this);
    private final com.storynpcs.dungeon.Dungeons dungeons = new com.storynpcs.dungeon.Dungeons(this);
    private final com.storynpcs.runtime.auction.Auctions auctions = new com.storynpcs.runtime.auction.Auctions(this);
    private final com.storynpcs.runtime.routine.Routines routines = new com.storynpcs.runtime.routine.Routines(this::getRegistry);
    private final com.storynpcs.runtime.worldevent.WorldEvents worldEvents =
            new com.storynpcs.runtime.worldevent.WorldEvents(this);
    private final com.storynpcs.zone.Zones zones = new com.storynpcs.zone.Zones(this);
    /** Bounded template-spawner driver (P8-1) — per-instance, never static. */
    private final com.storynpcs.runtime.spawner.NpcSpawnerRuntime spawnerRuntime;
    /**
     * Squad target coordinators keyed {@code "dimension|factionId"} (P4-2).
     * Bounded by live faction count; entries with no live assignments are
     * reclaimed opportunistically so the map cannot grow unboundedly.
     */
    private final java.util.Map<String, com.storynpcs.sim.SquadCoordinator> squadCoordinators
            = new java.util.LinkedHashMap<>();
    /** Diagnostics from the most recent definitions load — surfaced to ops in-game on login. */
    private com.storynpcs.domain.common.ValidationResult lastLoadDiagnostics;

    /**
     * Test / headless constructor. The returned instance is self-contained —
     * callers hold the reference; nothing is published to any global channel.
     */
    private StoryNpcs(boolean testing) {
        this.settingsFile = null;
        this.registry = new DefinitionRegistry();
        this.loader = new YamlDefinitionLoader(registry);
        this.eventPublisher = new EventPublisher();
        this.lifecycleHandler = new WorldLifecycleHandler(this);
        this.actorLifecycleService = new ActorLifecycleService(
                new ActorProjectionRegistry("test"),
                eventPublisher
        );
        this.runtimeSessions = new RuntimeSessionRegistry();
        this.followerGroup = new FollowerGroup();
        this.runtimeTunables = new com.storynpcs.admin.RuntimeTunables();
        this.scriptScheduler = new com.storynpcs.script.ScriptScheduler(runtimeTunables.readOnlyView());
        var simTunables = new com.storynpcs.sim.SimulationTunables(runtimeTunables.readOnlyView());
        this.simulationScheduler = new com.storynpcs.sim.SimulationScheduler(
                simTunables::policy, simTunables::budgets);
        this.pathScheduler = new com.storynpcs.sim.PathScheduler();
        this.schematicBuildService = com.storynpcs.service.SchematicBuildService
                .create(runtimeTunables.readOnlyView());
        this.spawnerRuntime = new com.storynpcs.runtime.spawner.NpcSpawnerRuntime(
                () -> registry, this::getApplicationService, eventPublisher,
                () -> spawnerRuntimeStore);
        this.timerRuntime = new com.storynpcs.runtime.orchestration.TimerRuntime();
        this.linkedNpcRuntime = new com.storynpcs.runtime.orchestration.LinkedNpcRuntime();
        this.sceneRuntime = new com.storynpcs.runtime.orchestration.SceneRuntime(
                () -> registry, this::getApplicationService, () -> eventPublisher,
                new com.storynpcs.runtime.orchestration.Cutscenes(parties));
        this.naturalSpawnRuntime = new com.storynpcs.runtime.orchestration.NaturalSpawnRuntime(
                () -> registry, this::getApplicationService, () -> eventPublisher);
    }

    public static StoryNpcs createForTesting() {
        return new StoryNpcs(true);
    }

    public StoryNpcs() {
        IEventBus modEventBus = net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus();
        LOGGER.info("Dwurdy's StoryNPCs initializing...");
        // #125/ADR-008: the pinned script engine must resolve at boot — fail
        // loudly rather than degrade the script host silently (P9-2 consumes it).
        com.storynpcs.script.ScriptEnginePin.assertAvailable();

        this.registry = new DefinitionRegistry();
        this.loader = new YamlDefinitionLoader(registry);
        this.eventPublisher = new EventPublisher();
        this.lifecycleHandler = new WorldLifecycleHandler(this);
        this.actorLifecycleService = new ActorLifecycleService(
                new ActorProjectionRegistry("server-uninitialized"),
                eventPublisher
        );
        this.runtimeSessions = new RuntimeSessionRegistry();
        this.followerGroup = new FollowerGroup();
        this.runtimeTunables = new com.storynpcs.admin.RuntimeTunables();
        this.scriptScheduler = new com.storynpcs.script.ScriptScheduler(runtimeTunables.readOnlyView());
        var simTunables = new com.storynpcs.sim.SimulationTunables(runtimeTunables.readOnlyView());
        this.simulationScheduler = new com.storynpcs.sim.SimulationScheduler(
                simTunables::policy, simTunables::budgets);
        this.pathScheduler = new com.storynpcs.sim.PathScheduler();
        this.schematicBuildService = com.storynpcs.service.SchematicBuildService
                .create(runtimeTunables.readOnlyView());
        this.spawnerRuntime = new com.storynpcs.runtime.spawner.NpcSpawnerRuntime(
                () -> registry, this::getApplicationService, eventPublisher,
                () -> spawnerRuntimeStore);
        this.timerRuntime = new com.storynpcs.runtime.orchestration.TimerRuntime();
        this.linkedNpcRuntime = new com.storynpcs.runtime.orchestration.LinkedNpcRuntime();
        this.sceneRuntime = new com.storynpcs.runtime.orchestration.SceneRuntime(
                () -> registry, this::getApplicationService, () -> eventPublisher,
                new com.storynpcs.runtime.orchestration.Cutscenes(parties));
        this.naturalSpawnRuntime = new com.storynpcs.runtime.orchestration.NaturalSpawnRuntime(
                () -> registry, this::getApplicationService, () -> eventPublisher);

        StoryNpcRegistry.register(modEventBus);
        com.storynpcs.item.StoryNpcsItems.register(modEventBus);
        com.storynpcs.block.StoryBlocks.register(modEventBus);
        com.storynpcs.creator.recipe.AuthoredCraftingRecipe.SERIALIZERS.register(modEventBus);
        com.storynpcs.command.StoryNpcsArgumentTypes.register(modEventBus);
        modEventBus.addListener(StoryNpcsAttachments::register);
        StoryNpcsNetwork.register();
        this.settingsFile = com.storynpcs.config.SafeModConfig.register(
                net.minecraftforge.fml.config.ModConfig.Type.SERVER, com.storynpcs.config.ServerSettings.SPEC);
        modEventBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event) ->
                event.enqueueWork(com.storynpcs.entity.HealthLimit::raise));
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()) {
            com.storynpcs.client.StoryNpcsClient.init(modEventBus);
        }

        // Publish this instance onto every loaded level — server dimensions and
        // the client world — as a lookup handle. Consumers resolve the mod from
        // the lifecycle objects they already hold via StoryNpcsAccess; no
        // mutable static singleton exists.
        MinecraftForge.EVENT_BUS.addGenericListener(net.minecraft.world.level.Level.class, this::onAttachToLevel);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        MinecraftForge.EVENT_BUS.addListener(com.storynpcs.permission.Right::register);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,
                com.storynpcs.permission.Right::onLogin);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,
                com.storynpcs.permission.Right::onRespawn);
        MinecraftForge.EVENT_BUS.addListener(lifecycleHandler::onServerAboutToStart);
        MinecraftForge.EVENT_BUS.addListener(lifecycleHandler::onServerStarted);
        MinecraftForge.EVENT_BUS.addListener(lifecycleHandler::onServerStopping);
        MinecraftForge.EVENT_BUS.addListener(lifecycleHandler::onServerStopped);
        MinecraftForge.EVENT_BUS.addListener(lifecycleHandler::onPlayerLoggedIn);
        MinecraftForge.EVENT_BUS.addListener(lifecycleHandler::onPlayerLoggedOut);
        MinecraftForge.EVENT_BUS.addListener(lifecycleHandler::onLevelSave); // VULN-53: save on world auto-save
        MinecraftForge.EVENT_BUS.addListener(lifecycleHandler::onEntityJoinLevel);
        MinecraftForge.EVENT_BUS.addListener(lifecycleHandler::onTravel);
        MinecraftForge.EVENT_BUS.addListener(spawnerRuntime::onEntityLeaveLevel);
        MinecraftForge.EVENT_BUS.addListener(spawnerRuntime::onEntityJoinLevel);
        MinecraftForge.EVENT_BUS.addListener(spawnerRuntime::onLevelSave);
        MinecraftForge.EVENT_BUS.addListener(this::onLinkedNpcLeave);
        MinecraftForge.EVENT_BUS.addListener(com.storynpcs.ai.combat.WitnessProtectionManager::onLivingDamage);
        MinecraftForge.EVENT_BUS.addListener(com.storynpcs.ai.combat.WitnessProtectionManager::onLivingDeath);
        MinecraftForge.EVENT_BUS.addListener(com.storynpcs.entity.StoryNpcHitboxHandler::onEntitySize);
        MinecraftForge.EVENT_BUS.addListener(com.storynpcs.entity.StoryNpcEntity::onLivingKnockback);
        MinecraftForge.EVENT_BUS.addListener(this::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,
                questWorldTracker::onLivingDeath);
        MinecraftForge.EVENT_BUS.addListener(questWorldTracker::onPlayerLogout);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) ->
                questBoards.forget(event.getEntity().getUUID()));
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) ->
                auctions.forget(event.getEntity().getUUID()));
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, questWorldTracker::onFished);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, questWorldTracker::onUseBlock);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, killCredit::onDamage);
        MinecraftForge.EVENT_BUS.addListener(com.storynpcs.runtime.boss.BossDamage::onAttack);
        MinecraftForge.EVENT_BUS.addListener(com.storynpcs.runtime.boss.BossDamage::onHurt);
        MinecraftForge.EVENT_BUS.addListener(com.storynpcs.runtime.boss.BossDamage::onDamage);
        MinecraftForge.EVENT_BUS.addListener(killCredit::onEffect);
        MinecraftForge.EVENT_BUS.addListener(killCredit::onPotionHit);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOW, partyActions::onPlayerClicked);
        MinecraftForge.EVENT_BUS.addListener(partyFrames::onPlayerLogout);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, playerLevels::onExperience);
        MinecraftForge.EVENT_BUS.addListener(playerLevels::onPlayerLogout);
        new com.storynpcs.runtime.region.RegionGuard(regions).register(MinecraftForge.EVENT_BUS);
        MinecraftForge.EVENT_BUS.addListener(regionVisits::onRespawn);
        MinecraftForge.EVENT_BUS.addListener(regionVisits::onPlayerLogout);
        MinecraftForge.EVENT_BUS.addListener(regionShapes::onPlayerLogout);
        upgradeBonus.register(MinecraftForge.EVENT_BUS);
        playerTitles.register(MinecraftForge.EVENT_BUS);
        MinecraftForge.EVENT_BUS.addListener(bossLog::onPickup);
        eventPublisher.register(playerTitles::onStoryEvent);
        eventPublisher.register(questWorldTracker::onStoryEvent);
        questWorldTracker.guide().register(MinecraftForge.EVENT_BUS);
        storyBlocks.register(MinecraftForge.EVENT_BUS);
        worldEvents.register(MinecraftForge.EVENT_BUS);
        sceneRuntime.cutscenes().register(MinecraftForge.EVENT_BUS);
        dungeons.register(MinecraftForge.EVENT_BUS);
        new com.storynpcs.runtime.site.SiteGuard(sites).register(MinecraftForge.EVENT_BUS);
        wallets.register(MinecraftForge.EVENT_BUS);
    }

    /**
     * Server tick driver: per-tick script budget window (P9-2) plus the
     * simulation-tier evaluation pass (P4-1), once per second of overworld
     * game time. Tier
     * evaluation runs in this driver — once per pass — so per-entity ticks
     * only consult the resolved capability gates instead of re-scanning the
     * actor set.
     */
    private void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        if (settingsFile.tick()) applySettings();
        scriptScheduler.beginTick();
        MinecraftServer server = event.getServer();
        // P9-2: due script timers dispatch inside this tick's aggregate window.
        var scripts = scriptRuntime;
        if (scripts != null) {
            scripts.tick(server.overworld().getGameTime());
        }
        schematicBuildService.tick();
        zones.tick(server);
        spawnerRuntime.tick(server);
        com.storynpcs.runtime.ImportedNpcs.tick(server);
        com.storynpcs.runtime.ImportedBlocks.tick(server);
        // P8-5: durable timer drain (overworld clock — timers schedule against it)
        timerRuntime.tick(server.overworld().getGameTime());
        for (var level : server.getAllLevels()) {
            sceneRuntime.tick(level, level.getGameTime());
            naturalSpawnRuntime.tick(level, level.getGameTime());
        }
        // Links span dimensions, so they are driven once per server tick
        // against every loaded level rather than once per level.
        linkedNpcRuntime.tick(uuid -> actorView(server, uuid));
        drainPathRequests(server);
        questWorldTracker.onServerTick(server);
        playerLevels.onServerTick(server);
        regionVisits.onServerTick(server);
        regionShapes.onServerTick(server);
        worldEvents.onServerTick(server);
        routines.onServerTick(server);
        dungeons.onServerTick(server);
        sites.onServerTick(server);
        auctions.onServerTick(server);
        playerTitles.onServerTick(server);
        rankings.onServerTick(server);
        partyFrames.onServerTick(server);
        animationSync.tick(server);
        var appService = getApplicationService();
        if (appService != null) {
            // P6-3: cross-dimension arrival verifications expire per authored
            // timeout — cheap no-op when the queue is empty.
            appService.tickTransportVerifications(server);
            // P9-1: bounded sweep of expired API capability sessions.
            appService.sweepApiSessions();
        }
        if (server.overworld().getGameTime() % 20 != 0) {
            return;
        }
        var inputs = new java.util.ArrayList<com.storynpcs.sim.SimulationScheduler.ActorInput>();
        for (var level : server.getAllLevels()) {
            // Walk the loaded-entity index. An AABB query over the world border
            // visits every section column inside the border and stalls the server.
            for (var loaded : level.getAllEntities()) {
                if (!(loaded instanceof com.storynpcs.entity.StoryNpcEntity entity)) {
                    continue;
                }
                var nearest = level.getNearestPlayer(entity, 512.0);
                double dist = nearest != null ? Math.sqrt(nearest.distanceToSqr(entity)) : 512.0;
                boolean inCombat = entity.getThreatManager().getCurrentTarget().isPresent();
                inputs.add(new com.storynpcs.sim.SimulationScheduler.ActorInput(
                        entity.getUUID(), dist, inCombat));
            }
        }
        simulationScheduler.evaluate(inputs);
    }

    /** A link ends only when one of its NPCs is really gone, never on unload. */
    private void onLinkedNpcLeave(net.minecraftforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()
                || !(event.getEntity() instanceof com.storynpcs.entity.StoryNpcEntity npc)
                || npc.getRemovalReason() == null || !npc.getRemovalReason().shouldDestroy()
                || npc.getRemovalReason()
                        == net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION) {
            return;
        }
        linkedNpcRuntime.removeActor(npc.getUUID());
    }

    /**
     * P4-2: drains the bounded path-request queue on the server thread —
     * at most {@link #PATH_DRAIN_MAX_PER_TICK} requests or
     * {@link #PATH_DRAIN_MAX_NANOS} per tick, whichever is hit first, so a
     * burst of repaths amortizes instead of stalling a single tick. World
     * access stays on the server thread; requests carry immutable coordinate
     * snapshots, and stale requests (entity gone, superseded submission) are
     * dropped explicitly.
     *
     * <p>The time bound is checked <em>between</em> requests: a single
     * {@code createPath} may exceed the budget on its own, so the guarantee
     * is bounded <em>count</em> plus best-effort wall time, not a hard
     * per-request latency cap.
     */
    private void drainPathRequests(MinecraftServer server) {
        long deadline = System.nanoTime() + PATH_DRAIN_MAX_NANOS;
        int remaining = PATH_DRAIN_MAX_PER_TICK;
        while (remaining-- > 0 && System.nanoTime() < deadline) {
            var opt = pathScheduler.poll();
            if (opt.isEmpty()) {
                return;
            }
            var request = opt.get();
            for (var level : server.getAllLevels()) {
                var entity = level.getEntity(request.actorId());
                if (entity instanceof com.storynpcs.entity.StoryNpcEntity npc
                        && npc.getNavigation()
                                instanceof com.storynpcs.ai.pathing.StoryNpcPathNavigator nav) {
                    nav.executePending(request.requestId());
                    break;
                }
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        StoryNpcsCommands.register(event);
    }

    /**
     * Publishes this mod instance onto every level as it is created — the overworld
     * and each dimension on the server, and the client world on the client —
     * so level-scoped consumers can resolve it through {@link StoryNpcsAccess}.
     * The handle lives and dies with the level itself: a world unload discards
     * the reference with it.
     */
    private void onAttachToLevel(net.minecraftforge.event.AttachCapabilitiesEvent<net.minecraft.world.level.Level> event) {
        StoryNpcsAttachments.attach(event, this);
    }

    public com.storynpcs.runtime.quest.QuestWorldTracker getQuestWorldTracker() {
        return questWorldTracker;
    }

    public com.storynpcs.runtime.auction.Auctions getAuctions() { return auctions; }

    /** What the daily routines of all NPCs share. */
    public com.storynpcs.runtime.routine.Routines getRoutines() { return routines; }

    public com.storynpcs.runtime.worldevent.WorldEvents getWorldEvents() {
        return worldEvents;
    }

    public com.storynpcs.integration.Integrations getIntegrations() {
        return integrations;
    }

    public com.storynpcs.runtime.party.PartyHudState getPartyHud() {
        return partyHud;
    }

    public com.storynpcs.runtime.level.PlayerLevels getPlayerLevels() { return playerLevels; }

    public com.storynpcs.runtime.region.Regions getRegions() { return regions; }

    public com.storynpcs.runtime.boss.BossLog getBossLog() { return bossLog; }

    public com.storynpcs.runtime.coin.Wallets getWallets() { return wallets; }

    public com.storynpcs.runtime.title.PlayerTitles getPlayerTitles() { return playerTitles; }

    public com.storynpcs.runtime.board.QuestBoards getQuestBoards() { return questBoards; }

    public com.storynpcs.dungeon.Dungeons getDungeons() { return dungeons; }

    public com.storynpcs.runtime.site.Sites getSites() { return sites; }
    public com.storynpcs.runtime.ranking.Rankings getRankings() { return rankings; }

    public com.storynpcs.runtime.level.LevelHudState getLevelHud() { return levelHud; }

    public com.storynpcs.runtime.party.Parties getParties() {
        return parties;
    }

    public com.storynpcs.runtime.party.KillCredit getKillCredit() {
        return killCredit;
    }

    public com.storynpcs.runtime.party.PartyActions getPartyActions() {
        return partyActions;
    }

    public com.storynpcs.runtime.party.PartyWindow getPartyWindow() {
        return partyWindow;
    }

    public com.storynpcs.runtime.party.PartyFrames getPartyFrames() {
        return partyFrames;
    }

    public com.storynpcs.runtime.block.StoryBlockRuntime getStoryBlocks() {
        return storyBlocks;
    }

    public com.storynpcs.runtime.quest.QuestHudState getQuestHud() {
        return questHud;
    }

    public com.storynpcs.domain.animation.AnimationLibrary getAnimationLibrary() {
        return animationLibrary;
    }

    public com.storynpcs.network.AnimationSync getAnimationSync() {
        return animationSync;
    }

    public DefinitionRegistry getRegistry() {
        return registry;
    }

    /** The painted skins of the open world and who has them; set when the world opens. */
    private com.storynpcs.network.SkinSync skinSync;

    public com.storynpcs.network.SkinSync getSkinSync() { return skinSync; }
    public void setSkinSync(com.storynpcs.network.SkinSync skinSync) { this.skinSync = skinSync; }

    public YamlDefinitionLoader getLoader() {
        return loader;
    }

    public EventPublisher getEventPublisher() {
        return eventPublisher;
    }

    public WorldLifecycleHandler getLifecycleHandler() {
        return lifecycleHandler;
    }

    public ProgressionRepository getProgressionRepository() {
        return progressionRepository;
    }

    public void setProgressionRepository(ProgressionRepository progressionRepository) {
        this.progressionRepository = progressionRepository;
    }

    public com.storynpcs.persistence.BankRepository getBankRepository() {
        return bankRepository;
    }

    public void setBankRepository(com.storynpcs.persistence.BankRepository bankRepository) {
        this.bankRepository = bankRepository;
    }

    public com.storynpcs.persistence.TradeStateRepository getTradeStateRepository() {
        return tradeStateRepository;
    }

    public void setTradeStateRepository(com.storynpcs.persistence.TradeStateRepository tradeStateRepository) {
        this.tradeStateRepository = tradeStateRepository;
    }

    public com.storynpcs.domain.quest.QuestMailStore getQuestMailStore() {
        return questMailStore;
    }

    public void setQuestMailStore(com.storynpcs.domain.quest.QuestMailStore questMailStore) {
        this.questMailStore = questMailStore;
    }

    public com.storynpcs.domain.quest.TeamProgressionStore getTeamProgressionStore() {
        return teamProgressionStore;
    }

    public void setTeamProgressionStore(com.storynpcs.domain.quest.TeamProgressionStore store) {
        this.teamProgressionStore = store;
    }

    public com.storynpcs.script.ScriptScheduler getScriptScheduler() {
        return scriptScheduler;
    }

    /**
     * The sandboxed script runtime (P9-2), built on first use once the
     * application service exists. Log lines route to the mod logger.
     */
    public com.storynpcs.script.ScriptRuntime getScriptRuntime() {
        var runtime = scriptRuntime;
        if (runtime == null) {
            if (applicationService == null) {
                throw new IllegalStateException(
                        "script runtime requires the application service");
            }
            synchronized (this) {
                runtime = scriptRuntime;
                if (runtime == null) {
                    runtime = new com.storynpcs.script.ScriptRuntime(
                            applicationService, scriptScheduler,
                            new com.storynpcs.runtime.ScriptNpcs(
                                    net.minecraftforge.server.ServerLifecycleHooks::getCurrentServer,
                                    applicationService, scriptScheduler, this::getScriptRuntime),
                            LOGGER::info);
                    scriptRuntime = runtime;
                    if (!scriptEventBridgeRegistered) {
                        scriptEventBridgeRegistered = true;
                        // P9-2 event bridge: DIALOG/QUEST hooks are global — every
                        // registered script declaring them sees the lifecycle
                        // events. NPC-bound entity hooks dispatch at the entity.
                        eventPublisher.register(event -> {
                            var rt = scriptRuntime;
                            if (rt == null) {
                                return;
                            }
                            if (event instanceof com.storynpcs.api.event.DialogueOpenEvent e) {
                                rt.dispatch(com.storynpcs.script.ScriptHook.DIALOG,
                                        subjectContext(com.storynpcs.script.ScriptHook.DIALOG, e.playerUuid())
                                                .withDialogue(e.dialogueId().toString(),
                                                        e.entryNodeId(), null, -1));
                            } else if (event instanceof com.storynpcs.api.event.DialogueOptionSelectEvent e) {
                                rt.dispatch(com.storynpcs.script.ScriptHook.DIALOG,
                                        subjectContext(com.storynpcs.script.ScriptHook.DIALOG, e.playerUuid())
                                                .withDialogue(e.dialogueId().toString(),
                                                        e.toNodeId(), e.fromNodeId(), e.optionIndex()));
                            } else if (event instanceof com.storynpcs.api.event.QuestStartEvent e) {
                                rt.dispatch(com.storynpcs.script.ScriptHook.QUEST,
                                        subjectContext(com.storynpcs.script.ScriptHook.QUEST, e.playerUuid())
                                                .withQuest(e.questId().toString()));
                            } else if (event instanceof com.storynpcs.api.event.QuestCompleteEvent e) {
                                rt.dispatch(com.storynpcs.script.ScriptHook.QUEST,
                                        subjectContext(com.storynpcs.script.ScriptHook.QUEST, e.playerUuid())
                                                .withQuest(e.questId().toString()));
                            } else if (event instanceof com.storynpcs.api.event.QuestFailedEvent e) {
                                rt.dispatch(com.storynpcs.script.ScriptHook.QUEST,
                                        subjectContext(com.storynpcs.script.ScriptHook.QUEST, e.playerUuid())
                                                .withQuest(e.questId().toString()));
                            }
                        });
                    }
                }
            }
        }
        return runtime;
    }

    /** A hook about a player, and about the NPC that the player is talking to, if any. */
    private com.storynpcs.script.api.ScriptContext subjectContext(
            com.storynpcs.script.ScriptHook hook, java.util.UUID playerUuid) {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        var player = server == null ? null : server.getPlayerList().getPlayer(playerUuid);
        var service = applicationService;
        var npc = service == null ? null : service.getActiveSession(playerUuid)
                .map(talk -> talk.getNpcEntityUuid())
                .map(id -> com.storynpcs.runtime.ScriptNpcs.find(server, id.toString())).orElse(null);
        return com.storynpcs.script.api.ScriptContext.of(hook.jsName(),
                npc == null ? null : npc.getDefinitionId(), npc == null ? null : npc.getUUID().toString(),
                playerUuid.toString(), player == null ? null : player.getScoreboardName(),
                player == null ? null : player.level().dimension().location().toString());
    }

    /**
     * Drops everything that belongs to the world that just closed. An
     * integrated server opens many worlds in one game session: anything kept
     * here would run the next world against the previous one (scripts bound to
     * the old service, definitions of another save) and pin the stopped
     * server in memory.
     */
    public void resetWorldScope() {
        synchronized (this) {
            var runtime = scriptRuntime;
            scriptRuntime = null;
            if (runtime != null) {
                runtime.shutdown();
            }
        }
        applicationService = null;
        worldToolBindingStore = null;
        worldToolExecutor = null;
        progressionRepository = null;
        bankRepository = null;
        tradeStateRepository = null;
        spawnerRuntime.clear();
        questWorldTracker.clear();
        partyActions.clear();
        partyFrames.clear();
        playerLevels.clear();
        regionVisits.clear();
        regionShapes.clear();
        worldEvents.clear();
        routines.clear();
        dungeons.clear();
        sites.clear();
        questBoards.clear();
        auctions.clear();
        playerTitles.clear();
        rankings.clear();
        squadCoordinators.clear();
        tunableSettings = null;
        runtimeTunables.resetToDefaults();
        simulationScheduler.evaluate(java.util.List.of());
        pathScheduler.clear();
        lastLoadDiagnostics = null;
        registry.clear();
    }

    /** Called once per world, before anything asks for a tunable. */
    public com.storynpcs.config.TunableSettings openSettings(
            com.storynpcs.persistence.RuntimeTunablesStore older) throws java.io.IOException {
        var settings = new com.storynpcs.config.TunableSettings(runtimeTunables, older);
        settings.open();
        return tunableSettings = settings;
    }

    /** Before a command changes settings: takes in what somebody has just changed in the file. */
    public void refreshSettings() {
        if (settingsFile != null && settingsFile.refresh()) applySettings();
    }

    /** After a command or somebody with an editor changed the file. */
    private void applySettings() {
        var settings = tunableSettings;
        if (settings == null) return;
        settings.apply();
        var scripts = scriptRuntime;
        if (scripts != null) scripts.followSetting(registry.getAllScripts());
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        server.getPlayerList().getPlayers().forEach(com.storynpcs.item.Coins::tell);
        upgradeBonus.onSettingsChanged(server);
    }

    /** What the levels of gear are worth. */
    public com.storynpcs.runtime.smith.UpgradeBonus getUpgradeBonus() { return upgradeBonus; }

    /** Read-only view of the shared live tunable store. */
    public com.storynpcs.admin.RuntimeTunablesView getRuntimeTunables() {
        return runtimeTunables.readOnlyView();
    }

    public com.storynpcs.sim.SimulationScheduler getSimulationScheduler() {
        return simulationScheduler;
    }

    /** Max path requests executed per server tick — bounds per-tick path work. */
    private static final int PATH_DRAIN_MAX_PER_TICK = 64;
    /** Max wall time spent draining path requests per tick (4 ms). */
    private static final long PATH_DRAIN_MAX_NANOS = 4_000_000L;
    /** Bound on distinct (dimension, faction) squads — stale empties evict first. */
    private static final int MAX_SQUAD_COORDINATORS = 64;

    public com.storynpcs.sim.PathScheduler getPathScheduler() {
        return pathScheduler;
    }

    /**
     * Squad coordinator for {@code "dimension|factionId"} — deterministic
     * unique-target allocation across one faction's NPCs in one dimension.
     * The map is bounded: empty-assignment entries are reclaimed on growth
     * past {@link #MAX_SQUAD_COORDINATORS}.
     */
    public com.storynpcs.sim.SquadCoordinator squadCoordinator(String dimensionKey,
            com.storynpcs.domain.common.NamespacedId factionId) {
        var coordinator = squadCoordinators.computeIfAbsent(
                dimensionKey + "|" + factionId, k -> new com.storynpcs.sim.SquadCoordinator());
        if (squadCoordinators.size() > MAX_SQUAD_COORDINATORS) {
            squadCoordinators.values().removeIf(c -> c.assignments().isEmpty());
        }
        return coordinator;
    }

    /** Drops any squad assignment the actor held (despawn/unload/faction change). */
    public void releaseSquadAssignment(java.util.UUID actorUuid) {
        squadCoordinators.values().forEach(c -> c.release(actorUuid));
    }

    /**
     * P9-1 extension facade over the definition registry + canonical service.
     * Mutations require server-owned capability sessions and always flow
     * through the canonical envelope — the service itself is never exposed.
     */
    public com.storynpcs.api.StoryNpcsApi getApi() {
        var service = getApplicationService();
        if (service == null) {
            return null; // world not yet loaded — no registry-backed view exists
        }
        return new com.storynpcs.api.StoryNpcsApi(registry, service, eventPublisher);
    }

    public StoryNpcsApplicationService getApplicationService() {
        return applicationService;
    }

    public void setApplicationService(StoryNpcsApplicationService applicationService) {
        if (applicationService != null) {
            applicationService.setRuntimeTunables(runtimeTunables);
            applicationService.setSpawnerDeleteListener(spawnerRuntime::resetState);
        }
        this.applicationService = applicationService;
    }

    public ActorLifecycleService getActorLifecycleService() {
        return actorLifecycleService;
    }

    public ActorLifecycleService getActorLifecycleService(MinecraftServer server) {
        return server == null ? actorLifecycleService : serverActorServices.get(server);
    }

    public void setActorLifecycleService(ActorLifecycleService actorLifecycleService) {
        this.actorLifecycleService = actorLifecycleService;
    }

    public ActorStateRepository getActorStateRepository() {
        return actorStateRepository;
    }

    public void setActorStateRepository(ActorStateRepository actorStateRepository) {
        this.actorStateRepository = actorStateRepository;
    }

    public ActorStateRepository getActorStateRepository(MinecraftServer server) {
        return server == null ? actorStateRepository : serverActorRepositories.get(server);
    }

    public void registerServerRuntime(
            MinecraftServer server,
            ActorLifecycleService actorService,
            ActorStateRepository actorRepository
    ) {
        if (server == null) {
            return;
        }
        if (actorService != null) {
            serverActorServices.put(server, actorService);
        }
        if (actorRepository != null) {
            serverActorRepositories.put(server, actorRepository);
        }
        serverRuntimeSessions.computeIfAbsent(server, ignored -> new RuntimeSessionRegistry());
        serverFollowerGroups.computeIfAbsent(server, ignored -> new FollowerGroup());
        serverOverlaySessions.computeIfAbsent(server,
                ignored -> new com.storynpcs.creator.gui.OverlaySession());
    }

    public void clearServerRuntime(MinecraftServer server) {
        if (server == null) {
            return;
        }
        RuntimeSessionRegistry sessions = serverRuntimeSessions.remove(server);
        if (sessions != null) {
            sessions.clearAll();
        }
        FollowerGroup groups = serverFollowerGroups.remove(server);
        if (groups != null) {
            groups.clearAll();
        }
        var overlays = serverOverlaySessions.remove(server);
        if (overlays != null) {
            overlays.clearAll();
        }
        serverActorServices.remove(server);
        serverActorRepositories.remove(server);
        serverNameServices.remove(server);
    }

    /**
     * Name-dictionary catalog + seeded generator (#123), loaded per server
     * from bundled resources plus creator overrides — never a static.
     */
    public com.storynpcs.service.NameGenerationService getNameGenerationService(
            MinecraftServer server) {
        if (server == null) {
            return com.storynpcs.service.NameGenerationService.load(null);
        }
        return serverNameServices.computeIfAbsent(server,
                com.storynpcs.service.NameGenerationService::load);
    }

    public com.storynpcs.persistence.SpawnerRuntimeStore getSpawnerRuntimeStore() {
        return spawnerRuntimeStore;
    }

    public void setSpawnerRuntimeStore(com.storynpcs.persistence.SpawnerRuntimeStore store) {
        this.spawnerRuntimeStore = store;
        // Cached ledgers belong to the previous store.
        spawnerRuntime.clear();
    }

    public com.storynpcs.persistence.WorldToolBindingStore getWorldToolBindingStore() {
        return worldToolBindingStore;
    }

    public void setWorldToolBindingStore(com.storynpcs.persistence.WorldToolBindingStore store) {
        this.worldToolBindingStore = store;
        this.worldToolExecutor = null; // rebuilt lazily against the new store
    }

    /** P8-3 world-tool activation service — built lazily against the world store. */
    public com.storynpcs.runtime.worldtool.WorldToolExecutor getWorldToolExecutor(
            net.minecraft.server.MinecraftServer server) {
        var executor = worldToolExecutor;
        if (executor == null) {
            executor = new com.storynpcs.runtime.worldtool.WorldToolExecutor(
                    eventPublisher, worldToolBindingStore,
                    uuid -> {
                        var store = getApplicationService() != null
                                ? getApplicationService().getQuestMailStore() : null;
                        if (store == null) {
                            return java.util.List.of();
                        }
                        try {
                            return store.pendingFor(uuid);
                        } catch (java.io.IOException e) {
                            return java.util.List.of();
                        }
                    },
                    getRuntimeSessions(server));
            worldToolExecutor = executor;
        }
        return executor;
    }

    public com.storynpcs.runtime.spawner.NpcSpawnerRuntime getSpawnerRuntime() {
        return spawnerRuntime;
    }

    // ── P8-5 orchestration runtimes ─────────────────────────────────────────

    public com.storynpcs.runtime.orchestration.TimerRuntime getTimerRuntime() {
        return timerRuntime;
    }

    public com.storynpcs.runtime.orchestration.LinkedNpcRuntime getLinkedNpcRuntime() {
        return linkedNpcRuntime;
    }

    public com.storynpcs.runtime.orchestration.SceneRuntime getSceneRuntime() {
        return sceneRuntime;
    }

    public com.storynpcs.runtime.orchestration.NaturalSpawnRuntime getNaturalSpawnRuntime() {
        return naturalSpawnRuntime;
    }

    public com.storynpcs.persistence.SceneTimerStore getSceneTimerStore() {
        return sceneTimerStore;
    }

    /** Install the durable timer ledger + rehydrate scheduled timers (P8-5). */
    public void setSceneTimerStore(com.storynpcs.persistence.SceneTimerStore store) {
        this.sceneTimerStore = store;
        if (store == null) {
            timerRuntime.clear();
            return;
        }
        try {
            timerRuntime.attach(store, eventPublisher);
        } catch (java.io.IOException e) {
            LOGGER.error("Failed to rehydrate scene timers", e);
        }
    }

    public com.storynpcs.persistence.LinkedNpcStore getLinkedNpcStore() {
        return linkedNpcStore;
    }

    /** Install the durable link ledger + rehydrate actor links (P8-5). */
    public void setLinkedNpcStore(com.storynpcs.persistence.LinkedNpcStore store) {
        this.linkedNpcStore = store;
        if (store == null) {
            linkedNpcRuntime.clear();
            return;
        }
        try {
            linkedNpcRuntime.attach(store, eventPublisher);
        } catch (java.io.IOException e) {
            LOGGER.error("Failed to rehydrate NPC links", e);
        }
    }

    /** Live-entity seam for the link driver: resolves a UUID to a follow view. */
    private com.storynpcs.runtime.orchestration.LinkedNpcRuntime.ActorView actorView(
            MinecraftServer server, java.util.UUID uuid) {
        com.storynpcs.entity.StoryNpcEntity found = null;
        for (var level : server.getAllLevels()) {
            if (level.getEntity(uuid) instanceof com.storynpcs.entity.StoryNpcEntity candidate
                    && !candidate.isRemoved()) {
                found = candidate;
                break;
            }
        }
        if (found == null) {
            return null;
        }
        final var npc = found;
        return new com.storynpcs.runtime.orchestration.LinkedNpcRuntime.ActorView() {
            @Override
            public net.minecraft.world.phys.Vec3 position() {
                return npc.position();
            }

            @Override
            public Object space() {
                return npc.level();
            }

            @Override
            public double distanceTo(com.storynpcs.runtime.orchestration.LinkedNpcRuntime.ActorView other) {
                return npc.position().distanceTo(other.position());
            }

            @Override
            public void moveToward(com.storynpcs.runtime.orchestration.LinkedNpcRuntime.ActorView target) {
                var pos = target.position();
                npc.getNavigation().moveTo(pos.x, pos.y, pos.z, 1.0);
            }
        };
    }

    public com.storynpcs.service.SchematicBuildService getSchematicBuildService() {
        return schematicBuildService;
    }

    public com.storynpcs.zone.Zones getZones() { return zones; }

    public RuntimeSessionRegistry getRuntimeSessions() {
        return runtimeSessions;
    }

    public RuntimeSessionRegistry getRuntimeSessions(MinecraftServer server) {
        if (server == null) {
            return runtimeSessions;
        }
        // Never resurrect an entry after clearServerRuntime — a re-inserted
        // dead-server key would retain the entire stopped MinecraftServer.
        // Shutdown-time cleanup callers get an ephemeral registry so their
        // clear/no-op semantics are preserved without mutating shared state.
        RuntimeSessionRegistry registry = serverRuntimeSessions.get(server);
        return registry != null ? registry : new RuntimeSessionRegistry();
    }

    /** Session-scoped overlay registry for a server (P8-6) — ephemeral on shutdown. */
    public com.storynpcs.creator.gui.OverlaySession getOverlaySessions(MinecraftServer server) {
        var registry = server != null ? serverOverlaySessions.get(server) : null;
        return registry != null ? registry : new com.storynpcs.creator.gui.OverlaySession();
    }

    public FollowerGroup getFollowerGroup() {
        return followerGroup;
    }

    public FollowerGroup getFollowerGroup(MinecraftServer server) {
        if (server == null) {
            return followerGroup;
        }
        FollowerGroup group = serverFollowerGroups.get(server);
        return group != null ? group : new FollowerGroup();
    }

    public com.storynpcs.domain.common.ValidationResult getLastLoadDiagnostics() {
        return lastLoadDiagnostics;
    }

    public void setLastLoadDiagnostics(com.storynpcs.domain.common.ValidationResult lastLoadDiagnostics) {
        this.lastLoadDiagnostics = lastLoadDiagnostics;
    }
}

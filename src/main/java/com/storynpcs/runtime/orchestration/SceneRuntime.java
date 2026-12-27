package com.storynpcs.runtime.orchestration;

import com.storynpcs.ai.NpcErrandGoal;
import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.api.event.P85OrchestrationEvents.SceneLifecycleEvent;
import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.ScriptNpcs;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Bounded scene sessions (P8-5). A scene spawns participants from templates
 * through the canonical create path (same as the spawner driver), advances
 * its stage markers in game ticks, and always terminates: natural end,
 * {@code maxDurationTicks} budget exhaustion, explicit cancel, or world
 * unload — each resolved through the definition's {@code CancelRecovery}.
 */
public final class SceneRuntime {

    private static final Logger LOGGER = LoggerFactory.getLogger(SceneRuntime.class);

    /** Marks an NPC that came just for a scene, with the id of the scene. */
    private static final String SCENE_KEY = "storynpcs:scene";
    private static final int FOLLOW_EVERY = 10;
    private static final double PLAYER_NEAR = 64;

    private final Supplier<DefinitionRegistry> registry;
    private final Supplier<StoryNpcsApplicationService> service;
    private final Supplier<EventPublisher> events;
    private final Cutscenes cutscenes;
    private final Map<NamespacedId, Active> active = new LinkedHashMap<>();

    /** One participant's origin for RESTORE_POSITIONS recovery. */
    private record Participant(UUID uuid, double ox, double oy, double oz) {}

    private static final class Active {
        final SceneDefinition def;
        final ServerLevel level;
        final long startTick;
        final List<Participant> participants = new ArrayList<>();
        int stageCursor = -1;
        long stageBoundary;
        boolean stagesDone;
        final List<SceneStep> steps;
        int stepCursor;
        /** NPCs that something was asked of. */
        final java.util.Set<UUID> cast = new java.util.LinkedHashSet<>();
        final Map<UUID, UUID> followers = new LinkedHashMap<>();
        /** Whom the scene is played for, whoever came first at the front: "the player" of its steps. */
        final java.util.Set<UUID> guests = new java.util.LinkedHashSet<>();

        Active(SceneDefinition def, ServerLevel level, long startTick) {
            this.def = def;
            this.level = level;
            this.startTick = startTick;
            this.steps = def.getSteps().stream()
                    .sorted(java.util.Comparator.comparingDouble(SceneStep::atSeconds)).toList();
            this.stagesDone = def.getStages().isEmpty() && (!steps.isEmpty() || def.getCamera().isUsed());
        }
    }

    public SceneRuntime(Supplier<DefinitionRegistry> registry,
            Supplier<StoryNpcsApplicationService> service,
            Supplier<EventPublisher> events, Cutscenes cutscenes) {
        this.registry = registry;
        this.service = service;
        this.events = events;
        this.cutscenes = cutscenes;
    }

    public void register(net.neoforged.bus.api.IEventBus bus) {
        cutscenes.register(bus);
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) leave(player);
        });
    }

    public enum StartOutcome {
        STARTED, MISSING_TEMPLATE, OVER_BUDGET, ALREADY_RUNNING, SPAWN_FAILED, NOBODY_THERE
    }

    public record StartResult(StartOutcome outcome, NamespacedId missingTemplate) {
        public boolean started() {
            return outcome == StartOutcome.STARTED;
        }
    }

    /** Spawn participants, register the session, play stage 0. */
    public StartResult start(SceneDefinition def, ServerLevel level,
                             BlockPos center, long nowTick) {
        return start(def, level, center, nowTick, null, null);
    }

    /**
     * @param starter  who started it; null for nobody in particular
     * @param watchers exactly these players see it through its camera; null to go by what the scene says
     */
    public StartResult start(SceneDefinition def, ServerLevel level, BlockPos center, long nowTick,
                             @Nullable ServerPlayer starter, @Nullable java.util.Collection<ServerPlayer> watchers) {
        Active running = active.get(def.getId());
        if (running != null) {
            // Whoever comes to it a little later sees the rest of it.
            var late = playedFor(starter, watchers);
            if (running.level == level) {
                boolean fromTheStart = running.def.isOnlyTalk();
                cutscenes.begin(running.def, level, center, starter, late, fromTheStart ? 0 : (int) (nowTick - running.startTick),
                        fromTheStart ? player -> linesFor(running, player) : null, target(running));
                late.forEach(player -> welcome(running, player));
            }
            return new StartResult(StartOutcome.ALREADY_RUNNING, null);
        }
        var svc = service.get();
        if (svc == null) {
            return new StartResult(StartOutcome.SPAWN_FAILED, null);
        }
        if (def.getParticipantTemplateIds().size() > def.getMaxEntities()) {
            return new StartResult(StartOutcome.OVER_BUDGET, null);
        }
        var session = new Active(def, level, nowTick);
        playedFor(starter, watchers).forEach(player -> session.guests.add(player.getUUID()));
        if (!session.steps.isEmpty() && def.getParticipantTemplateIds().isEmpty()
                && session.steps.stream().map(SceneStep::npc).distinct().allMatch(npc -> loaded(level, npc, 1).isEmpty())) {
            return new StartResult(StartOutcome.NOBODY_THERE, null);
        }
        int idx = 0;
        for (NamespacedId templateId : def.getParticipantTemplateIds()) {
            if (!SpawnDefinitions.isKnown(registry.get(), templateId)) {
                rollbackSpawned(session);
                return new StartResult(StartOutcome.MISSING_TEMPLATE, templateId);
            }
            NamespacedId defId = SpawnDefinitions.resolve(registry.get(), svc, templateId,
                    SpawnDefinitions.sceneCopy(def.getId(), idx));
            if (defId == null) {
                rollbackSpawned(session);
                return new StartResult(StartOutcome.SPAWN_FAILED, templateId);
            }
            var entity = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            if (entity == null || !place(entity, def.getId(), level, defId, center, idx)) {
                rollbackSpawned(session);
                return new StartResult(StartOutcome.SPAWN_FAILED, templateId);
            }
            session.participants.add(new Participant(entity.getUUID(),
                    center.getX() + 0.5, center.getY(), center.getZ() + 0.5));
            idx++;
        }
        active.put(def.getId(), session);
        publish(def.getId(), SceneLifecycleEvent.Status.STARTED,
                session.participants.size() + " participants");
        if (!def.getStages().isEmpty()) {
            advanceStage(session, nowTick);
        }
        cutscenes.begin(def, level, center, starter, watchers, 0, null, target(session));
        playSteps(session, nowTick);
        return new StartResult(StartOutcome.STARTED, null);
    }

    private static java.util.Collection<ServerPlayer> playedFor(@Nullable ServerPlayer starter,
                                                                @Nullable java.util.Collection<ServerPlayer> watchers) {
        return watchers != null ? watchers : starter != null ? List.of(starter) : List.of();
    }

    /** The commands for each player have already run: they are made up for with whoever comes later. */
    private static void welcome(Active session, ServerPlayer player) {
        if (session.guests.add(player.getUUID())) {
            runFor(session, player, session.steps.subList(0, session.stepCursor));
        }
    }

    /** Whoever leaves gets at once what the scene still had for them, such as the look that they should see from now on. */
    public void leave(ServerPlayer player) {
        for (Active session : active.values()) {
            if (session.guests.contains(player.getUUID())) {
                runFor(session, player, session.steps.subList(session.stepCursor, session.steps.size()));
                session.guests.remove(player.getUUID());
            }
        }
    }

    private static void runFor(Active session, ServerPlayer player, List<SceneStep> steps) {
        for (SceneStep step : steps) {
            if (step.isForEachPlayer()) actors(session, step.npc()).forEach(npc -> command(session, step, npc, player));
        }
    }

    private static List<Cutscenes.Line> linesFor(Active session, ServerPlayer player) {
        List<Cutscenes.Line> lines = new ArrayList<>();
        for (SceneStep step : session.steps) {
            actors(session, step.npc()).stream().findFirst().ifPresent(npc ->
                    lines.add(new Cutscenes.Line(step.tick(), npc.getName().getString(), line(step, npc, player))));
        }
        return lines;
    }

    private static String line(SceneStep step, StoryNpcEntity npc, @Nullable ServerPlayer player) {
        return step.text().replace("@npc", npc.getName().getString()).replace("@player", nameOf(player));
    }

    private static void command(Active session, SceneStep step, StoryNpcEntity npc, @Nullable ServerPlayer player) {
        var result = ScriptNpcs.runCommand(session.level.getServer(), npc, player == null ? null : nameOf(player), step.text());
        if (result.broken()) LOGGER.warn("Scene {}: \"{}\" does not work: {}", session.def.getId(), step.text(), result.output());
    }

    /** Whoever comes to it while the camera still flies can still see the rest. */
    private static boolean isFilmed(Active session, long nowTick) {
        return session.def.getCamera().isUsed() && nowTick - session.startTick < session.def.getCamera().length() * 20;
    }

    /** Whom a shot of the camera follows. */
    private static java.util.function.BiFunction<ServerPlayer, String, Integer> target(Active session) {
        return (player, who) -> {
            var there = new ArrayList<Entity>(actors(session, NamespacedId.of(who)));
            if (there.isEmpty()) there.addAll(loaded(session.level, NamespacedId.of(who), 64));
            return there.stream().min(java.util.Comparator.comparingDouble(player::distanceToSqr)).map(Entity::getId).orElse(null);
        };
    }

    /** Shows only the camera of a scene, whether or not the scene runs. */
    public void testCamera(SceneDefinition def, ServerPlayer player) {
        Active running = active.get(def.getId());
        cutscenes.test(def, player, target(running != null ? running : new Active(def, player.level(), 0)));
    }

    public Cutscenes cutscenes() { return cutscenes; }

    private boolean place(StoryNpcEntity entity, NamespacedId sceneId, ServerLevel level,
                          NamespacedId defId, BlockPos center, int idx) {
        entity.setDefinitionId(defId.toString());
        var pos = center.offset((idx % 3) - 1, 0, (idx / 3) % 3 - 1);
        entity.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        entity.getPersistentData().putString("storynpcs:scene_owner", defId.toString());
        entity.getPersistentData().putString(SCENE_KEY, sceneId.toString());
        return level.addFreshEntity(entity);
    }

    /** Advance stages each tick; end or budget exhaustion finishes the scene. */
    public int tick(ServerLevel level, long nowTick) {
        int advanced = 0;
        cutscenes.tick(level);
        for (var e : new ArrayList<>(active.entrySet())) {
            var session = e.getValue();
            if (!session.level.equals(level)) {
                continue;
            }
            if (nowTick - session.startTick >= session.def.getMaxDurationTicks()) {
                if (session.stagesDone && session.stepCursor >= session.steps.size()) {
                    finish(e.getKey()); // only somebody still follows somebody
                    advanced++;
                    continue;
                }
                cancel(e.getKey(), "duration budget exceeded");
                advanced++;
                continue;
            }
            if (!session.stagesDone && session.stageCursor >= 0 && nowTick >= session.stageBoundary) {
                if (session.stageCursor + 1 >= session.def.getStages().size()) {
                    session.stagesDone = true;
                } else {
                    advanceStage(session, nowTick);
                }
                advanced++;
            }
            playSteps(session, nowTick);
            follow(session, nowTick);
            if (session.stagesDone && session.stepCursor >= session.steps.size() && session.followers.isEmpty()
                    && !isFilmed(session, nowTick)) {
                finish(e.getKey());
                advanced++;
            }
        }
        return advanced;
    }

    private void advanceStage(Active session, long nowTick) {
        session.stageCursor++;
        var stage = session.def.getStages().get(session.stageCursor);
        session.stageBoundary = nowTick + stage.durationTicks();
        publish(session.def.getId(), SceneLifecycleEvent.Status.STAGE,
                stage.name() + (stage.cueText() == null ? "" : ": " + stage.cueText()));
    }

    /** Natural completion — participants stay in the world. */
    private void finish(NamespacedId sceneId) {
        active.remove(sceneId);
        publish(sceneId, SceneLifecycleEvent.Status.COMPLETED, null);
    }

    /** Cancel with the definition's recovery policy; returns false if not running. */
    public boolean cancel(NamespacedId sceneId, String reason) {
        var session = active.remove(sceneId);
        if (session == null) {
            return false;
        }
        cutscenes.stop(sceneId, session.level.getServer());
        recover(session);
        publish(sceneId, SceneLifecycleEvent.Status.CANCELLED, reason);
        return true;
    }

    /** World unload — cancel every session in that level with recovery. */
    /** Cancel every active session whose level matches; {@code null} cancels all. */
    public int cancelAll(ServerLevel level) {
        int cancelled = 0;
        for (var e : new ArrayList<>(active.entrySet())) {
            if (level != null && !e.getValue().level.equals(level)) continue;
            guests(e.getValue()).forEach(this::leave);
            if (cancel(e.getKey(), "world unload")) {
                cancelled++;
            }
        }
        return cancelled;
    }

    private void recover(Active session) {
        if (session.def.getCancelRecovery() != SceneDefinition.CancelRecovery.LEAVE_IN_PLACE) {
            for (UUID uuid : session.cast) {
                if (session.level.getEntity(uuid) instanceof StoryNpcEntity npc) {
                    npc.getErrand().forget();
                    npc.stopEmote();
                    npc.endPart();
                }
            }
        }
        switch (session.def.getCancelRecovery()) {
            case LEAVE_IN_PLACE -> { /* participants keep their current state */ }
            case RESTORE_POSITIONS -> {
                for (var p : session.participants) {
                    var entity = session.level.getEntity(p.uuid());
                    if (entity != null && !entity.isRemoved()) {
                        entity.teleportTo(p.ox(), p.oy(), p.oz());
                    }
                }
            }
            case RESPAWN_PRISTINE -> {
                for (var p : session.participants) {
                    var entity = session.level.getEntity(p.uuid());
                    if (entity != null && !entity.isRemoved()) {
                        entity.teleportTo(p.ox(), p.oy(), p.oz());
                        if (entity instanceof StoryNpcEntity npc) {
                            npc.setHealth(npc.getMaxHealth());
                        }
                    }
                }
            }
        }
    }

    // ---- steps ----

    private void playSteps(Active session, long nowTick) {
        while (session.stepCursor < session.steps.size()
                && nowTick - session.startTick >= session.steps.get(session.stepCursor).tick()) {
            SceneStep step = session.steps.get(session.stepCursor++);
            for (StoryNpcEntity npc : actors(session, step.npc())) {
                session.cast.add(npc.getUUID());
                try {
                    play(session, step, npc);
                } catch (RuntimeException broken) {
                    // One bad step must not end the scene, nor the server.
                    LOGGER.warn("Scene {}: {} could not {} \"{}\": {}", session.def.getId(), step.npc(), step.action(),
                            step.text(), broken.toString());
                }
            }
        }
    }

    private void play(Active session, SceneStep step, StoryNpcEntity npc) {
        ServerLevel level = session.level;
        String text = step.text();
        double[] spot = step.place(npc.getX(), npc.getY(), npc.getZ());
        Vec3 place = spot == null ? null : new Vec3(spot[0], spot[1], spot[2]);
        switch (step.action()) {
            case SAY -> {
                String line = line(step, npc, player(session, npc));
                npc.getSpeaker().announce(line);
                cutscenes.say(session.def.getId(), level, npc.getName().getString(), line);
            }
            case WALK -> {
                npc.movePost(place);
                session.followers.remove(npc.getUUID());
                ScriptNpcs.send(npc, new NpcErrandGoal.Errand("scene", place, null, 1, arrived -> { }));
            }
            case TELEPORT -> {
                npc.movePost(place);
                session.followers.remove(npc.getUUID());
                npc.getErrand().forget();
                npc.getNavigation().stop();
                npc.teleportTo(place.x, place.y, place.z);
                // Or it would take one more step to where it was going.
                npc.getMoveControl().setWantedPosition(place.x, place.y, place.z, 0);
            }
            case LOOK -> {
                Float yaw = step.direction();
                Entity somebody = place == null && yaw == null ? find(session, npc, text) : null;
                Vec3 at = somebody == null ? place : somebody.position();
                if (at != null) {
                    yaw = (float) Math.toDegrees(Math.atan2(at.z - npc.getZ(), at.x - npc.getX())) - 90;
                }
                if (yaw != null) npc.face(net.minecraft.util.Mth.wrapDegrees(yaw));
            }
            case ANIMATE -> {
                String[] parts = text.split("\\s+", 2);
                int ticks = parts.length < 2 ? 0 : (int) (Double.parseDouble(parts[1]) * 20);
                if (!ScriptNpcs.animate(npc, parts[0], ticks)) {
                    LOGGER.warn("Scene {}: there is no animation \"{}\"", session.def.getId(), parts[0]);
                }
            }
            case POSE -> npc.changePart(part -> part.setPose(step.pose()));
            case EQUIP -> npc.changePart(part -> part.setEquipment(step.slot(),
                    text.isEmpty() || text.equalsIgnoreCase(SceneStep.NOTHING) ? null
                            : NpcItemStack.of(NamespacedId.of(text), 1, step.itemData())));
            case FACTION -> npc.changePart(part -> part.setFaction(NamespacedId.of(text)));
            case SPEED -> npc.changePart(part -> part.setSpeed(step.number(0, 5)));
            case SIZE -> npc.changePart(part -> part.setSize(step.number(1, 30).intValue()));
            case FOLLOW -> {
                Entity leader = find(session, npc, text);
                if (leader == null) {
                    session.followers.remove(npc.getUUID());
                    npc.getErrand().forget();
                } else {
                    npc.movePost(npc.position());
                    session.followers.put(npc.getUUID(), leader.getUUID());
                }
            }
            case ATTACK -> {
                Entity enemy = find(session, npc, text);
                if (enemy == null) npc.getThreatManager().clearAll();
                else ScriptNpcs.attack(npc, enemy.getUUID());
            }
            case COMMAND -> {
                // Everybody for whom it plays, however far away, and never a bystander in their place.
                if (session.guests.isEmpty()) command(session, step, npc, nearestPlayer(level, npc));
                else if (!step.isForEachPlayer()) command(session, step, npc, null);
                else guests(session).forEach(player -> command(session, step, npc, player));
            }
            case RESET -> {
                session.followers.remove(npc.getUUID());
                npc.endPart();
            }
        }
    }

    private static void follow(Active session, long nowTick) {
        if (nowTick % FOLLOW_EVERY != 0) return;
        session.followers.entrySet().removeIf(pair -> {
            if (!(session.level.getEntity(pair.getKey()) instanceof StoryNpcEntity npc) || !npc.isAlive()) return true;
            Entity leader = session.level.getEntity(pair.getValue());
            if (leader == null || !leader.isAlive()) return true;
            npc.setStartPosition(npc.blockPosition());
            double beside = 2 + (npc.getBbWidth() + leader.getBbWidth()) / 2;
            if (npc.distanceTo(leader) > beside) {
                Vec3 back = npc.position().subtract(leader.position()).normalize().scale(beside - 0.5);
                ScriptNpcs.send(npc, new NpcErrandGoal.Errand("scene", leader.position().add(back.x, 0, back.z), null,
                        npc.distanceTo(leader) > 8 ? 1.3 : 1, arrived -> { }));
            }
            return false;
        });
    }

    private static List<? extends StoryNpcEntity> actors(Active session, NamespacedId npc) {
        var templates = session.def.getParticipantTemplateIds();
        List<StoryNpcEntity> own = new ArrayList<>();
        for (int i = 0; i < templates.size() && i < session.participants.size(); i++) {
            if (templates.get(i).equals(npc)
                    && session.level.getEntity(session.participants.get(i).uuid()) instanceof StoryNpcEntity actor) {
                own.add(actor);
            }
        }
        return own.isEmpty() ? loaded(session.level, npc, session.def.getMaxEntities()) : own;
    }

    private static List<? extends StoryNpcEntity> loaded(ServerLevel level, NamespacedId npc, int most) {
        List<StoryNpcEntity> found = new ArrayList<>();
        String id = npc.toString();
        level.getEntities(com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get(),
                entity -> entity.isAlive() && !entity.isHiddenDefeat() && id.equals(entity.getDefinitionId()), found, most);
        return found;
    }

    /** The nearest NPC with that id or the nearest player; {@code null} for "none" and when nobody is there. */
    private static Entity find(Active session, StoryNpcEntity from, String who) {
        if (who.equalsIgnoreCase(SceneStep.NOTHING)) return null;
        if (who.equalsIgnoreCase(SceneStep.PLAYER)) return player(session, from);
        var there = new ArrayList<Entity>(actors(session, NamespacedId.of(who)));
        if (there.isEmpty()) there.addAll(loaded(session.level, NamespacedId.of(who), 64));
        return there.stream().filter(npc -> npc != from)
                .min(java.util.Comparator.comparingDouble(from::distanceToSqr)).orElse(null);
    }

    /** Whoever the scene is played for, while they are there; otherwise the nearest. */
    private static @Nullable ServerPlayer player(Active session, StoryNpcEntity npc) {
        return guests(session).stream().filter(guest -> guest.level() == session.level && !guest.isSpectator()
                        && guest.distanceToSqr(npc) <= PLAYER_NEAR * PLAYER_NEAR)
                .findFirst().orElseGet(() -> nearestPlayer(session.level, npc));
    }

    /** Those for whom the scene is played and who are still in the game. */
    private static List<ServerPlayer> guests(Active session) {
        var players = session.level.getServer().getPlayerList();
        return session.guests.stream().map(players::getPlayer).filter(java.util.Objects::nonNull).toList();
    }

    private static ServerPlayer nearestPlayer(ServerLevel level, StoryNpcEntity npc) {
        return level.getNearestPlayer(npc.getX(), npc.getY(), npc.getZ(), PLAYER_NEAR,
                player -> !player.isSpectator()) instanceof ServerPlayer player ? player : null;
    }

    private static String nameOf(ServerPlayer player) {
        return player == null ? "" : player.getName().getString();
    }

    /**
     * Everybody whom this scene names is again as before, also long after it ended.
     * @return how many NPCs had to change
     */
    public int reset(SceneDefinition def, net.minecraft.server.MinecraftServer server) {
        int changed = 0;
        for (NamespacedId id : def.getSteps().stream().map(SceneStep::npc).distinct().toList()) {
            for (ServerLevel level : server.getAllLevels()) {
                for (StoryNpcEntity npc : loaded(level, id, Integer.MAX_VALUE)) {
                    if (!npc.hasPart()) continue;
                    npc.endPart();
                    changed++;
                }
            }
        }
        return changed;
    }

    /** Takes away the NPCs that came just for this scene, also long after it ended. */
    public void dismiss(NamespacedId sceneId, net.minecraft.server.MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            List<StoryNpcEntity> came = new ArrayList<>();
            level.getEntities(com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get(), entity ->
                    sceneId.toString().equals(entity.getPersistentData().getStringOr(SCENE_KEY, "")), came);
            came.forEach(Entity::discard);
        }
    }

    /** Despawn anything already spawned when a start fails mid-loop. */
    private void rollbackSpawned(Active session) {
        for (var p : session.participants) {
            Entity entity = session.level.getEntity(p.uuid());
            if (entity != null) {
                entity.discard();
            }
        }
    }

    public boolean isRunning(NamespacedId sceneId) {
        return active.containsKey(sceneId);
    }

    public int activeCount() {
        return active.size();
    }

    private void publish(NamespacedId sceneId, SceneLifecycleEvent.Status status, String detail) {
        var pub = events.get();
        if (pub != null) {
            pub.publish(new SceneLifecycleEvent(sceneId, status, detail));
        }
    }
}

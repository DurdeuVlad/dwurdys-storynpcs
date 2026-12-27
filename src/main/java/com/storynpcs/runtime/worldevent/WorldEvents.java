package com.storynpcs.runtime.worldevent;

import com.storynpcs.StoryNpcs;
import com.storynpcs.api.event.WorldEventEvent;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.worldevent.EventMoment;
import com.storynpcs.domain.worldevent.EventPlace;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventStart;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.persistence.WorldEventStore;
import com.storynpcs.runtime.OpenGround;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.party.KillCredit;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Begins world events when their time has come, and keeps those going that run. Server thread only. */
public final class WorldEvents {

    private static final Logger LOGGER = LoggerFactory.getLogger(WorldEvents.class);

    private static final int PERIOD = EventRun.PERIOD;
    private static final int SECOND = 20;
    private static final int MINUTE = 60 * SECOND;
    private static final int SAVE_EVERY = 30 * SECOND;
    /** The day of the game went on by more than this at once: somebody slept, or used a command. */
    private static final int JUMP_TICKS = 200;
    /** Times of the real day that passed while the server did not run do not count. */
    private static final Duration ASLEEP = Duration.ofMinutes(5);
    /** For healing somebody who fights. */
    private static final double HELP_POINTS = 5;

    /** What became of an attempt to begin an event. */
    public enum Outcome {
        STARTED,
        NO_SUCH_EVENT,
        SWITCHED_OFF,
        ALREADY_RUNNING,
        /** The enemies of the last time are still there. */
        OCCUPIED,
        TOO_MANY,
        /** It begins near a player, and none fits. */
        NOBODY_THERE,
        NO_PLACE,
        /** Its file names an NPC or a mob that does not exist here. */
        UNKNOWN_NPC,
        /** Monsters do not stay in a peaceful world. */
        PEACEFUL
    }

    /** @param detail such as the id that is unknown; may be empty */
    public record Attempt(Outcome outcome, String detail) {
        public boolean isStarted() { return outcome == Outcome.STARTED; }
    }

    /** When an event begins next by itself; the chance and the conditions of its file still have to agree. */
    public record Upcoming(NamespacedId id, EventStart start, long seconds) {}

    private record Spot(ServerLevel level, EventPoint at, boolean isGroundUnknown) {}

    private final StoryNpcs mod;
    private final Map<NamespacedId, EventRun> runs = new LinkedHashMap<>();
    /** Events that another one ended with. */
    private final Deque<NamespacedId> following = new ArrayDeque<>();
    /** Starts that somebody is near to; they begin again only once everybody has left. */
    private final Set<String> near = new HashSet<>();
    private WorldEventStore store;
    private long lastDayTime = -1;
    private ZonedDateTime lastLook;

    public WorldEvents(StoryNpcs mod) {
        this.mod = mod;
    }

    public void register(IEventBus bus) {
        bus.addListener(this::onJoin);
        bus.addListener(this::onLeave);
        bus.addListener(this::onTravel);
        bus.addListener(this::onLevelSave);
        bus.addListener(this::onAttack);
        bus.addListener(this::onHurt);
        bus.addListener(EventPriority.LOWEST, this::onDamage);
    }

    // ---- the world ----

    /** After the files of the world were read. */
    public void open(Path directory) {
        clear();
        WorldEventStore opened = new WorldEventStore(directory);
        try {
            opened.open();
        } catch (IOException | RuntimeException e) {
            LOGGER.error("What was going on in world events could not be read from {}: {}", directory, e.toString());
            return;
        }
        store = opened;
        for (String name : opened.listIds()) {
            NamespacedId id = NamespacedId.parse(name).orElse(null);
            if (id == null) continue;
            try {
                opened.load(name).ifPresent(state -> runs.put(id, new EventRun(mod, this, id, state)));
            } catch (IOException | RuntimeException e) {
                LOGGER.error("What was going on in the event {} is lost: {}", id, e.toString());
            }
        }
    }

    /** While the players are still there. */
    public void close() {
        saveAll();
        runs.values().forEach(EventRun::forgetScreens);
        clear();
    }

    public void clear() {
        runs.clear();
        following.clear();
        near.clear();
        store = null;
        lastDayTime = -1;
        lastLook = null;
    }

    boolean save(EventRun run) {
        if (store == null) return false;
        try {
            if (run.state.isEmpty()) store.delete(run.id.toString());
            else store.save(run.id, run.state);
            return true;
        } catch (IOException | RuntimeException e) {
            LOGGER.error("The event {} could not be saved: {}", run.id, e.toString());
            return false;
        }
    }

    private void saveAll() { runs.values().forEach(this::save); }

    private void onLevelSave(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level && level == level.getServer().overworld()) saveAll();
    }

    // ---- time goes on ----

    public void onServerTick(MinecraftServer server) {
        if (store == null || server.getTickCount() % PERIOD != 0) return;
        if (runs.isEmpty() && mod.getRegistry().getAllEvents().isEmpty()) return;
        if (!ServerSettings.EVENTS_ENABLED.get()) {
            runs.values().stream().filter(run -> run.state.phase != EventState.Phase.NOT_RUNNING).toList()
                    .forEach(run -> run.cancel(server));
            return;
        }
        forgetDeleted(server);
        List<ServerPlayer> online = players(server);
        look(server, online);
        while (!following.isEmpty()) start(server, following.poll());
        if (!online.isEmpty() || !ServerSettings.EVENTS_PAUSE_WHEN_EMPTY.get()) {
            for (EventRun run : List.copyOf(runs.values())) {
                if (run.state.phase != EventState.Phase.NOT_RUNNING) run.tick(server);
            }
        }
        giveOwed(online);
        if (server.getTickCount() % SAVE_EVERY == 0) {
            runs.values().stream().filter(run -> run.state.phase != EventState.Phase.NOT_RUNNING).forEach(this::save);
        }
    }

    private static List<ServerPlayer> players(MinecraftServer server) {
        return server.getPlayerList().getPlayers().stream().filter(player -> !(player instanceof FakePlayer)).toList();
    }

    private void forgetDeleted(MinecraftServer server) {
        for (EventRun run : List.copyOf(runs.values())) {
            if (run.file() != null) continue;
            run.cancel(server);
            runs.remove(run.id);
            try {
                store.delete(run.id.toString());
            } catch (IOException | RuntimeException e) {
                LOGGER.error("The state of the deleted event {} stays: {}", run.id, e.toString());
            }
        }
    }

    /** Looks once a second which events begin by themselves. */
    private void look(MinecraftServer server, List<ServerPlayer> online) {
        if (server.getTickCount() % SECOND != 0) return;
        long dayTime = server.overworld().getDayTime();
        long before = lastDayTime;
        lastDayTime = dayTime;
        ZonedDateTime now = now();
        ZonedDateTime last = lastLook;
        lastLook = now;
        if (last == null || !ServerSettings.EVENTS_BY_THEMSELVES.get() || online.isEmpty()) return;
        boolean dayWentOn = before >= 0 && dayTime > before && dayTime - before <= JUMP_TICKS;
        boolean wasAwake = Duration.between(last, now).compareTo(ASLEEP) < 0;
        for (WorldEvent event : List.copyOf(mod.getRegistry().getAllEvents())) {
            if (!event.isEnabled() || event.getStarts().isEmpty() || isBusy(event.getId())) continue;
            for (int i = 0; i < event.getStarts().size(); i++) {
                EventStart start = event.getStarts().get(i);
                boolean isTime = switch (start.getWhen()) {
                    case GAME_TIME -> dayWentOn && start.isBetween(before, dayTime);
                    case REAL_TIME -> wasAwake && start.next(last, event::isOpenOn).filter(time -> !time.isAfter(now)).isPresent();
                    case EVERY -> hasWaited(event, i, start);
                    case NEAR -> cameNear(server, event, i, start, online);
                };
                if (!isTime || server.overworld().random.nextInt(100) >= start.getChancePercent()
                        || !mayBegin(event, online, now)) continue;
                Attempt attempt = start(server, event.getId());
                if (attempt.isStarted()) break;
                LOGGER.debug("The event {} did not begin: {} {}", event.getId(), attempt.outcome(), attempt.detail());
            }
        }
    }

    private boolean isBusy(NamespacedId id) {
        EventRun run = runs.get(id);
        return run != null && run.state.phase != EventState.Phase.NOT_RUNNING;
    }

    private boolean mayBegin(WorldEvent event, List<ServerPlayer> online, ZonedDateTime now) {
        return event.isOpenOn(now.toLocalDate()) && !isResting(event) && fitting(event, online).size() >= event.getMinPlayers();
    }

    private boolean isResting(WorldEvent event) {
        EventRun run = runs.get(event.getId());
        return run != null && run.state.isResting(event.getCooldownMinutes(), System.currentTimeMillis());
    }

    private List<ServerPlayer> fitting(WorldEvent event, List<ServerPlayer> online) {
        return online.stream().filter(player -> !player.isSpectator()
                && mod.getApplicationService().meetsConditions(player.getUUID(), event.getConditions())).toList();
    }

    private boolean hasWaited(WorldEvent event, int number, EventStart start) {
        List<Integer> waited = run(event.getId()).state.waited;
        while (waited.size() > event.getStarts().size()) waited.remove(waited.size() - 1);
        while (waited.size() <= number) waited.add(0);
        int ticks = waited.get(number) + SECOND;
        boolean isTime = ticks >= start.getMinutes() * MINUTE;
        waited.set(number, isTime ? 0 : ticks);
        return isTime;
    }

    private boolean cameNear(MinecraftServer server, WorldEvent event, int number, EventStart start, List<ServerPlayer> online) {
        Spot spot = fixedSpot(server, event).orElse(null);
        if (spot == null) return false;
        double blocks = start.getBlocks() == 0 ? event.getPlace().getRadius() : start.getBlocks();
        long there = online.stream().filter(player -> player.level() == spot.level() && !player.isSpectator()
                // Without a height of its own, the place is as high as the player is.
                && player.position().distanceTo(new Vec3(spot.at().x(),
                        spot.isGroundUnknown() ? player.getY() : spot.at().y(), spot.at().z())) <= blocks).count();
        String key = event.getId() + "/" + number;
        if (there < start.getPlayers()) {
            near.remove(key);
            return false;
        }
        // Who waits there until it may begin again does not have to come back.
        return !near.contains(key) && mayBegin(event, online, now()) && near.add(key);
    }

    // ---- when ----

    /** The calendar and the clock of the events. */
    public static ZonedDateTime now() { return ZonedDateTime.now(ServerSettings.eventsZone()); }

    /** When an event begins by itself, the soonest first; empty when it never does or is going on. */
    public Optional<Upcoming> next(MinecraftServer server, WorldEvent event) {
        if (!event.isEnabled() || !ServerSettings.EVENTS_BY_THEMSELVES.get() || !ServerSettings.EVENTS_ENABLED.get()
                || isBusy(event.getId())) return Optional.empty();
        ZonedDateTime now = now();
        Upcoming soonest = null;
        for (int i = 0; i < event.getStarts().size(); i++) {
            EventStart start = event.getStarts().get(i);
            long seconds = switch (start.getWhen()) {
                case REAL_TIME -> start.next(now, event::isOpenOn).map(then -> Duration.between(now, then).toSeconds()).orElse(-1L);
                case GAME_TIME -> onOpenDay(event, now, start.ticksUntil(server.overworld().getDayTime()) / SECOND);
                case EVERY -> onOpenDay(event, now, (start.getMinutes() * MINUTE - waited(event.getId(), i)) / SECOND);
                case NEAR -> -1;
            };
            if (seconds >= 0 && (soonest == null || seconds < soonest.seconds())) {
                soonest = new Upcoming(event.getId(), start, seconds);
            }
        }
        return Optional.ofNullable(soonest);
    }

    private int waited(NamespacedId id, int number) {
        EventRun run = runs.get(id);
        return run == null || run.state.waited.size() <= number ? 0 : run.state.waited.get(number);
    }

    /** Later when the event does not happen on that day. */
    private static long onOpenDay(WorldEvent event, ZonedDateTime now, long seconds) {
        ZonedDateTime then = now.plusSeconds(seconds);
        if (event.isOpenOn(then.toLocalDate())) return seconds;
        for (int ahead = 1; ahead <= 366; ahead++) {
            LocalDate day = then.toLocalDate().plusDays(ahead);
            if (event.isOpenOn(day)) return Duration.between(now, day.atStartOfDay(now.getZone())).toSeconds();
        }
        return -1;
    }

    // ---- begin ----

    public Attempt start(MinecraftServer server, NamespacedId id) { return start(server, id, null, null); }

    /** Begins an event whatever its file says about when, at the place of the file or at another one. */
    public Attempt start(MinecraftServer server, NamespacedId id, @Nullable ServerLevel where, @Nullable BlockPos at) {
        WorldEvent event = mod.getRegistry().getEvent(id).orElse(null);
        if (event == null) return new Attempt(Outcome.NO_SUCH_EVENT, id.toString());
        if (!ServerSettings.EVENTS_ENABLED.get() || store == null) return new Attempt(Outcome.SWITCHED_OFF, "");
        EventRun run = run(id);
        if (run.state.isRunning()) return new Attempt(Outcome.ALREADY_RUNNING, "");
        if (run.state.isOccupied()) return new Attempt(Outcome.OCCUPIED, "");
        if (running().size() >= ServerSettings.EVENTS_MAX_RUNNING.get()) {
            return new Attempt(Outcome.TOO_MANY, String.valueOf(ServerSettings.EVENTS_MAX_RUNNING.get()));
        }
        Attempt problem = problem(server, event);
        if (problem != null) return problem;
        Spot spot = where != null && at != null
                ? new Spot(where, new EventPoint(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), false)
                : event.getPlace().isNearPlayer() ? spotNearPlayer(server, event) : fixedSpot(server, event).orElse(null);
        if (spot == null) {
            return new Attempt(event.getPlace().isNearPlayer() ? Outcome.NOBODY_THERE : Outcome.NO_PLACE, "");
        }
        EventState state = run.state;
        state.phase = EventState.Phase.PAUSE;
        state.dimension = spot.level().dimension().location().toString();
        state.middle = spot.at();
        state.groundUnknown = spot.isGroundUnknown();
        run.begin(server, event);
        save(run);
        happens(event.getStarted(), spot.level(), state.middle);
        return new Attempt(Outcome.STARTED, "");
    }

    private EventRun run(NamespacedId id) {
        return runs.computeIfAbsent(id, key -> new EventRun(mod, this, key, new EventState()));
    }

    private @Nullable Attempt problem(MinecraftServer server, WorldEvent event) {
        boolean monsters = false;
        for (EventStage stage : event.getStages()) {
            List<NamespacedId> cast = new ArrayList<>(stage.getEnemies().stream().map(EventSquad::getId).toList());
            cast.addAll(stage.getCaravan());
            for (NamespacedId who : cast) {
                if (!EventForce.isKnown(mod, who)) return new Attempt(Outcome.UNKNOWN_NPC, who.toString());
                monsters |= EventForce.isMonster(mod, who);
            }
        }
        return monsters && server.getWorldData().getDifficulty() == Difficulty.PEACEFUL
                ? new Attempt(Outcome.PEACEFUL, "") : null;
    }

    /** Where an event happens that always has the same place. */
    private Optional<Spot> fixedSpot(MinecraftServer server, WorldEvent event) {
        EventPlace place = event.getPlace();
        Region region = place.getRegion() == null ? null : mod.getRegistry().getRegion(place.getRegion()).orElse(null);
        if (place.getRegion() != null && region == null) return Optional.empty();
        String dimension = (region != null ? region.getDimension() : place.getDimension()).toString();
        ServerLevel level = null;
        for (ServerLevel one : server.getAllLevels()) {
            if (one.dimension().location().toString().equals(dimension)) level = one;
        }
        if (level == null) return Optional.empty();
        if (place.getAt() != null) return Optional.of(new Spot(level, place.getAt(), false));
        if (region == null || region.getAreas().isEmpty()) return Optional.empty();
        RegionArea area = region.getAreas().get(0);
        double x = (area.x1() + area.x2() + 1) / 2.0, z = (area.z1() + area.z2() + 1) / 2.0;
        // A region that is only a cave or a floor has its own ground.
        if (!area.isWholeHeight()) return Optional.of(new Spot(level, new EventPoint(x, area.y1() + 1, z), false));
        EventPoint middle = new EventPoint(x, level.getSeaLevel(), z);
        if (!EventGround.isLoaded(level, middle)) return Optional.of(new Spot(level, middle, true));
        return Optional.of(new Spot(level, new EventPoint(x, OpenGround.at(level, Mth.floor(x), Mth.floor(z)).getY(), z), false));
    }

    private @Nullable Spot spotNearPlayer(MinecraftServer server, WorldEvent event) {
        EventPlace place = event.getPlace();
        List<ServerPlayer> fitting = new ArrayList<>(fitting(event, players(server)));
        fitting.removeIf(player -> !player.isAlive() || !(place.getRegion() != null
                ? mod.getRegions().isIn(player, place.getRegion().toString())
                : player.level().dimension().location().toString().equals(place.getDimension().toString())));
        while (!fitting.isEmpty()) {
            ServerPlayer chosen = fitting.remove(server.overworld().random.nextInt(fitting.size()));
            Vec3 at = EventGround.around(chosen.serverLevel(), EventGround.point(chosen.position()),
                    place.getDistance() * 0.8, place.getDistance() * 1.2, null);
            if (at != null) return new Spot(chosen.serverLevel(), EventGround.point(at), false);
        }
        return null;
    }

    // ---- by hand ----

    /** @return false when it does not run */
    public boolean end(MinecraftServer server, NamespacedId id, EventState.Result result) {
        EventRun run = runs.get(id);
        if (run == null || run.state.phase == EventState.Phase.NOT_RUNNING) return false;
        if (result == EventState.Result.NONE || run.state.isOccupied()) run.cancel(server);
        else if (result == EventState.Result.WON) run.win(server);
        else run.lose(server);
        return true;
    }

    /** Goes on to the next stage, or wins with the last one. */
    public boolean skip(MinecraftServer server, NamespacedId id) {
        EventRun run = runs.get(id);
        if (run == null || !run.state.isRunning()) return false;
        run.nextStage(server);
        return true;
    }

    /** As if the last occupier had been beaten. */
    public boolean free(MinecraftServer server, NamespacedId id) {
        EventRun run = runs.get(id);
        if (run == null || !run.state.isOccupied()) return false;
        run.free(server);
        return true;
    }

    // ---- what happens around them ----

    void happens(EventMoment moment, ServerLevel level, EventPoint at) {
        playScene(moment.getScene(), level, at);
        var source = level.getServer().createCommandSourceStack().withSource(CommandSource.NULL)
                .withLevel(level).withPosition(EventGround.vec(at)).withPermission(4).withSuppressedOutput();
        for (String command : moment.getCommands()) {
            String line = atPlace(command.trim(), at);
            if (line.startsWith("/")) line = line.substring(1);
            if (!line.isBlank()) level.getServer().getCommands().performPrefixedCommand(source, line);
        }
        if (moment.getNext() != null) following.add(moment.getNext());
    }

    static String atPlace(String text, EventPoint at) {
        return text.replace("%x%", String.valueOf(Mth.floor(at.x()))).replace("%y%", String.valueOf(Mth.floor(at.y())))
                .replace("%z%", String.valueOf(Mth.floor(at.z())));
    }

    void playScene(@Nullable NamespacedId scene, ServerLevel level, EventPoint at) {
        if (scene == null) return;
        mod.getRegistry().getScene(scene).ifPresent(file ->
                mod.getSceneRuntime().start(file, level, EventRun.block(at), level.getGameTime()));
    }

    int roomForEnemies() {
        return Math.max(0, ServerSettings.EVENTS_MAX_ENEMIES.get().intValue()
                - runs.values().stream().mapToInt(EventRun::alive).sum());
    }

    // ---- rewards ----

    private void giveOwed(List<ServerPlayer> online) {
        for (EventRun run : List.copyOf(runs.values())) {
            WorldEvent event = run.file();
            if (event == null || run.state.owed.isEmpty()) continue;
            for (ServerPlayer player : online) {
                if (!player.isAlive()) continue;
                List<EventState.Owed> owed = run.state.owed.remove(player.getUUID());
                if (owed == null) continue;
                // Off the list first: a server that stops now must not give it again.
                if (save(run)) owed.forEach(what -> give(player, event, what));
                else run.state.owed.put(player.getUUID(), owed);
            }
        }
    }

    static List<QuestReward> rewards(WorldEvent event, EventState.Owed what) {
        return switch (what) {
            case WON -> event.getRewards();
            case BEST -> event.getBestRewards();
            case LOST -> event.getLostRewards();
            case FREED -> event.getOccupation() == null ? List.of() : event.getOccupation().getRewards();
        };
    }

    private void give(ServerPlayer player, WorldEvent event, EventState.Owed what) {
        var why = PlayerText.of("message.storynpcs.event.reward." + what.name().toLowerCase(java.util.Locale.ROOT), event.getName());
        if (rewards(event, what).isEmpty()) return;
        player.sendSystemMessage(why.withStyle(ChatFormatting.YELLOW));
        mod.getQuestWorldTracker().rewardChoices().give(player, rewards(event, what), event.getId(), event.getName());
    }

    // ---- what others ask ----

    /** Those that run right now. */
    public List<NamespacedId> running() {
        return runs.values().stream().filter(run -> run.state.isRunning()).map(run -> run.id).toList();
    }

    public Optional<EventState> state(NamespacedId id) { return Optional.ofNullable(runs.get(id)).map(run -> run.state); }

    public Optional<com.storynpcs.domain.quest.GuideSpot> spot(NamespacedId id) {
        return isBusy(id) ? Optional.of(runs.get(id).spot()) : Optional.empty();
    }

    /** Where an event will happen; empty when it is each time somewhere else. */
    Optional<com.storynpcs.domain.quest.GuideSpot> place(MinecraftServer server, WorldEvent event) {
        return event.getPlace().isNearPlayer() ? Optional.empty() : fixedSpot(server, event)
                .map(spot -> new com.storynpcs.domain.quest.GuideSpot(spot.level().dimension().location().toString(),
                        spot.at().x(), spot.at().y(), spot.at().z(), EventPlace.MIN_RADIUS));
    }

    /** What there is to do now. */
    public Optional<net.minecraft.network.chat.Component> task(NamespacedId id) {
        EventRun run = runs.get(id);
        WorldEvent event = run == null ? null : run.file();
        return event == null || !isBusy(id) ? Optional.empty()
                : Optional.of(EventScreen.task(event, run.state, run.stage(), run.goalAmount(event)));
    }

    /** Players who take part in an event now. */
    public Collection<ServerPlayer> present(NamespacedId id) {
        EventRun run = runs.get(id);
        return run == null ? List.of() : run.present();
    }

    /** The enemies of an event who are in the world now. */
    public List<Mob> enemies(MinecraftServer server, NamespacedId id) {
        EventRun run = runs.get(id);
        ServerLevel level = run == null ? null : run.level(server);
        return level == null ? List.of() : run.enemies(level);
    }

    /** @param status RUNNING, OCCUPIED, or WON or LOST for the last time */
    public boolean is(String eventId, String status) {
        EventState state = NamespacedId.parse(eventId).map(runs::get).map(run -> run.state).orElse(null);
        if (state == null || status == null) return false;
        return switch (status.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "RUNNING" -> state.isRunning();
            case "OCCUPIED" -> state.isOccupied();
            case "WON" -> state.result == EventState.Result.WON;
            case "LOST" -> state.result == EventState.Result.LOST;
            default -> false;
        };
    }

    /** The event whose enemies hold the place where an NPC works, so that it does not serve anybody. */
    public Optional<WorldEvent> closing(StoryNpcEntity npc) {
        for (EventRun run : runs.values()) {
            WorldEvent event = run.state.isOccupied() ? run.file() : null;
            if (event != null && event.getOccupation() != null && event.getOccupation().isClosesServices()
                    && !npc.getPersistentData().contains(EventForce.EVENT_KEY) && run.isInside(event, npc)) return Optional.of(event);
        }
        return Optional.empty();
    }

    // ---- fights ----

    /** Also for NPCs whose defeat hides them or makes them flee. */
    public void onDefeated(LivingEntity victim, List<ServerPlayer> by) {
        for (EventRun run : List.copyOf(runs.values())) {
            if (run.state.phase != EventState.Phase.NOT_RUNNING && run.onDefeated(victim, by)) return;
        }
    }

    public void onHelp(ServerPlayer helper, ServerPlayer helped) {
        for (EventRun run : runs.values()) {
            if (run.state.helped.containsKey(helped.getUUID()) && run.present().contains(helped)) {
                run.state.help(helper.getUUID(), HELP_POINTS);
            }
        }
    }

    private void onJoin(EntityJoinLevelEvent event) {
        // The event makes new ones from its counts.
        if (!event.getLevel().isClientSide() && event.loadedFromDisk() && event.getEntity() instanceof Mob mob
                && mob.getPersistentData().contains(EventForce.EVENT_KEY) && !EventForce.belongsToPlayer(mob)) {
            event.setCanceled(true);
        }
    }

    /** On the other side of a portal nobody would count it, lead it or send it away. */
    private void onTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.getPersistentData().contains(EventForce.EVENT_KEY)
                && !EventForce.belongsToPlayer(mob)) event.setCanceled(true);
    }

    /** A creeper that blows up does not die, but it is gone. */
    private void onLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Creeper creeper
                && creeper.getRemovalReason() == Entity.RemovalReason.DISCARDED) onDefeated(creeper, List.of());
    }

    private void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        if (event.getSource().getEntity() instanceof LivingEntity attacker && attacker != victim) {
            for (EventRun run : runs.values()) {
                double factor = run.damageFactor(attacker);
                if (factor != 1) event.setAmount((float) (event.getAmount() * factor));
            }
        }
    }

    /** The event for the amount comes too late to refuse a blow without the sound and the shake of it. */
    private void onAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        // Zombies that come by day would burn before anybody met them.
        if (event.getSource().is(DamageTypeTags.IS_FIRE) && event.getSource().getEntity() == null
                && victim.getMobType() == MobType.UNDEAD && isEnemy(victim)
                && victim.level().isDay() && victim.level().canSeeSky(victim.blockPosition()) && !victim.isInLava()) {
            victim.clearFire();
            event.setCanceled(true);
        }
    }

    private boolean isEnemy(LivingEntity victim) {
        return runs.values().stream().anyMatch(run -> run.isEnemy(victim.getUUID()));
    }

    private void onDamage(LivingDamageEvent event) {
        if (event.getAmount() <= 0 || event.getEntity().level().isClientSide()) return;
        for (EventRun run : runs.values()) run.onDamage(event.getEntity(), event.getSource(), event.getAmount());
    }
}

package com.storynpcs.runtime.worldevent;

import com.storynpcs.StoryNpcs;
import com.storynpcs.api.event.WorldEventEvent;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.worldevent.EventMoment;
import com.storynpcs.domain.worldevent.EventOccupation;
import com.storynpcs.domain.worldevent.EventPlace;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.runtime.boss.BossMusic;
import com.storynpcs.runtime.party.KillCredit;
import com.storynpcs.runtime.quest.QuestGuide;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** One event while it runs, and the place it leaves occupied afterwards. */
final class EventRun {

    /** How often it looks around. */
    static final int PERIOD = 10;
    private static final int SECOND = 20;
    private static final int MINUTE = 60 * SECOND;
    /** Enemies come only while somebody could meet them. */
    private static final double WITNESS_BLOCKS = 96;
    private static final double ARRIVED = 7;
    /** An enemy this near stops a caravan. */
    private static final double THREATENS_CARAVAN = 8;
    private static final int GUARD_GRACE = 5 * SECOND;

    final NamespacedId id;
    final EventState state;
    private final StoryNpcs mod;
    private final WorldEvents events;
    private final EventForce force;
    private final EventCaravan caravan;
    private final Map<NamespacedId, UUID> guards = new HashMap<>();
    /** Guards that came with the event and leave with it. */
    private final Set<UUID> ownGuards = new HashSet<>();
    private final EventScreen screen;
    private final BossMusic music = new BossMusic();
    private List<ServerPlayer> present = List.of();
    private int sinceLoaded;

    EventRun(StoryNpcs mod, WorldEvents events, NamespacedId id, EventState state) {
        this.mod = mod;
        this.events = events;
        this.id = id;
        this.state = state;
        this.force = new EventForce(mod, id);
        this.caravan = new EventCaravan(mod, id);
        this.screen = new EventScreen(mod);
    }

    // ---- what others ask ----

    int alive() { return force.alive(); }

    /** Those who take part right now. */
    List<ServerPlayer> present() { return present; }

    @Nullable WorldEvent file() { return mod.getRegistry().getEvent(id).orElse(null); }

    @Nullable EventStage stage() {
        WorldEvent event = file();
        return event == null || !state.isRunning() || state.stage >= event.getStages().size() ? null
                : event.getStages().get(state.stage);
    }

    @Nullable ServerLevel level(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.dimension().location().toString().equals(state.dimension)) return level;
        }
        return null;
    }

    /** Where players should go. */
    EventPoint focus() {
        EventStage stage = stage();
        if (stage == null) return state.middle;
        return switch (stage.getGoal()) {
            case HOLD, GATHER -> stage.getAt() == null ? state.middle : stage.getAt();
            case ESCORT -> state.caravan != null ? state.caravan : stage.getRoute().get(0);
            case DEFEAT, SURVIVE -> state.middle;
        };
    }

    GuideSpot spot() {
        EventPoint at = focus();
        return new GuideSpot(state.dimension, at.x(), at.y(), at.z(), 5);
    }

    boolean isInside(WorldEvent event, net.minecraft.world.entity.Entity who) {
        if (!who.level().dimension().location().toString().equals(state.dimension)) return false;
        double radius = event.getPlace().getRadius();
        if (who.position().distanceToSqr(EventGround.vec(state.middle)) <= radius * radius
                || who.position().distanceToSqr(EventGround.vec(focus())) <= radius * radius) return true;
        Region region = event.getPlace().isNearPlayer() || event.getPlace().getRegion() == null ? null
                : mod.getRegistry().getRegion(event.getPlace().getRegion()).orElse(null);
        return region != null && !region.isWholeDimension()
                && region.contains(who.getBlockX(), who.getBlockY(), who.getBlockZ());
    }

    List<Mob> enemies(ServerLevel level) { return force.present(level); }

    // ---- time goes on ----

    /** The place is chosen and the first stage waits to begin. */
    void begin(MinecraftServer server, WorldEvent event) {
        state.waited.clear();
        ServerLevel level = level(server);
        if (level != null) present = presentIn(level, event);
        screen.begins(event, this, server);
        publish(WorldEventEvent.What.STARTED);
    }

    private List<ServerPlayer> presentIn(ServerLevel level, WorldEvent event) {
        return level.players().stream().filter(player -> !player.isSpectator() && !(player instanceof FakePlayer)
                && isInside(event, player)).toList();
    }

    void tick(MinecraftServer server) {
        WorldEvent event = file();
        ServerLevel level = level(server);
        if (event == null || level == null || state.isRunning() && stage() == null
                || state.isOccupied() && event.getOccupation() == null) {
            cancel(server);
            return;
        }
        findGround(level);
        present = presentIn(level, event);
        music.play(event.getMusic());
        music.tick(level, present::contains);
        for (int squad : force.takeStock(level)) state.beaten(squad);
        state.phaseTicks += PERIOD;
        if (state.isOccupied()) tickOccupied(server, level, event, event.getOccupation());
        else tickRunning(server, level, event);
        if (state.phase != EventState.Phase.NOT_RUNNING) screen.show(event, this, stage(), goalAmount(event));
    }

    /** The place may have been too far away from everybody to know how high its ground is. */
    private void findGround(ServerLevel level) {
        if (!state.groundUnknown || !EventGround.isLoaded(level, state.middle)) return;
        state.groundUnknown = false;
        int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (int) Math.floor(state.middle.x()), (int) Math.floor(state.middle.z()));
        state.middle = new EventPoint(state.middle.x(), height, state.middle.z());
    }

    private static int strength(List<ServerPlayer> players) {
        return ServerSettings.EVENTS_GROW.get()
                ? (int) players.stream().filter(player -> !player.isCreative()).count() : 1;
    }

    private void tickRunning(MinecraftServer server, ServerLevel level, WorldEvent event) {
        state.totalTicks += PERIOD;
        if (present.isEmpty()) {
            state.emptyTicks += PERIOD;
        } else {
            state.emptyTicks = 0;
            state.somebodyCame = true;
        }
        if (state.totalTicks >= event.getMinutes() * MINUTE
                || event.getEmptySeconds() > 0 && state.emptyTicks >= event.getEmptySeconds() * SECOND) {
            if (state.somebodyCame || event.isLostWhenNobodyCame()) lose(server);
            else cancel(server);
            return;
        }
        protect(level, event);
        EventStage stage = stage();
        if (state.phase == EventState.Phase.PAUSE) {
            if (state.phaseTicks >= stage.getPauseSeconds() * SECOND) beginStage(level, event, stage);
            return;
        }
        if (stage.getGoal() == EventStage.Goal.SURVIVE && state.phaseTicks >= stage.getSeconds() * SECOND) {
            nextStage(server);
            return;
        }
        if (stage.getGoal() != EventStage.Goal.SURVIVE && stage.getSeconds() > 0
                && state.phaseTicks >= stage.getSeconds() * SECOND) {
            lose(server);
            return;
        }
        state.fit(stage.getEnemies().size());
        state.grow(stage.getEnemies(), event.getGrowth(), strength(present));
        boolean second = state.phaseTicks % SECOND == 0;
        fight(level, event, stage.getEnemies(), place -> isDue(stage, stage.getEnemies().get(place)),
                stage.getGoal() == EventStage.Goal.ESCORT ? focus() : state.middle, second);
        if (second && stage.getEnemies().isEmpty()) present.forEach(player -> state.help(player.getUUID(), 1));
        if (isReached(level, event, stage, second)) nextStage(server);
    }

    private boolean isDue(EventStage stage, EventSquad squad) {
        return state.phaseTicks >= squad.getAfterSeconds() * SECOND
                && (stage.getGoal() != EventStage.Goal.ESCORT || state.progress >= squad.getAtPoint());
    }

    private boolean isReached(ServerLevel level, WorldEvent event, EventStage stage, boolean second) {
        return switch (stage.getGoal()) {
            case DEFEAT -> state.left() == 0;
            case SURVIVE -> false;
            case HOLD -> {
                if (second) hold(level, stage);
                yield state.progress >= stage.getAmount();
            }
            case GATHER -> {
                gather(level, event, stage, second);
                yield state.progress >= goalAmount(event);
            }
            case ESCORT -> caravan.tick(level, stage, state, mayCaravanGo(level, stage), PERIOD);
        };
    }

    /** What a stage asks for, with as many players as there were. */
    int goalAmount(WorldEvent event) {
        EventStage stage = stage();
        if (stage == null) return 0;
        return switch (stage.getGoal()) {
            case GATHER -> event.getGrowth().count(stage.getAmount(), state.players);
            case HOLD -> stage.getAmount();
            case ESCORT -> stage.getRoute().size();
            case DEFEAT, SURVIVE -> state.total();
        };
    }

    // ---- enemies ----

    private void fight(ServerLevel level, WorldEvent event, List<EventSquad> squads, java.util.function.IntPredicate isDue,
                       EventPoint around, boolean second) {
        EventPlace place = event.getPlace();
        if (EventGround.isLoaded(level, around) && (!present.isEmpty() || level.hasNearbyAlivePlayer(
                around.x(), around.y(), around.z(), WITNESS_BLOCKS))) {
            int most = Math.min(event.getMaxAlive(), force.alive() + events.roomForEnemies());
            force.refill(level, squads, state.left, isDue, around, place.getEnemyDistance(), most,
                    event.getGrowth(), state.players);
        }
        if (!second) return;
        List<LivingEntity> targets = new ArrayList<>();
        for (ServerPlayer player : present) if (player.isAlive() && !player.isCreative()) targets.add(player);
        guards.values().forEach(guard -> {
            if (level.getEntity(guard) instanceof LivingEntity living) targets.add(living);
        });
        targets.addAll(caravan.present(level));
        EventPoint goal = state.isRunning() ? focus() : state.middle;
        for (UUID guard : guards.values()) {
            if (level.getEntity(guard) instanceof LivingEntity living && living.isAlive()) goal = EventGround.point(living.position());
        }
        double farthest = 64 + Math.max(place.getRadius(), place.getEnemyDistance()) + squads.stream()
                .filter(squad -> squad.getAt() != null).mapToDouble(squad -> squad.getAt().distanceTo(state.middle)).max().orElse(0);
        force.drive(level, targets, goal, state.isOccupied() ? Math.max(ARRIVED, place.getEnemyDistance() * 1.2) : ARRIVED, farthest);
        force.glow(level, state.left());
    }

    // ---- goals ----

    private boolean mayCaravanGo(ServerLevel level, EventStage stage) {
        Mob leader = caravan.leader(level);
        if (leader == null) return false;
        double wait = stage.getWaitBlocks();
        boolean guarded = false;
        for (ServerPlayer player : present) {
            if (!player.isAlive() || player.distanceToSqr(leader) > (wait == 0 ? 32 * 32 : wait * wait)) continue;
            guarded = true;
            if (state.phaseTicks % SECOND == 0) state.help(player.getUUID(), 1);
        }
        return (guarded || wait == 0) && force.present(level).stream().noneMatch(enemy ->
                enemy.distanceToSqr(leader) < THREATENS_CARAVAN * THREATENS_CARAVAN);
    }

    private static AABB around(EventPoint at, int radius) {
        return new AABB(at.x() - radius, at.y() - 4, at.z() - radius, at.x() + radius, at.y() + 6, at.z() + radius);
    }

    private static boolean isWithin(net.minecraft.world.entity.Entity who, EventPoint at, int radius) {
        double x = who.getX() - at.x(), z = who.getZ() - at.z();
        return x * x + z * z <= radius * radius && who.getY() > at.y() - 4 && who.getY() < at.y() + 6;
    }

    private void hold(ServerLevel level, EventStage stage) {
        EventPoint at = focus();
        List<ServerPlayer> holding = present.stream()
                .filter(player -> player.isAlive() && isWithin(player, at, stage.getRadius())).toList();
        boolean contested = force.present(level).stream().anyMatch(enemy -> isWithin(enemy, at, stage.getRadius()));
        ring(level, at, stage.getRadius(), contested);
        if (holding.isEmpty() || contested) return;
        state.progress++;
        holding.forEach(player -> state.help(player.getUUID(), 1));
    }

    private void gather(ServerLevel level, WorldEvent event, EventStage stage, boolean second) {
        EventPoint at = focus();
        if (!EventGround.isLoaded(level, at)) return;
        if (second) ring(level, at, stage.getRadius(), false);
        var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(stage.getItem().itemId().toString())).orElse(null);
        if (item == null) return;
        for (ItemEntity thrown : level.getEntitiesOfClass(ItemEntity.class, around(at, stage.getRadius()))) {
            int missing = goalAmount(event) - state.progress;
            if (missing <= 0) return;
            var stack = thrown.getItem();
            if (!isWithin(thrown, at, stage.getRadius()) || !stack.is(item)
                    || !SavedItemData.matches(level.registryAccess(), stack, item, stage.getItem().data())) continue;
            int taken = Math.min(missing, stack.getCount());
            if (thrown.getOwner() instanceof ServerPlayer giver) state.help(giver.getUUID(), taken);
            state.progress += taken;
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, thrown.getX(), thrown.getY() + 0.3, thrown.getZ(), 6, 0.2, 0.2, 0.2, 0);
            level.playSound(null, thrown.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6F, 1.2F);
            if (taken == stack.getCount()) thrown.discard();
            else thrown.setItem(stack.copyWithCount(stack.getCount() - taken));
        }
    }

    /** Shows where the place is. */
    private static void ring(ServerLevel level, EventPoint at, int radius, boolean contested) {
        int points = Math.clamp(radius * 5L, 12, 80);
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;
            level.sendParticles(contested ? ParticleTypes.FLAME : ParticleTypes.END_ROD, at.x() + Math.cos(angle) * radius,
                    at.y() + 0.3, at.z() + Math.sin(angle) * radius, 1, 0, 0.05, 0, 0);
        }
    }

    // ---- those who must not be beaten ----

    private void protect(ServerLevel level, WorldEvent event) {
        if (event.getProtect().isEmpty()) return;
        sinceLoaded = EventGround.isLoaded(level, state.middle) ? sinceLoaded + PERIOD : 0;
        for (NamespacedId who : event.getProtect()) {
            UUID known = guards.get(who);
            if (known != null && level.getEntity(known) instanceof LivingEntity living && living.isAlive()) continue;
            StoryNpcEntity there = findNpc(level, who);
            if (there != null) {
                guards.put(who, there.getUUID());
            } else if (sinceLoaded >= GUARD_GRACE && !state.groundUnknown) {
                // Chunks come back with everybody in them; whoever is still missing does not live here.
                Mob mob = EventForce.create(mod, level, who);
                Vec3 place = mob == null ? null : EventGround.around(level, state.middle, 0, 4, mob);
                if (place == null || !EventForce.add(level, mob, place, id)) continue;
                guards.put(who, mob.getUUID());
                ownGuards.add(mob.getUUID());
            }
        }
    }

    private static @Nullable StoryNpcEntity findNpc(ServerLevel level, NamespacedId who) {
        List<StoryNpcEntity> found = new ArrayList<>();
        level.getEntities(StoryNpcRegistry.STORY_NPC.get(), npc -> npc.isAlive() && !npc.isHiddenDefeat()
                && who.toString().equals(npc.getDefinitionId()) && !npc.getPersistentData().contains(EventForce.EVENT_KEY), found, 1);
        return found.isEmpty() ? null : found.get(0);
    }

    // ---- somebody was beaten ----

    /** @return whether that was one of this event */
    boolean onDefeated(LivingEntity victim, List<ServerPlayer> by) {
        UUID who = victim.getUUID();
        int squad = force.beaten(who);
        if (squad >= 0) {
            state.beaten(squad);
            by.forEach(player -> state.help(player.getUUID(), 1));
            if (victim instanceof StoryNpcEntity npc) npc.getFightLog().everybody().forEach(player -> state.help(player, 1));
            if (victim.isAlive() && victim instanceof StoryNpcEntity npc) { // it hides or flees instead of dying
                EventForce.sendAway(npc, (ServerLevel) npc.level());
            }
            return true;
        }
        if (state.isRunning() && (guards.containsValue(who) || caravan.isLeader(who))) {
            lose(victim.getServer());
            return true;
        }
        return false;
    }

    boolean isEnemy(UUID entity) { return force.has(entity); }

    // ---- stages ----

    private void beginStage(ServerLevel level, WorldEvent event, EventStage stage) {
        state.phase = EventState.Phase.STAGE;
        state.phaseTicks = 0;
        state.progress = 0;
        state.caravan = null;
        state.caravanHealth = 0;
        state.muster(stage.getEnemies(), event.getGrowth(), strength(present));
        events.playScene(stage.getScene(), level, focus());
        screen.stageBegins(event, this, stage);
        publish(WorldEventEvent.What.STAGE);
        events.save(this);
    }

    /** The goal is reached, or somebody with a command says so. */
    void nextStage(MinecraftServer server) {
        WorldEvent event = file();
        ServerLevel level = level(server);
        if (event == null || level == null || !state.isRunning()) return;
        force.leave(level);
        caravan.leave(level);
        state.left.clear();
        state.total.clear();
        if (state.stage + 1 >= event.getStages().size()) {
            win(server);
            return;
        }
        state.stage++;
        state.phase = EventState.Phase.PAUSE;
        state.phaseTicks = 0;
        events.save(this);
    }

    // ---- the end ----

    void win(MinecraftServer server) { finish(server, EventState.Result.WON); }

    void lose(MinecraftServer server) { finish(server, EventState.Result.LOST); }

    private void finish(MinecraftServer server, EventState.Result result) {
        WorldEvent event = file();
        ServerLevel level = level(server);
        if (event == null || level == null || !state.isRunning()) return;
        boolean won = result == EventState.Result.WON;
        EventStage last = stage();
        state.result = result;
        state.endedAt = System.currentTimeMillis();
        List<UUID> helpers = state.helpers();
        for (int i = 0; i < helpers.size(); i++) {
            owe(event, helpers.get(i), won ? EventState.Owed.WON : EventState.Owed.LOST);
            if (won && i < event.getBestPlayers()) owe(event, helpers.get(i), EventState.Owed.BEST);
        }
        screen.ends(event, this, won, server, helpers);
        publish(won ? WorldEventEvent.What.WON : WorldEventEvent.What.LOST);
        caravan.leave(level);
        sendGuardsAway(level);
        if (!won && event.getOccupation() != null && ServerSettings.EVENTS_OCCUPATION.get()) {
            EventOccupation occupation = event.getOccupation();
            state.phase = EventState.Phase.OCCUPIED;
            state.phaseTicks = 0;
            state.helped.clear();
            state.muster(occupation.getEnemies(), event.getGrowth(), strength(present));
            force.becomeOccupiers(level, last == null ? List.of() : last.getEnemies(), occupation.getEnemies(), state.left);
        } else {
            clear(level);
        }
        events.save(this);
        events.happens(won ? event.getWon() : event.getLost(), level, state.middle);
    }

    /** Ends it without a result. */
    void cancel(MinecraftServer server) {
        boolean running = state.isRunning();
        ServerLevel level = level(server);
        if (running) publish(WorldEventEvent.What.CANCELLED);
        if (level != null) {
            caravan.leave(level);
            sendGuardsAway(level);
        }
        if (running) state.endedAt = System.currentTimeMillis();
        clear(level);
        events.save(this);
    }

    private void owe(WorldEvent event, UUID player, EventState.Owed what) {
        if (!ServerSettings.EVENTS_REWARDS.get() || WorldEvents.rewards(event, what).isEmpty()) return;
        state.owed.computeIfAbsent(player, id -> new ArrayList<>()).add(what);
    }

    private void sendGuardsAway(ServerLevel level) {
        for (UUID guard : ownGuards) if (level.getEntity(guard) instanceof Mob mob) EventForce.sendAway(mob, level);
        ownGuards.clear();
        guards.clear();
    }

    private void clear(@Nullable ServerLevel level) {
        if (level != null) force.leave(level);
        state.phase = EventState.Phase.NOT_RUNNING;
        state.stage = 0;
        state.phaseTicks = 0;
        state.totalTicks = 0;
        state.emptyTicks = 0;
        state.somebodyCame = false;
        state.players = 1;
        state.progress = 0;
        state.caravan = null;
        state.caravanHealth = 0;
        state.left.clear();
        state.total.clear();
        state.helped.clear();
        if (level != null) {
            for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
                mod.getQuestWorldTracker().guide().stopFollowing(player, QuestGuide.EVENT + id);
            }
        }
        present = List.of();
        forgetScreens();
    }

    /** Before the world closes: takes the bar and the music away from everybody. */
    void forgetScreens() {
        music.stop();
        screen.hide();
    }

    // ---- an occupied place ----

    private void tickOccupied(MinecraftServer server, ServerLevel level, WorldEvent event, EventOccupation occupation) {
        if (!ServerSettings.EVENTS_OCCUPATION.get()
                || occupation.getMinutes() > 0 && state.phaseTicks >= occupation.getMinutes() * MINUTE) {
            clear(level);
            events.save(this);
            return;
        }
        state.fit(occupation.getEnemies().size());
        state.grow(occupation.getEnemies(), event.getGrowth(), strength(present));
        fight(level, event, occupation.getEnemies(), squad -> true, state.middle, state.phaseTicks % SECOND == 0);
        if (state.left() == 0) free(server);
    }

    /** The last occupier is beaten, or somebody with a command says so. */
    void free(MinecraftServer server) {
        WorldEvent event = file();
        ServerLevel level = level(server);
        if (event == null || level == null || !state.isOccupied()) return;
        List<UUID> helpers = state.helpers();
        helpers.forEach(helper -> owe(event, helper, EventState.Owed.FREED));
        EventMoment freed = event.getOccupation() == null ? new EventMoment() : event.getOccupation().getFreed();
        screen.freed(event, this, server);
        publish(WorldEventEvent.What.FREED);
        EventPoint middle = state.middle;
        clear(level);
        events.save(this);
        events.happens(freed, level, middle);
    }

    void publish(WorldEventEvent.What what) {
        mod.getEventPublisher().publish(new WorldEventEvent(id, what, state.stage + 1, state.helped.size()));
    }

    // ---- blows ----

    void onDamage(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (!force.has(victim.getUUID())) return;
        ServerPlayer player = KillCredit.playerBehind(source.getEntity());
        if (player != null) state.help(player.getUUID(), amount);
    }

    /** How much more the enemies hurt. */
    double damageFactor(LivingEntity attacker) {
        WorldEvent event = file();
        if (event == null || !force.has(attacker.getUUID()) || EventForce.isGrowingBoss(attacker)) return 1;
        return ServerSettings.EVENTS_DAMAGE_PERCENT.get() / 100.0
                * (ServerSettings.EVENTS_GROW.get() ? event.getGrowth().damage(state.players) : 1);
    }

    static BlockPos block(EventPoint at) { return BlockPos.containing(at.x(), at.y(), at.z()); }
}

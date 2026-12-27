package com.storynpcs.dungeon;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.board.BoardReset;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonBook;
import com.storynpcs.domain.panel.PlayerPanels;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.history.FileHistory;
import com.storynpcs.network.ServerboundDungeonPayload.Action;
import com.storynpcs.permission.Right;
import com.storynpcs.persistence.IndexedRecordStore;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerSetSpawnEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** All dungeons of a world: the copies that parties play in, those that owners build in, and the way there and back. */
public final class Dungeons {

    private static final Logger LOGGER = LoggerFactory.getLogger(Dungeons.class);
    private static final String STATE = "state";
    private static final int SECOND = 20;
    private static final int SAVE_EVERY = 60 * SECOND;

    /** What outlives the server. */
    private static final class State {
        @JsonProperty List<Copy> copies = new ArrayList<>();
        @JsonProperty Homes homes = new Homes();
    }

    /** A party whose building is read from the disk. */
    private record Loading(Dungeon dungeon, String difficulty, List<UUID> people, boolean random, boolean real,
                           CompletableFuture<Building> building) {}

    private final StoryNpcs mod;
    private final List<DungeonRun> runs = new ArrayList<>();
    private final List<Loading> loading = new ArrayList<>();
    private final Lineup lineup;
    private final Entrance entrance;
    private final Workshop workshop;
    private State state = new State();
    private @Nullable IndexedRecordStore store;
    private @Nullable DungeonBuildings buildings;

    public Dungeons(StoryNpcs mod) {
        this.mod = mod;
        this.lineup = new Lineup(mod, this);
        this.entrance = new Entrance(mod, this);
        this.workshop = new Workshop(mod, this);
    }

    public void register(IEventBus bus) {
        bus.addListener(EventPriority.HIGHEST, this::onDeath);
        bus.addListener(this::onAttack);
        bus.addListener(this::onHurt);
        bus.addListener(this::onJoin);
        bus.addListener(this::onLeave);
        bus.addListener(EventPriority.HIGH, this::onUse);
        bus.addListener(this::onPlace);
        bus.addListener(this::onSleep);
        bus.addListener(this::onSetSpawn);
        bus.addListener(this::onLogin);
        bus.addListener(this::onLogout);
        bus.addListener(this::onUnload);
    }

    // ---- the world ----

    /** The buildings are there as soon as the definitions are. */
    public void openBuildings(Path definitions, @Nullable FileHistory history) {
        buildings = new DungeonBuildings(definitions, history);
    }

    /** After the files of the world were read. */
    public void open(Path directory) {
        clear();
        // One of a later version may know more.
        var opened = new IndexedRecordStore(directory,
                new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false));
        try {
            opened.open();
            state = opened.read(STATE, State.class).orElseGet(State::new);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("The copies of the dungeons could not be read from {}: {}", directory, e.toString());
        }
        store = opened;
        // Whoever played when the server stopped is brought home as soon as they join.
        for (Copy copy : state.copies) if (copy.use == Copy.Use.PLAY) copy.use = Copy.Use.FREE;
    }

    /** While the players are still there. */
    public void close() {
        runs.forEach(DungeonRun::forget);
        workshop.close();
        save();
        clear();
        store = null;
    }

    public void clear() {
        runs.clear();
        loading.clear();
        lineup.clear();
        entrance.clear();
        workshop.clear();
        state = new State();
    }

    void save() {
        if (store == null) return;
        try {
            store.write(STATE, state);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("The copies of the dungeons could not be saved: {}", e.toString());
        }
    }

    public @Nullable DungeonBuildings buildings() { return buildings; }

    public boolean hasBuilding(NamespacedId dungeon) { return buildings != null && buildings.has(dungeon); }

    @Nullable ServerLevel level(Dungeon dungeon) {
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : DungeonLand.level(server, dungeon.getSky());
    }

    Entrance entrance() { return entrance; }

    Lineup lineup() { return lineup; }

    /** Where owners build. */
    public Workshop workshop() { return workshop; }

    // ---- land ----

    List<Copy> copies() { return state.copies; }

    /** Free land; the best is where the same dungeon stood last, because most of it is still there. */
    Copy take(Dungeon dungeon, Copy.Use use, @Nullable UUID owner) {
        Copy found = null;
        for (Copy copy : state.copies) {
            if (copy.use != Copy.Use.FREE || copy.sky != dungeon.getSky()) continue;
            if (dungeon.getId().equals(copy.dungeon)) {
                found = copy;
                break;
            }
            if (found == null) found = copy;
        }
        if (found == null) {
            int number = 0;
            while (isTaken(dungeon.getSky(), number)) number++;
            found = new Copy(dungeon.getSky(), number);
            state.copies.add(found);
        }
        found.use = use;
        found.dungeon = dungeon.getId();
        found.owner = owner;
        return found;
    }

    private boolean isTaken(Dungeon.Sky sky, int number) {
        return state.copies.stream().anyMatch(copy -> copy.sky == sky && copy.number == number);
    }

    /** Whether another party can go in now. */
    boolean hasRoomFor(Dungeon dungeon) {
        int all = runs.size() + loading.size() + lineup.called(null);
        int same = (int) runs.stream().filter(run -> run.file.getId().equals(dungeon.getId())).count()
                + (int) loading.stream().filter(one -> one.dungeon().getId().equals(dungeon.getId())).count()
                + lineup.called(dungeon.getId());
        return all < ServerSettings.DUNGEONS_MAX_COPIES.get()
                && (dungeon.getMaxCopies() == 0 || same < dungeon.getMaxCopies());
    }

    // ---- runs ----

    /** A party is on its way. @param real false for the owner who tries it out: nothing is paid, counted or given */
    void begin(MinecraftServer server, Dungeon dungeon, String difficulty, List<UUID> people, boolean random, boolean real) {
        DungeonBuildings files = buildings;
        if (files == null) return;
        loading.add(new Loading(dungeon, difficulty, List.copyOf(people), random, real, CompletableFuture.supplyAsync(() -> {
            try {
                return files.read(dungeon.getId());
            } catch (IOException | RuntimeException e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, Util.ioPool())));
    }

    private void copyLoaded(MinecraftServer server) {
        for (Loading one : List.copyOf(loading)) {
            if (!one.building().isDone()) continue;
            loading.remove(one);
            ServerLevel level = DungeonLand.level(server, one.dungeon().getSky());
            try {
                Building building = one.building().join();
                if (level == null) throw new IllegalStateException("its dimension is missing");
                Copy copy = take(one.dungeon(), Copy.Use.PLAY, null);
                runs.add(new DungeonRun(mod, this, one.dungeon(), one.difficulty(), level, copy, building, one.people(),
                        one.random(), one.real()));
                save();
            } catch (RuntimeException e) {
                LOGGER.error("The dungeon {} cannot be built", one.dungeon().getId(), e);
                for (UUID who : one.people()) {
                    ServerPlayer player = server.getPlayerList().getPlayer(who);
                    if (player != null) Entrance.refuse(player, PlayerText.of(RunScreen.KEY + "damaged", one.dungeon().getName()));
                }
            }
        }
    }

    /** The dungeon that a player is in, or can go back into. */
    @Nullable DungeonRun runOf(UUID player) {
        return runs.stream().filter(run -> run.members.contains(player)).findFirst().orElse(null);
    }

    boolean isLoading(UUID player) { return loading.stream().anyMatch(one -> one.people().contains(player)); }

    /** What the copy is that somebody or something is in. */
    @Nullable DungeonRun runAt(Level level, BlockPos at) {
        if (runs.isEmpty() || !DungeonLand.isDungeon(level)) return null;
        for (DungeonRun run : runs) if (run.level == level && run.copy.isOnLand(at.getX(), at.getZ())) return run;
        return null;
    }

    // ---- time goes on ----

    public void onServerTick(MinecraftServer server) {
        if (store == null) return;
        copyLoaded(server);
        long budget = ServerSettings.DUNGEONS_BUILD_MILLISECONDS.get() * 1_000_000L;
        // One after the other, so that the first party is not slowed down by the second.
        runs.stream().filter(run -> run.phase() == DungeonRun.Phase.BUILDING).findFirst().ifPresentOrElse(
                run -> run.tick(budget), () -> workshop.tick(server, budget));
        if (server.getTickCount() % DungeonRun.PERIOD == 0) {
            boolean open = ServerSettings.DUNGEONS_ENABLED.get();
            for (DungeonRun run : List.copyOf(runs)) {
                if (open) run.tickGame();
                else run.end(com.storynpcs.api.event.DungeonEvent.What.CANCELLED);
            }
            if (runs.removeIf(DungeonRun::isOver)) save();
        }
        if (server.getTickCount() % SECOND == 0) {
            lineup.tick(server);
            entrance.tick(server);
            sendStrangersHome(server);
        }
        if (server.getTickCount() % SAVE_EVERY == 0 && !state.copies.isEmpty()) save();
    }

    /** Whoever got here in another way, or was here when the server stopped. */
    private void sendStrangersHome(MinecraftServer server) {
        for (Dungeon.Sky sky : Dungeon.Sky.values()) {
            ServerLevel level = DungeonLand.level(server, sky);
            if (level == null) continue;
            for (ServerPlayer player : List.copyOf(level.players())) {
                if (player instanceof FakePlayer || !player.isAlive() || Right.DUNGEONS.has(player)) continue;
                DungeonRun run = runAt(level, player.blockPosition());
                if (run != null && run.members.contains(player.getUUID())) continue;
                bringHome(player);
            }
        }
    }

    void rememberHome(ServerPlayer player) {
        state.homes.remember(player);
        save();
    }

    void bringHome(ServerPlayer player) {
        state.homes.bringBack(player);
        save();
    }

    // ---- what players do ----

    /** @param target an id or {@code random}. @return whether the player sees the window now */
    public boolean open(ServerPlayer player, String target) { return entrance.open(player, target, true); }

    /** What the window sends. */
    public void act(ServerPlayer player, Action action, String dungeon, String difficulty) {
        entrance.act(player, action, dungeon, difficulty);
    }

    /** Whether a player comes along. @return false when nobody asked */
    public boolean answer(ServerPlayer player, boolean comes) { return lineup.answer(player, comes); }

    /** @return false when there is no dungeon to go back into */
    public boolean goBackIn(ServerPlayer player) {
        DungeonRun run = runOf(player.getUUID());
        if (run == null || !run.isGoing() || run.isHere(player)) return false;
        return run.enter(player);
    }

    /** Out of a dungeon, out of the line or out of a building site. @return false when the player is in none */
    public boolean leave(ServerPlayer player) {
        if (lineup.answer(player, false)) return true;
        if (!DungeonLand.isDungeon(player.level())) return giveUp(player);
        DungeonRun run = runAt(player.level(), player.blockPosition());
        if (run != null) run.left(player);
        bringHome(player);
        return true;
    }

    /** Somebody who went home before the end does not want to go back, and is free for another dungeon. */
    private boolean giveUp(ServerPlayer player) {
        DungeonRun run = runOf(player.getUUID());
        if (run == null || run.phase() == DungeonRun.Phase.BUILDING) return false;
        run.members.remove(player.getUUID());
        player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "given_up", run.file.getName()).withStyle(ChatFormatting.GRAY));
        // Nobody is left who could come back, so the next party need not wait for it.
        if (run.members.isEmpty()) run.end(com.storynpcs.api.event.DungeonEvent.What.CANCELLED);
        return true;
    }

    // ---- records and rewards ----

    /** The day or week that is on. */
    static BoardReset.Period period(BoardReset reset) {
        return reset.periodAt(Instant.now(), ServerSettings.daySchedule(), 24);
    }

    /** For looking only. */
    DungeonBook book(ServerPlayer player, Dungeon dungeon) {
        return new DungeonBook(mod.getProgressionRepository().getOrCreate(player.getUUID()), dungeon, period(dungeon.getReset()));
    }

    boolean hasRandomBonus(ServerPlayer player) {
        return mod.getProgressionRepository().getOrCreate(player.getUUID()).getLastRandomDungeon()
                < period(BoardReset.DAILY).start().getEpochSecond();
    }

    void finished(ServerPlayer player, DungeonRun run) {
        if (!run.real) return;
        String key = run.difficulty.getKey();
        boolean isBest = mod.getApplicationService().useDungeon(player.getUUID(), run.file, period(run.file.getReset()),
                book -> book.times(key) > 0 & book.finish(key, run.seconds())).orElse(false);
        if (isBest) {
            player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "best_time", RunScreen.clock(run.seconds()))
                    .withStyle(ChatFormatting.GOLD));
        }
        mod.getQuestWorldTracker().onDungeonFinished(player, run.file, key);
    }

    void reward(ServerPlayer player, DungeonRun run) {
        Dungeon file = run.file;
        if (!run.real) {
            player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "only_a_test").withStyle(ChatFormatting.GRAY));
            return;
        }
        List<QuestReward> rewards = new ArrayList<>(file.getRewards());
        rewards.addAll(run.difficulty.getRewards());
        var choices = mod.getQuestWorldTracker().rewardChoices();
        if (!rewards.isEmpty()) {
            if (mod.getApplicationService().useDungeon(player.getUUID(), file, period(file.getReset()), DungeonBook::takeChest).orElse(false)) {
                player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "chest_opened", file.getName()).withStyle(ChatFormatting.GOLD));
                choices.give(player, rewards, file.getId(), file.getName());
            } else {
                player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "no_chests_left").withStyle(ChatFormatting.YELLOW));
            }
        }
        if (run.random && !file.getRandomRewards().isEmpty() && mod.getApplicationService().useDungeon(player.getUUID(), file,
                period(file.getReset()), book -> book.takeRandomBonus(period(BoardReset.DAILY))).orElse(false)) {
            player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "random_bonus").withStyle(ChatFormatting.GOLD));
            choices.give(player, file.getRandomRewards(), file.getId(), file.getName());
        }
    }

    // ---- by hand ----

    /** What goes on in one copy, for the staff. @param line in words */
    public record Running(UUID id, NamespacedId dungeon, Component line, List<UUID> members) {}

    public List<Running> running() {
        return runs.stream().map(run -> new Running(run.id, run.file.getId(), Component.empty()
                .append(Component.literal(run.file.getName() + " (" + run.difficulty.shownName() + ")  "))
                .append(run.phase() == DungeonRun.Phase.BUILDING ? PlayerText.of(RunScreen.KEY + "news.building", run.percent())
                        : RunScreen.task(run)), List.copyOf(run.members))).toList();
    }

    /** Parties that wait for a copy, or for the answers of their members. */
    public List<Component> waiting() {
        return lineup.all().stream().<Component>map(group -> Component.literal(Lineup.shown(group) + ": " + group.people.size())).toList();
    }

    /** Goes in without the conditions, the price, the line and the rewards. @return why not */
    public Optional<Component> tryOut(ServerPlayer player, Dungeon dungeon, String difficulty) {
        if (runOf(player.getUUID()) != null || isLoading(player.getUUID())) {
            return Optional.of(PlayerText.of(RunScreen.KEY + "in_another"));
        }
        Optional<Component> problem = entrance.problem(dungeon);
        if (problem.isPresent()) return problem;
        begin(player.server, dungeon, difficulty, List.of(player.getUUID()), false, false);
        return Optional.empty();
    }

    /** Ends the dungeon that a player is in. @param result WON, LOST or NONE. @return false when there is none */
    public boolean end(ServerPlayer player, com.storynpcs.domain.worldevent.EventState.Result result) {
        DungeonRun run = runOf(player.getUUID());
        if (run == null) return false;
        switch (result) {
            case WON -> run.win();
            case LOST -> run.lose("lost");
            case NONE -> {
                run.end(com.storynpcs.api.event.DungeonEvent.What.CANCELLED);
                runs.remove(run);
                save();
            }
        }
        return true;
    }

    /** On to the next room. @return false when the player is in no dungeon that goes on */
    public boolean skipRoom(ServerPlayer player) {
        DungeonRun run = runOf(player.getUUID());
        if (run == null || !run.isGoing()) return false;
        run.nextRoom();
        return true;
    }

    /** Brings somebody of the staff to a player who is in a dungeon. @return false when the player is in none */
    public boolean goTo(ServerPlayer staff, ServerPlayer player) {
        DungeonRun run = runOf(player.getUUID());
        if (run == null || !run.isHere(player)) return false;
        rememberHome(staff);
        Move.to(staff, run.level, player.position(), player.getYRot(), player.getXRot());
        return true;
    }

    /** The dungeon was deleted: its building goes too. The history of the files keeps it. Parties play to the end. */
    public void forget(MinecraftServer server, NamespacedId dungeon) {
        workshop.discard(server, dungeon);
        if (buildings == null) return;
        try {
            buildings.delete(dungeon);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("The building of the dungeon {} could not be deleted: {}", dungeon, e.toString());
        }
    }

    // ---- what others ask ----

    /** Whether some rules of regions come from here. */
    public boolean isPlayed() { return !runs.isEmpty(); }

    /** What is allowed at a place in a dungeon, how strong NPCs are there and what music plays. */
    public Optional<Region> regionAt(Level level, BlockPos at) { return Optional.ofNullable(runAt(level, at)).map(DungeonRun::asRegion); }

    /** Also for NPCs whose defeat hides them or makes them flee. */
    public void onDefeated(LivingEntity victim) {
        DungeonRun run = runAt(victim.level(), victim.blockPosition());
        if (run != null) run.onDefeated(victim);
    }

    /** Players who are in a dungeon right now, and which. */
    public Optional<NamespacedId> dungeonOf(ServerPlayer player) {
        DungeonRun run = runOf(player.getUUID());
        return run != null && run.isHere(player) ? Optional.of(run.file.getId()) : Optional.empty();
    }

    void playScene(@Nullable NamespacedId scene, ServerLevel level, EventPoint at) {
        if (scene == null) return;
        mod.getRegistry().getScene(scene).ifPresent(file -> mod.getSceneRuntime().start(file, level,
                BlockPos.containing(at.x(), at.y(), at.z()), level.getGameTime()));
    }

    <T> Optional<T> atRun(ServerPlayer player, Function<DungeonRun, T> use) {
        return Optional.ofNullable(runAt(player.level(), player.blockPosition())).map(use);
    }

    Collection<DungeonRun> runs() { return List.copyOf(runs); }

    // ---- the game ----

    /** What the journal of a player tells about dungeons. */
    public List<PlayerPanels.DungeonRow> journal(ServerPlayer player) {
        if (!ServerSettings.GUIDE_JOURNAL_DUNGEONS.get()) return List.of();
        return entrance.journal(player);
    }

    private void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !DungeonLand.isDungeon(player.level())) return;
        DungeonRun run = runAt(player.level(), player.blockPosition());
        if (run == null || !run.members.contains(player.getUUID())) return;
        event.setCanceled(true);
        DungeonRun.restore(player);
        // Not in the middle of the blow.
        player.server.tell(new TickTask(player.server.getTickCount(), () -> {
            if (player.isAlive() && run.isGoing() && run.isHere(player)) run.beaten(player);
        }));
    }

    private void onAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (!DungeonLand.isDungeon(victim.level())) return;
        if (workshop.isSafe(victim, event.getSource())) {
            event.setCanceled(true);
            return;
        }
        DungeonRun run = runAt(victim.level(), victim.blockPosition());
        if (run == null) return;
        if (run.isSafe(victim) && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
            return;
        }
        // By day the undead would burn before anybody met them.
        if (event.getSource().is(DamageTypeTags.IS_FIRE) && event.getSource().getEntity() == null && !victim.isInLava()
                && victim.getMobType() == MobType.UNDEAD && victim.level().isDay()
                && victim.level().canSeeSky(victim.blockPosition())) {
            victim.clearFire();
            event.setCanceled(true);
        }
    }

    /** How hard enemies hit; before armor, like the damage of their weapons. */
    private void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        DungeonRun run = runAt(victim.level(), victim.blockPosition());
        if (run == null || !(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == victim) return;
        double factor = run.damageFactor(attacker);
        if (factor != 1) event.setAmount((float) (event.getAmount() * factor));
    }

    private void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !DungeonLand.isDungeon(level)
                || event.getEntity() instanceof Player) return;
        Copy copy = workshop.siteAt(level, event.getEntity().blockPosition());
        if (copy != null) {
            if (event.getEntity() instanceof Mob mob) Workshop.hold(mob);
        } else if (event.loadedFromDisk()) {
            // Left over from a party that played here before.
            event.setCanceled(true);
        }
    }

    /** A creeper that blows up does not die, but it is gone. */
    private void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof Creeper creeper
                && creeper.getRemovalReason() == Entity.RemovalReason.DISCARDED) onDefeated(creeper);
    }

    private void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND) return;
        DungeonRun run = runAt(player.level(), event.getPos());
        if (run != null && run.onUse(player, event.getPos())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    /** So that nothing of it is left for the next party, and nothing is left out when a building is saved. */
    private void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !DungeonLand.isDungeon(level)) return;
        BlockPos at = event.getPos(), inside = at.subtract(DungeonLand.cornerNear(at.getX(), at.getZ()));
        if (inside.getX() < 0 || inside.getZ() < 0 || inside.getX() >= DungeonLand.SIZE || inside.getZ() >= DungeonLand.SIZE) {
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer player) {
                player.displayClientMessage(PlayerText.of(RunScreen.KEY + "build.beyond").withStyle(ChatFormatting.RED), true);
            }
            return;
        }
        for (Copy copy : state.copies) {
            if (copy.use != Copy.Use.FREE && level == DungeonLand.level(level.getServer(), copy.sky)
                    && copy.isOnLand(at.getX(), at.getZ())) copy.grow(at);
        }
    }

    private void onUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && DungeonLand.isDungeon(level) && event.getChunk() instanceof LevelChunk chunk) {
            workshop.onUnload(level, chunk);
        }
    }

    private void onSleep(PlayerSleepInBedEvent event) {
        if (DungeonLand.isDungeon(event.getEntity().level())) event.setResult(Player.BedSleepingProblem.NOT_POSSIBLE_HERE);
    }

    private void onSetSpawn(PlayerSetSpawnEvent event) {
        if (event.getSpawnLevel().equals(DungeonLand.Keys.NIGHT) || event.getSpawnLevel().equals(DungeonLand.Keys.DAY)) event.setCanceled(true);
    }

    /** Operators may look around here, so nobody sends them home later. But who only played here wants to go home too. */
    private void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !DungeonLand.isDungeon(player.level())) return;
        var server = player.level().getServer();
        server.tell(new TickTask(server.getTickCount(), () -> {
            if (store == null || player.hasDisconnected() || !DungeonLand.isDungeon(player.level())
                    || !state.homes.players.containsKey(player.getUUID())
                    || workshop.siteAt(player.level(), player.blockPosition()) != null) return;
            DungeonRun run = runAt(player.level(), player.blockPosition());
            if (run == null || !run.members.contains(player.getUUID())) bringHome(player);
        }));
    }

    private void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        entrance.forget(event.getEntity().getUUID());
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        DungeonRun run = runAt(player.level(), player.blockPosition());
        if (run != null) run.left(player);
    }
}

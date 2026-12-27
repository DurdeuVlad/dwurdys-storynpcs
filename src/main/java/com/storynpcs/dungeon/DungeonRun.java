package com.storynpcs.dungeon;

import com.storynpcs.StoryNpcs;
import com.storynpcs.ai.combat.NpcAttackOnSightGoal;
import com.storynpcs.api.event.DungeonEvent;
import com.storynpcs.command.OpLevel;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonDifficulty;
import com.storynpcs.domain.dungeon.DungeonPerson;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.dungeon.DungeonSerde;
import com.storynpcs.domain.dungeon.DungeonSpot;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.domain.worldevent.EventMoment;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.Payment;
import com.storynpcs.runtime.PlayerSound;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.worldevent.EventForce;
import com.storynpcs.zone.WorldCopy;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** One party in its own copy of a dungeon, from the first block to the way home. */
final class DungeonRun {

    static final int PERIOD = 10;
    private static final int SECOND = 20;
    /** Nobody needs long to look at a dungeon that is lost. */
    private static final int LOST_SECONDS = 10;
    /** So far below the building somebody has fallen out of it, and so far beside it they have left it. */
    private static final int BELOW = 8;
    private static final int BESIDE = 24;
    /** Enemies of a room at the same time; the others come when there is room. */
    private static final int MAX_ALIVE = 40;
    /** Whoever comes with a room appears so far around its middle at most. */
    private static final int MAX_DISTANCE = 14;
    private static final double FARTHEST = 160;
    private static final int GRACE_TICKS = 3 * SECOND;

    enum Phase { BUILDING, GOING, WON, LOST, OVER }

    /** @param home where it stands, which says in whose room it is */
    private record Standing(BlockPos home) {}

    final UUID id = UUID.randomUUID();
    /** As it was when the party went in; changes wait for the next party. */
    final Dungeon file;
    final DungeonDifficulty difficulty;
    final ServerLevel level;
    final Copy copy;
    /** Whether the server chose the dungeon. */
    final boolean random;
    /** Whether it costs, counts and rewards. Its owner can try it out without all that. */
    final boolean real;
    /** Who may be here, also when they are not right now. */
    final Set<UUID> members = new LinkedHashSet<>();

    private final StoryNpcs mod;
    private final Dungeons dungeons;
    private final Building building;
    private final Copying copying;
    private final RunScreen screen = new RunScreen();
    private final Region region;
    private final RegionArea bounds;
    private final Set<UUID> paid = new HashSet<>();
    private final Set<UUID> opened = new HashSet<>();
    private final Map<UUID, Standing> standing = new HashMap<>();
    private final EventForce force;

    private Phase phase = Phase.BUILDING;
    private List<ServerPlayer> inside = List.of();
    private final Map<UUID, Integer> safeUntil = new HashMap<>();
    private int strength = 1;
    private int ticks;
    private int beaten;
    private int emptyTicks;
    private int endTicks;

    private int room;
    private boolean roomOn;
    private int roomTicks;
    private int held;
    private boolean used;
    private List<EventSquad> squads = List.of();
    private final List<Integer> left = new ArrayList<>();
    private int total;
    private DungeonSpot checkpoint;
    private BlockPos chest;

    DungeonRun(StoryNpcs mod, Dungeons dungeons, Dungeon dungeon, String difficulty, ServerLevel level, Copy copy,
               Building building, java.util.Collection<UUID> members, boolean random, boolean real) {
        this.mod = mod;
        this.dungeons = dungeons;
        this.file = DungeonSerde.copy(dungeon);
        this.difficulty = file.difficulty(difficulty).orElse(file.getDifficulties().getFirst());
        this.level = level;
        this.copy = copy;
        this.building = building;
        this.members.addAll(members);
        this.random = random;
        this.real = real;
        this.force = new EventForce(mod, file.getId());
        this.checkpoint = file.getArrival();
        if (file.getRooms().isEmpty()) file.setRooms(List.of(new DungeonRoom()));
        this.copying = new Copying(level, copy, file, building);
        EventPoint corner = file.getCorner();
        BlockPos from = copy.block(corner.x(), corner.y(), corner.z());
        this.bounds = new RegionArea(from.getX(), from.getY(), from.getZ(), from.getX() + building.blocks().width() - 1,
                from.getY() + building.blocks().height() - 1, from.getZ() + building.blocks().length() - 1);
        this.region = region();
    }

    /** What is allowed here, how strong NPCs are and what music plays: like in a region around it all. */
    private Region region() {
        Region region = new Region(file.getId(), file.getName());
        var dimension = level.dimension().identifier();
        region.setDimension(NamespacedId.of(dimension.getNamespace(), dimension.getPath()));
        BlockPos corner = copy.corner();
        int border = (DungeonLand.SPACING - DungeonLand.SIZE) / 2;
        region.setAreas(List.of(new RegionArea(corner.getX() - border, RegionArea.LOWEST, corner.getZ() - border,
                corner.getX() + DungeonLand.SIZE + border - 1, RegionArea.HIGHEST, corner.getZ() + DungeonLand.SIZE + border - 1)));
        region.setShowName(false);
        region.setDiscoverable(false);
        region.setMusic(file.getMusic());
        if (difficulty.getLevel() > 0) {
            region.setMinLevel(difficulty.getLevel());
            region.setMaxLevel(difficulty.getLevel());
        }
        for (RegionRule rule : RegionRule.values()) region.setRule(rule, file.decision(rule));
        return region;
    }

    // ---- what others ask ----

    Phase phase() { return phase; }

    boolean isGoing() { return phase == Phase.GOING; }

    boolean isOver() { return phase == Phase.OVER; }

    Region asRegion() { return region; }

    int percent() { return copying.percent(); }

    /** Members who are in it right now. */
    List<ServerPlayer> inside() { return inside; }

    int seconds() { return ticks / SECOND; }

    /** Until it is lost, or -1 without a limit. */
    int secondsLeft() { return difficulty.getMinutes() == 0 ? -1 : Math.max(0, difficulty.getMinutes() * 60 - seconds()); }

    /** -1 without a limit. */
    int livesLeft() { return difficulty.getLives() == 0 ? -1 : Math.max(0, difficulty.getLives() - beaten); }

    int secondsToLeave() { return Math.max(0, endTicks / SECOND); }

    boolean hasChest() { return chest != null; }

    /** Counted from 0. */
    int roomNumber() { return room; }

    DungeonRoom room() { return file.getRooms().get(Math.min(room, file.getRooms().size() - 1)); }

    boolean isRoomOn() { return roomOn; }

    int roomSecondsLeft() {
        int passed = room().getGoal() == DungeonRoom.Goal.HOLD ? held : roomTicks / SECOND;
        return Math.max(0, room().getSeconds() - passed);
    }

    int enemiesLeft() { return left.stream().mapToInt(Integer::intValue).sum() + standingHere(); }

    float progress() {
        if (!isGoing()) return 1;
        if (roomOn && (room().getGoal() == DungeonRoom.Goal.HOLD || room().getGoal() == DungeonRoom.Goal.SURVIVE)) {
            return 1 - (float) roomSecondsLeft() / room().getSeconds();
        }
        if (roomOn && room().getGoal() == DungeonRoom.Goal.DEFEAT && total > 0) return (float) enemiesLeft() / total;
        return (float) room / file.getRooms().size();
    }

    boolean isHere(Entity who) { return who.level() == level && copy.isOnLand(who.getX(), who.getZ()); }

    // ---- the beginning ----

    void tick(long nanos) {
        if (phase != Phase.BUILDING) return;
        if (copying.go(nanos)) {
            populate();
            phase = Phase.GOING;
            boolean anybody = false;
            for (UUID member : List.copyOf(members)) {
                ServerPlayer player = level.getServer().getPlayerList().getPlayer(member);
                anybody |= player != null && enter(player);
            }
            if (!anybody) {
                end(DungeonEvent.What.CANCELLED);
                return;
            }
            look();
            strength = Math.max(1, inside.size());
            strengthenStanding();
            screen.begins(this);
            if (!file.getStarted().getText().isBlank()) tell(file.getStarted(), Component.empty());
            publish(DungeonEvent.What.STARTED);
            happens(file.getStarted());
        }
    }

    /** @return whether the player is in it now; otherwise they were told why not */
    boolean enter(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) return false;
        if (real && file.getPrice() > 0 && !paid.contains(player.getUUID())) {
            var missing = Payment.missing(player, file.getPriceItem(), file.getPrice());
            if (missing.isPresent()) {
                player.sendSystemMessage(missing.get().withStyle(ChatFormatting.RED));
                members.remove(player.getUUID());
                return false;
            }
            Payment.take(player, file.getPriceItem(), file.getPrice());
        }
        paid.add(player.getUUID());
        dungeons.rememberHome(player);
        toCheckpoint(player);
        return true;
    }

    private void toCheckpoint(ServerPlayer player) {
        DungeonSpot at = checkpoint;
        Move.to(player, level, copy.place(at.x(), at.y(), at.z()), at.yaw(), 0);
        safeUntil.put(player.getUUID(), level.getServer().getTickCount() + (int) (ServerSettings.DUNGEONS_SAFE_SECONDS.get() * SECOND));
    }

    /** In the first moments: the game may still be loading the place. */
    boolean isSafe(LivingEntity victim) {
        Integer until = safeUntil.get(victim.getUUID());
        return until != null && level.getServer().getTickCount() < until;
    }

    /** Brings in everybody who stands here from the beginning. */
    private void populate() {
        BlockPos corner = new BlockPos(bounds.x1(), bounds.y1(), bounds.z1());
        AABB box = new AABB(bounds.x1(), bounds.y1(), bounds.z1(), bounds.x2() + 1, bounds.y2() + 1, bounds.z2() + 1);
        try {
            WorldCopy.placeEntities(level, corner, new Vec3i(building.blocks().width(), building.blocks().height(),
                    building.blocks().length()), WorldCopy.readEntities(building.entities()), Rotation.NONE);
        } catch (IOException | RuntimeException e) {
            StoryNpcs.LOGGER.warn("Who stands around in the dungeon {} could not be brought in: {}", file.getId(), e.toString());
        }
        for (Entity entity : level.getEntities((Entity) null, box, one -> !(one instanceof Player))) {
            if (!(entity instanceof Mob mob)) continue;
            mark(mob);
            mob.setPersistenceRequired();
            if (mob instanceof Enemy) standing.put(mob.getUUID(), new Standing(mob.blockPosition()));
        }
        int number = file.numberOf(difficulty.getKey()) + 1;
        for (DungeonPerson person : file.getPeople()) {
            if (person.getFromDifficulty() > number) continue;
            if (!(EventForce.create(mod, level, person.getNpc()) instanceof StoryNpcEntity npc)
                    || npc.getDefinition().isEmpty()) {
                StoryNpcs.LOGGER.warn("The dungeon {} has the NPC {}, which does not exist", file.getId(), person.getNpc());
                continue;
            }
            Vec3 at = copy.place(person.getAt().x(), person.getAt().y(), person.getAt().z());
            npc.snapTo(at.x, at.y, at.z, person.getAt().yaw(), 0);
            npc.setYHeadRot(person.getAt().yaw());
            npc.setYBodyRot(person.getAt().yaw());
            npc.setStartPosition(npc.blockPosition());
            npc.getPersistentData().putBoolean(StoryNpcEntity.TRANSIENT_KEY, true);
            mark(npc);
            if (level.addFreshEntity(npc) && isEnemy(npc, person)) {
                standing.put(npc.getUUID(), new Standing(npc.blockPosition()));
            }
        }
    }

    private void mark(Mob mob) { mob.getPersistentData().putString(EventForce.EVENT_KEY, file.getId().toString()); }

    private boolean isEnemy(StoryNpcEntity npc, DungeonPerson person) {
        return switch (person.getCounts()) {
            case YES -> true;
            case NO -> false;
            // The fight of a boss begins when somebody comes near, whatever its faction thinks of players.
            case IF_HOSTILE -> npc.getDefinition().map(NpcDefinition::getBoss).filter(BossFight::isEnabled).isPresent()
                    || members.stream().map(level.getServer().getPlayerList()::getPlayer)
                    .anyMatch(player -> player != null && NpcAttackOnSightGoal.isEnemy(npc, player));
        };
    }

    private void strengthenStanding() {
        for (UUID who : standing.keySet()) {
            if (level.getEntity(who) instanceof Mob mob) EventForce.strengthen(mob, health(mob));
        }
    }

    /** Its own file says how a boss grows with the players. */
    private double health(@Nullable Mob mob) {
        return difficulty.getHealthPercent() / 100.0
                * (mob != null && EventForce.isGrowingBoss(mob) ? 1 : file.getGrowth().health(strength));
    }

    /** How much more somebody in here hurts. */
    double damageFactor(LivingEntity attacker) {
        if (phase != Phase.GOING || attacker instanceof Player || attacker instanceof Mob mob && EventForce.belongsToPlayer(mob)) {
            return 1;
        }
        return difficulty.getDamagePercent() / 100.0
                * (EventForce.isGrowingBoss(attacker) ? 1 : file.getGrowth().damage(strength));
    }

    // ---- time goes on ----

    /** Every {@link #PERIOD} ticks. */
    void tickGame() {
        if (phase == Phase.BUILDING || phase == Phase.OVER) return;
        look();
        for (ServerPlayer player : inside) keepInside(player);
        if (phase == Phase.GOING) {
            ticks += PERIOD;
            emptyTicks = inside.isEmpty() ? emptyTicks + PERIOD : 0;
            if (emptyTicks >= ServerSettings.DUNGEONS_EMPTY_SECONDS.get() * SECOND) {
                end(DungeonEvent.What.CANCELLED);
                return;
            }
            if (difficulty.getMinutes() > 0 && ticks >= difficulty.getMinutes() * 60 * SECOND) {
                lose("lost_time");
                return;
            }
            force.takeStock(level).forEach(this::squadBeaten);
            standing.keySet().removeIf(who -> !(level.getEntity(who) instanceof Mob mob) || !mob.isAlive()
                    || EventForce.belongsToPlayer(mob));
            tickRoom();
            if (phase == Phase.GOING && room().isShowPlace()) showPlace();
        } else {
            if (chest != null) {
                inside.stream().filter(player -> !opened.contains(player.getUUID())).forEach(player -> PlaceMarks.on(player, chest));
            }
            endTicks -= PERIOD;
            if (endTicks <= 0 || inside.isEmpty()) {
                end(null);
                return;
            }
        }
        screen.show(this);
    }

    private void look() {
        List<ServerPlayer> there = new ArrayList<>();
        for (UUID member : members) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(member);
            if (player != null && isHere(player)) there.add(player);
        }
        for (ServerPlayer player : inside) {
            // Whoever dies, or joins again, is a new player for the server.
            if (there.stream().noneMatch(one -> one.getUUID().equals(player.getUUID()))) isGone(player.getUUID());
        }
        inside = List.copyOf(there);
    }

    /** Somebody went home, was teleported away by another mod, or lost the connection. */
    private void isGone(UUID who) {
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(who);
        if (player == null) return;
        if (phase == Phase.WON) {
            left(player);
        } else if (phase == Phase.GOING && members.contains(who)) {
            player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "you_can_return", file.getName())
                    .withStyle(style -> style.withColor(ChatFormatting.GRAY).withClickEvent(new ClickEvent.RunCommand("/storynpcs dungeon return"))));
        }
    }

    /** Where to go next, where to stand, or what to use. */
    private void showPlace() {
        DungeonRoom now = room();
        boolean showArea = now.getArea() != null && (!roomOn || now.getGoal() == DungeonRoom.Goal.HOLD);
        boolean showBlock = roomOn && now.getGoal() == DungeonRoom.Goal.USE;
        for (ServerPlayer player : inside) {
            if (showArea) PlaceMarks.around(player, copy.inWorld(now.getArea()));
            if (showBlock) PlaceMarks.on(player, copy.block(now.getBlock().x(), now.getBlock().y(), now.getBlock().z()));
        }
    }

    private void keepInside(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player.isCreative()) return;
        BlockPos at = player.blockPosition();
        if (at.getY() < bounds.y1() - BELOW) {
            if (phase == Phase.GOING) beaten(player);
            else toCheckpoint(player);
        } else if (at.getX() < bounds.x1() - BESIDE || at.getX() > bounds.x2() + BESIDE
                || at.getZ() < bounds.z1() - BESIDE || at.getZ() > bounds.z2() + BESIDE) {
            toCheckpoint(player);
            say(player, "outside", ChatFormatting.YELLOW);
        }
    }

    // ---- rooms ----

    private void tickRoom() {
        DungeonRoom now = room();
        RegionArea area = now.getArea() == null ? null : copy.inWorld(now.getArea());
        if (!roomOn) {
            if (area == null || inside.stream().anyMatch(player -> isPlaying(player) && contains(area, player))) begin(now);
            else return;
        }
        roomTicks += PERIOD;
        boolean second = roomTicks % SECOND == 0;
        fight(area, second);
        if (second && now.getGoal() == DungeonRoom.Goal.HOLD && area != null
                && inside.stream().anyMatch(player -> isPlaying(player) && contains(area, player))
                && enemies().stream().noneMatch(enemy -> contains(area, enemy))) held++;
        boolean done = switch (now.getGoal()) {
            // Whoever stands here may still be on the way into the world in the first moment.
            case DEFEAT -> enemiesLeft() == 0 && (total > 0 || ticks > GRACE_TICKS);
            case REACH -> true;
            case USE -> used;
            case SURVIVE -> roomTicks >= now.getSeconds() * SECOND;
            case HOLD -> held >= now.getSeconds();
        };
        if (done) nextRoom();
    }

    private static boolean isPlaying(ServerPlayer player) { return player.isAlive() && !player.isSpectator(); }

    private static boolean contains(RegionArea area, Entity who) {
        return area.contains(who.getBlockX(), who.getBlockY(), who.getBlockZ());
    }

    private void begin(DungeonRoom now) {
        roomOn = true;
        roomTicks = 0;
        held = 0;
        used = false;
        squads = now.getEnemies().stream().map(this::inWorld).toList();
        left.clear();
        for (EventSquad squad : squads) left.add(count(squad));
        total = enemiesLeft();
        if (now.getCheckpoint() != null) checkpoint = now.getCheckpoint();
        dungeons.playScene(now.getScene(), level, middle(now));
        screen.roomBegins(this);
        publish(DungeonEvent.What.ROOM);
    }

    private EventSquad inWorld(EventSquad squad) {
        EventSquad moved = new EventSquad(squad.getId(), squad.getCount());
        moved.setFixed(squad.isFixed());
        moved.setAfterSeconds(squad.getAfterSeconds());
        if (squad.getAt() != null) moved.setAt(inWorld(squad.getAt()));
        return moved;
    }

    private EventPoint inWorld(EventPoint at) {
        Vec3 place = copy.place(at.x(), at.y(), at.z());
        return new EventPoint(place.x, place.y, place.z);
    }

    private int count(EventSquad squad) {
        if (squad.isFixed()) return squad.getCount();
        return Math.max(1, Math.round(file.getGrowth().count(squad.getCount(), strength) * difficulty.getCountPercent() / 100F));
    }

    /** On the floor in the middle of a room; without an area where the players are. */
    private EventPoint middle(DungeonRoom now) {
        RegionArea area = now.getArea();
        if (area != null) {
            return inWorld(new EventPoint((area.x1() + area.x2() + 1) / 2.0, area.isWholeHeight() ? checkpoint.y() : area.y1() + 1,
                    (area.z1() + area.z2() + 1) / 2.0));
        }
        return inside.stream().filter(DungeonRun::isPlaying).findFirst()
                .map(player -> new EventPoint(player.getX(), player.getY(), player.getZ()))
                .orElseGet(() -> inWorld(new EventPoint(checkpoint.x(), checkpoint.y(), checkpoint.z())));
    }

    private void fight(@Nullable RegionArea area, boolean second) {
        if (squads.isEmpty() && standing.isEmpty() || inside.isEmpty()) return;
        EventPoint middle = middle(room());
        int distance = area == null ? MAX_DISTANCE / 2 : Math.clamp((long)
                (Math.min(area.x2() - area.x1(), area.z2() - area.z1()) * 0.4), 2, MAX_DISTANCE);
        force.refill(level, squads, left, number -> roomTicks >= squads.get(number).getAfterSeconds() * SECOND, middle,
                distance, MAX_ALIVE, health(null));
        if (!second) return;
        List<ServerPlayer> targets = inside.stream().filter(player -> isPlaying(player) && !player.isCreative()).toList();
        force.drive(level, targets, middle, distance + 4, FARTHEST);
        int shown = enemiesLeft();
        force.glow(level, shown);
        boolean shines = room().getGoal() == DungeonRoom.Goal.DEFEAT && shown <= ServerSettings.EVENTS_GLOW_LAST.get();
        standing.forEach((who, one) -> {
            if (level.getEntity(who) instanceof Mob mob && mob.hasGlowingTag() != (shines && isOfRoom(one))) {
                mob.setGlowingTag(!mob.hasGlowingTag());
            }
        });
    }

    private List<Mob> enemies() {
        List<Mob> all = new ArrayList<>(force.present(level));
        for (UUID who : standing.keySet()) if (level.getEntity(who) instanceof Mob mob) all.add(mob);
        return all;
    }

    private boolean isOfRoom(Standing one) {
        // Without any room that was planned, the whole building is one.
        if (room().getArea() == null) return room().getGoal() == DungeonRoom.Goal.DEFEAT && room().getEnemies().isEmpty();
        RegionArea area = copy.inWorld(room().getArea());
        return area.contains(one.home().getX(), one.home().getY(), one.home().getZ());
    }

    private int standingHere() {
        return !roomOn || room().getGoal() != DungeonRoom.Goal.DEFEAT ? 0
                : (int) standing.values().stream().filter(this::isOfRoom).count();
    }

    /** The room is done, or somebody with a command says so. */
    void nextRoom() {
        if (phase != Phase.GOING) return;
        force.leave(level);
        for (RegionArea box : room().getOpens()) open(copy.inWorld(box));
        squads = List.of();
        left.clear();
        total = 0;
        if (room + 1 >= file.getRooms().size()) {
            win();
            return;
        }
        room++;
        roomOn = false;
        for (ServerPlayer player : inside) {
            PlayerSound.play(player, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.8F, 1.2F);
        }
    }

    /** A gate disappears. */
    private void open(RegionArea box) {
        boolean opens = false;
        for (BlockPos pos : BlockPos.betweenClosed(box.x1(), Math.max(box.y1(), level.getMinY()), box.z1(),
                box.x2(), Math.min(box.y2(), level.getMaxY()), box.z2())) {
            var state = level.getBlockState(pos);
            if (state.isAir()) continue;
            opens = true;
            level.levelEvent(net.minecraft.world.level.block.LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
        if (opens) {
            level.playSound(null, (box.x1() + box.x2()) / 2.0, box.y1(), (box.z1() + box.z2()) / 2.0,
                    SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 2, 0.6F);
        }
    }

    // ---- what players do ----

    /** @return whether the click was for the dungeon, and nothing else should come of it */
    boolean onUse(ServerPlayer player, BlockPos at) {
        if (!members.contains(player.getUUID())) return false;
        if (chest != null && (at.equals(chest))) {
            openChest(player);
            return true;
        }
        if (phase != Phase.GOING || !roomOn || used || room().getGoal() != DungeonRoom.Goal.USE) return false;
        EventPoint wanted = room().getBlock();
        if (!copy.block(wanted.x(), wanted.y(), wanted.z()).equals(at)) return false;
        if (room().getItem() != null) {
            if (Payment.held(player, room().getItem()) < room().getItemCount()) {
                player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "needs_item", Payment.amount(player.registryAccess(),
                        room().getItem(), room().getItemCount())).withStyle(ChatFormatting.RED), true);
                return true;
            }
            Payment.take(player, room().getItem(), room().getItemCount());
        }
        used = true;
        return false;
    }

    /** Also for NPCs whose defeat hides them or makes them flee. */
    void onDefeated(LivingEntity victim) {
        UUID who = victim.getUUID();
        int squad = force.beaten(who);
        if (squad >= 0) squadBeaten(squad);
        else if (standing.remove(who) == null) return;
        if (victim.isAlive() && victim instanceof StoryNpcEntity npc) EventForce.sendAway(npc, level);
    }

    private void squadBeaten(int squad) {
        if (squad < left.size()) left.set(squad, Math.max(0, left.get(squad) - 1));
    }

    /** Somebody would have died, or fell out of the building. They keep their things and come back. */
    void beaten(ServerPlayer player) {
        beaten++;
        restore(player);
        toCheckpoint(player);
        PlayerSound.play(player, SoundEvents.PLAYER_DEATH, SoundSource.PLAYERS, 1, 1);
        publish(DungeonEvent.What.PLAYER_BEATEN);
        if (difficulty.getLives() > 0 && beaten >= difficulty.getLives()) {
            lose("lost_lives");
            return;
        }
        for (ServerPlayer one : inside) {
            one.sendSystemMessage(PlayerText.of(RunScreen.KEY + (livesLeft() < 0 ? "beaten" : "beaten_lives"),
                    player.getDisplayName(), livesLeft()).withStyle(ChatFormatting.YELLOW));
        }
    }

    static void restore(ServerPlayer player) {
        player.setHealth(player.getMaxHealth());
        player.clearFire();
        player.setAirSupply(player.getMaxAirSupply());
        player.setTicksFrozen(0);
        for (MobEffectInstance effect : List.copyOf(player.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) player.removeEffect(effect.getEffect());
        }
        player.getFoodData().eat(4, 0.5F);
    }

    // ---- the end ----

    void win() {
        if (phase != Phase.GOING) return;
        phase = Phase.WON;
        endTicks = (int) (ServerSettings.DUNGEONS_LEAVE_SECONDS.get() * SECOND);
        force.leave(level);
        List<ServerPlayer> winners = inside.stream().filter(player -> !player.isSpectator()).toList();
        if (file.getChest() != null) placeChest();
        screen.ends(this);
        tell(file.getWon(), PlayerText.of(RunScreen.KEY + "won", file.getName(), RunScreen.clock(seconds()))
                .withStyle(ChatFormatting.GREEN));
        for (ServerPlayer player : winners) dungeons.finished(player, this);
        publish(DungeonEvent.What.WON);
        happens(file.getWon());
        if (chest == null) winners.forEach(this::openChest);
    }

    private void placeChest() {
        DungeonSpot at = file.getChest();
        chest = copy.block(at.x(), at.y(), at.z());
        if (!level.getBlockState(chest).hasBlockEntity()) {
            // The front of a chest shows where somebody would look who stands in its place.
            level.setBlock(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.fromYRot(at.yaw())),
                    Block.UPDATE_ALL);
        }
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, chest.getX() + 0.5, chest.getY() + 1, chest.getZ() + 0.5,
                40, 0.4, 0.5, 0.4, 0.2);
    }

    /** Everybody gets what is theirs, once. */
    private void openChest(ServerPlayer player) {
        if (!opened.add(player.getUUID())) {
            player.sendSystemMessage(PlayerText.of(RunScreen.KEY + "chest_empty").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (chest != null) PlayerSound.play(player, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.7F, 1);
        dungeons.reward(player, this);
    }

    /** @param why the last part of the key of the message */
    void lose(String why) {
        if (phase != Phase.GOING) return;
        phase = Phase.LOST;
        endTicks = LOST_SECONDS * SECOND;
        force.leave(level);
        inside.forEach(DungeonRun::restore);
        screen.ends(this);
        tell(file.getLost(), PlayerText.of(RunScreen.KEY + why, file.getName()).withStyle(ChatFormatting.RED));
        publish(DungeonEvent.What.LOST);
        happens(file.getLost());
    }

    /** Everybody goes home and the land is free again. @param what is told to others; null when they know already */
    void end(@Nullable DungeonEvent.What what) {
        if (phase == Phase.OVER) return;
        if (phase == Phase.WON) inside.stream().filter(player -> !opened.contains(player.getUUID())).forEach(this::openChest);
        if (what != null) publish(what);
        screen.hide();
        phase = Phase.OVER;
        look();
        for (ServerPlayer player : inside) dungeons.bringHome(player);
        inside = List.of();
        Copying.clear(level, copy.inWorld(copy.built));
        copying.close();
        copy.use = Copy.Use.FREE;
    }

    /** While the server stops: the players are found and brought home when they join again. */
    void forget() {
        screen.hide();
        copying.close();
        copy.use = Copy.Use.FREE;
    }

    /** Somebody goes home before the end: nobody loses what they have won. */
    void left(ServerPlayer player) {
        if (phase == Phase.WON && members.contains(player.getUUID()) && !opened.contains(player.getUUID())) openChest(player);
    }

    // ---- what happens around it ----

    private void happens(EventMoment moment) {
        DungeonSpot at = file.getArrival();
        EventPoint place = inWorld(new EventPoint(at.x(), at.y(), at.z()));
        dungeons.playScene(moment.getScene(), level, place);
        var source = level.getServer().createCommandSourceStack().withSource(CommandSource.NULL).withLevel(level)
                .withPosition(new Vec3(place.x(), place.y(), place.z())).withPermission(OpLevel.permissions(4)).withSuppressedOutput();
        for (String command : moment.getCommands()) {
            String line = command.trim().replace("%x%", "" + Mth.floor(place.x())).replace("%y%", "" + Mth.floor(place.y()))
                    .replace("%z%", "" + Mth.floor(place.z()));
            if (!line.isBlank()) level.getServer().getCommands().performPrefixedCommand(source, line.startsWith("/") ? line.substring(1) : line);
        }
        Identifier sound = moment.getSound().isBlank() ? null : Identifier.tryParse(moment.getSound());
        if (sound != null) {
            BuiltInRegistries.SOUND_EVENT.getOptional(sound).ifPresent(known ->
                    inside.forEach(player -> PlayerSound.play(player, known, SoundSource.AMBIENT, 1, 1)));
        }
    }

    private void tell(EventMoment moment, Component usual) {
        Component line = moment.getText().isBlank() ? usual : Component.literal(moment.getText());
        inside.forEach(player -> player.sendSystemMessage(line));
    }

    private static void say(ServerPlayer player, String key, ChatFormatting color) {
        player.sendSystemMessage(PlayerText.of(RunScreen.KEY + key).withStyle(color), true);
    }

    private void publish(DungeonEvent.What what) {
        mod.getEventPublisher().publish(new DungeonEvent(id, file.getId(), difficulty.getKey(), what, room + 1,
                inside.stream().map(Entity::getUUID).toList(), seconds()));
    }
}

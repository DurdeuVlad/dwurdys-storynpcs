package com.storynpcs.runtime.worldevent;

import com.storynpcs.StoryNpcs;
import com.storynpcs.ai.NpcErrandGoal;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.worldevent.EventGrowth;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.Footway;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntPredicate;

/**
 * The enemies of one event, or of one room of a dungeon, that are in the world right now. How many there
 * should be stands in the state of the event; whoever got lost with an unloaded chunk or a server stop comes back here.
 */
public final class EventForce {

    /** Marks everybody who came with an event. They never come back from the disk. */
    public static final String EVENT_KEY = "storynpcs:world_event";
    private static final String HEALTH = "storynpcs:event_health";
    private static final UUID HEALTH_KEY = UUID.nameUUIDFromBytes(HEALTH.getBytes(StandardCharsets.UTF_8));

    /** So many appear at once, so that a big wave is no lag spike. */
    private static final int AT_ONCE = 5;
    /** After so many looks without finding room, they appear right at the middle. */
    private static final int PATIENCE = 20;
    private static final double SEES = 32;
    private static final int STUCK_SECONDS = 30;
    /** Who has somebody to fight walks up and down where it is shut in. */
    private static final double ROOM_BLOCKS = 8;
    private static final int THREAT = 50;

    private static final class Soldier {
        final int squad;
        Vec3 lastSeen;
        int stillFor;

        Soldier(int squad, Vec3 at) {
            this.squad = squad;
            this.lastSeen = at;
        }
    }

    private final StoryNpcs mod;
    private final NamespacedId event;
    private final Map<UUID, Soldier> soldiers = new HashMap<>();
    private int noRoom;

    public EventForce(StoryNpcs mod, NamespacedId event) {
        this.mod = mod;
        this.event = event;
    }

    public int alive() { return soldiers.size(); }

    public boolean has(UUID entity) { return soldiers.containsKey(entity); }

    /** @return the squad of the one who was beaten, or -1 when it was none of them */
    public int beaten(UUID entity) {
        Soldier gone = soldiers.remove(entity);
        return gone == null ? -1 : gone.squad;
    }

    public List<Mob> present(ServerLevel level) {
        List<Mob> there = new ArrayList<>();
        for (UUID id : soldiers.keySet()) {
            if (level.getEntity(id) instanceof Mob mob && mob.isAlive()) there.add(mob);
        }
        return there;
    }

    /** Forgets those who are no longer in the world. @return squads of those whom a player has taken over */
    public List<Integer> takeStock(ServerLevel level) {
        List<Integer> tamed = new ArrayList<>();
        soldiers.entrySet().removeIf(entry -> {
            if (!(level.getEntity(entry.getKey()) instanceof Mob mob) || mob.isRemoved()) return true;
            if (!belongsToPlayer(mob)) return false;
            mob.getPersistentData().remove(EVENT_KEY);
            tamed.add(entry.getValue().squad);
            return true;
        });
        return tamed;
    }

    /** Hired or tamed. A name tag is not enough, or every raid could be ended with a few of them. */
    public static boolean belongsToPlayer(Mob mob) {
        return mob instanceof StoryNpcEntity npc ? npc.isHired()
                : mob instanceof OwnableEntity pet && pet.getOwnerUUID() != null;
    }

    /** It disappears, unless a player has taken it over. */
    public static void sendAway(Mob mob, ServerLevel level) {
        if (belongsToPlayer(mob)) return;
        level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY(0.5), mob.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
        mob.discard();
    }

    // ---- they come ----

    /**
     * Brings in who is missing.
     *
     * @param left   how many of each squad are not beaten yet
     * @param isDue  whether the time of a squad has come
     * @param middle where they appear around
     * @param health how much more they can take than they otherwise could
     */
    public void refill(ServerLevel level, List<EventSquad> squads, List<Integer> left, IntPredicate isDue, EventPoint middle,
                int distance, int maxAlive, double health) {
        int room = Math.min(maxAlive - soldiers.size(), AT_ONCE);
        for (int i = 0; i < squads.size() && room > 0; i++) {
            if (!isDue.test(i)) continue;
            int squad = i;
            int missing = left.get(i) - (int) soldiers.values().stream().filter(one -> one.squad == squad).count();
            for (; missing > 0 && room > 0; missing--, room--) {
                if (!bring(level, squads.get(i), i, middle, distance, health)) break;
            }
        }
    }

    /** Whether the file names somebody who exists here. */
    public static boolean isKnown(StoryNpcs mod, NamespacedId id) {
        return mod.getRegistry().getNpc(id).isPresent() || BuiltInRegistries.ENTITY_TYPE.containsKey(resource(id));
    }

    /** Whether a peaceful world has no place for it. */
    public static boolean isMonster(StoryNpcs mod, NamespacedId id) {
        return mod.getRegistry().getNpc(id).isEmpty() && BuiltInRegistries.ENTITY_TYPE.getOptional(resource(id))
                .filter(type -> !type.getCategory().isFriendly()).isPresent();
    }

    private static ResourceLocation resource(NamespacedId id) {
        return new ResourceLocation(id.getNamespace(), id.getPath());
    }

    public static @Nullable Mob create(StoryNpcs mod, ServerLevel level, NamespacedId id) {
        if (mod.getRegistry().getNpc(id).isPresent()) {
            StoryNpcEntity npc = StoryNpcRegistry.STORY_NPC.get().create(level);
            if (npc != null) npc.setDefinitionId(id.toString());
            return npc;
        }
        return BuiltInRegistries.ENTITY_TYPE.getOptional(resource(id))
                .filter(type -> type != StoryNpcRegistry.STORY_NPC.get())
                .map(type -> type.create(level)).filter(entity -> entity instanceof Mob && !(entity instanceof EnderDragon))
                .map(Mob.class::cast).orElse(null);
    }

    private boolean bring(ServerLevel level, EventSquad squad, int number, EventPoint middle, int distance,
                          double health) {
        Mob mob = create(mod, level, squad.getId());
        if (mob == null) return false;
        // It would be gone at once.
        if (level.getDifficulty() == Difficulty.PEACEFUL && isMonster(mod, squad.getId())) return false;
        EventPoint around = squad.getAt() == null ? middle : squad.getAt();
        double from = squad.getAt() != null ? 0 : distance * 0.75;
        double to = squad.getAt() != null ? 3 : Math.max(2, distance * 1.2);
        Vec3 place = EventGround.around(level, around, from, to, mob);
        if (place == null && ++noRoom > PATIENCE) place = EventGround.around(level, middle, 0, 4, null);
        if (place == null) return false;
        noRoom = 0;
        if (!add(level, mob, place, event)) return false;
        if (!isGrowingBoss(mob)) strengthen(mob, health);
        soldiers.put(mob.getUUID(), new Soldier(number, place));
        level.sendParticles(ParticleTypes.POOF, place.x, place.y + mob.getBbHeight() / 2, place.z, 8, 0.3, 0.5, 0.3, 0.02);
        return true;
    }

    /** Somebody who belongs to an event comes into the world. */
    static boolean add(ServerLevel level, Mob mob, Vec3 place, NamespacedId event) {
        mob.moveTo(place.x, place.y, place.z, level.random.nextFloat() * 360, 0);
        mob.getPersistentData().putString(EVENT_KEY, event.toString());
        if (mob instanceof StoryNpcEntity) {
            mob.getPersistentData().putBoolean(StoryNpcEntity.TRANSIENT_KEY, true);
        } else {
            net.minecraftforge.event.ForgeEventFactory.onFinalizeSpawn(mob, level,
                    level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.EVENT, null, null);
            mob.setPersistenceRequired();
            mob.setCanPickUpLoot(false); // or it would carry a player's things out of the world
        }
        return level.tryAddFreshEntityWithPassengers(mob);
    }

    static double health(EventGrowth growth, int players) {
        return ServerSettings.EVENTS_HEALTH_PERCENT.get() / 100.0
                * (ServerSettings.EVENTS_GROW.get() ? growth.health(players) : 1);
    }

    /** Its own file says how a boss grows with the players. */
    public static boolean isGrowingBoss(Entity entity) {
        return entity instanceof StoryNpcEntity npc && npc.bossBattle().boss() != null;
    }

    public static void strengthen(Mob mob, double factor) {
        var health = mob.getAttribute(Attributes.MAX_HEALTH);
        if (health == null || factor == 1) return;
        health.removeModifier(HEALTH_KEY);
        health.addTransientModifier(new AttributeModifier(HEALTH_KEY, HEALTH, factor - 1,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
        mob.setHealth(mob.getMaxHealth());
    }

    // ---- they fight ----

    /**
     * Once a second: whoever has nobody to fight looks for somebody, or goes where the event is.
     *
     * @param targets whom they are after: players, and NPCs that are to be protected
     * @param goal    where they go when they see none of them
     * @param near    how near to it is near enough
     */
    public void drive(ServerLevel level, Collection<? extends LivingEntity> targets, EventPoint goal, double near, double farthest) {
        List<UUID> lost = new ArrayList<>();
        Vec3 there = EventGround.vec(goal);
        soldiers.forEach((id, soldier) -> {
            if (!(level.getEntity(id) instanceof Mob mob) || !mob.isAlive()) return;
            double way = mob.position().distanceTo(there);
            if (way > farthest) {
                lost.add(id);
                return;
            }
            LivingEntity foe = target(level, mob);
            if (foe != null) {
                if (mob.position().distanceTo(soldier.lastSeen) > ROOM_BLOCKS) {
                    soldier.stillFor = 0;
                    soldier.lastSeen = mob.position();
                }
                if (++soldier.stillFor <= STUCK_SECONDS) return;
                soldier.stillFor = 0;
                // Who is shut in, or shoots from a roof that nobody can climb, would make the event last for ever.
                if (!Footway.leads(mob, foe.blockPosition())) lost.add(id);
                return;
            }
            LivingEntity enemy = targets.stream().filter(target -> target.isAlive() && mob.distanceToSqr(target) < SEES * SEES)
                    .min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
            if (enemy != null) attack(mob, enemy);
            if (way > near && !hasTarget(level, mob)) {
                soldier.stillFor = mob.position().distanceTo(soldier.lastSeen) < 1 ? soldier.stillFor + 1 : 0;
                if (soldier.stillFor > STUCK_SECONDS) lost.add(id);
                go(mob, there, 1);
            } else if (mob instanceof StoryNpcEntity npc && npc.getErrand().isPending()) {
                npc.getErrand().forget();
            }
            soldier.lastSeen = mob.position();
        });
        // They come again from another side.
        lost.forEach(id -> {
            soldiers.remove(id);
            if (level.getEntity(id) instanceof Mob mob) sendAway(mob, level);
        });
    }

    static boolean hasTarget(ServerLevel level, Mob mob) { return target(level, mob) != null; }

    private static @Nullable LivingEntity target(ServerLevel level, Mob mob) {
        LivingEntity target = mob instanceof StoryNpcEntity npc
                ? npc.getThreatManager().getCurrentTarget().map(level::getEntity)
                        .filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast).orElse(null)
                : mob.getTarget();
        return target != null && target.isAlive() ? target : null;
    }

    private static void attack(Mob mob, LivingEntity target) {
        if (mob instanceof StoryNpcEntity npc) npc.getThreatManager().addThreat(target.getUUID(), THREAT);
        else mob.setTarget(target);
    }

    static void go(Mob mob, Vec3 to, double speed) {
        if (mob instanceof StoryNpcEntity npc) {
            npc.setStartPosition(net.minecraft.core.BlockPos.containing(to)); // its home, or it would walk back
            npc.getErrand().send(new NpcErrandGoal.Errand(EVENT_KEY, to, null, speed, arrived -> { }));
        } else if (mob.getNavigation().isDone() || !to.closerThan(Vec3.atBottomCenterOf(mob.getNavigation().getTargetPos()), 3)) {
            // An animal that strolls off is called back.
            mob.getNavigation().moveTo(to.x, to.y, to.z, speed);
        }
    }

    /** The last ones shine through walls, so that nobody searches for them. */
    public void glow(ServerLevel level, int left) {
        boolean shines = left <= ServerSettings.EVENTS_GLOW_LAST.get();
        for (Mob mob : present(level)) if (mob.hasGlowingTag() != shines) mob.setGlowingTag(shines);
    }

    // ---- they go ----

    /** Those who are here stay on as others: of each squad as many as there are of its kind. */
    void becomeOccupiers(ServerLevel level, List<EventSquad> before, List<EventSquad> after, List<Integer> wanted) {
        Map<UUID, Soldier> kept = new HashMap<>();
        for (int i = 0; i < after.size(); i++) {
            int open = wanted.get(i);
            for (var entry : soldiers.entrySet()) {
                if (open == 0) break;
                int squad = entry.getValue().squad;
                if (kept.containsKey(entry.getKey()) || squad >= before.size()
                        || !before.get(squad).getId().equals(after.get(i).getId())) continue;
                kept.put(entry.getKey(), new Soldier(i, entry.getValue().lastSeen));
                open--;
            }
        }
        List<Mob> there = present(level);
        soldiers.clear();
        soldiers.putAll(kept);
        for (Mob mob : there) if (!kept.containsKey(mob.getUUID())) sendAway(mob, level);
    }

    public void leave(ServerLevel level) {
        List<Mob> there = present(level);
        soldiers.clear();
        there.forEach(mob -> sendAway(mob, level));
    }
}

package com.storynpcs.runtime.boss;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.api.event.NpcBossFightEvent;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.boss.BossLook;
import com.storynpcs.domain.boss.BossPhase;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.job.SummonerWork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The fight of one boss, from the first blow to its defeat or until nobody is left. It lives with the
 * entity and is never saved: after a restart a wounded boss is well again and waits for the next fight.
 */
public final class BossBattle {

    private static final ResourceLocation HEALTH = new ResourceLocation(StoryNpcs.MOD_ID, "boss_health");
    /** 1.20.1 knows modifiers by UUID. */
    private static final UUID HEALTH_KEY =
            UUID.nameUUIDFromBytes(HEALTH.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final int CENSUS_TICKS = 10;
    /** Enough for the boss to go on with somebody who only hides. */
    private static final int THREAT_OF_PRESENCE = 50;
    /** How far a boss looks for somebody to fight when a command begins the fight. */
    private static final double CALL_BLOCKS = 32;
    /** The boss stands still for the beginning of a phase, but not for the whole of a long shield. */
    private static final int MAX_STAGGER_TICKS = 60;
    private static final double MAX_WAY_HOME = 3.0;

    private final StoryNpcEntity npc;
    private final BossMoves moves;

    private boolean seen;
    private boolean running;
    private int phase;
    private long phaseSince;
    private long staggerUntil;
    private Vec3 centre = Vec3.ZERO;
    private final Set<UUID> fought = new HashSet<>();
    private List<ServerPlayer> fighters = List.of();
    private long emptySince = -1;
    /** A command began the fight, and nobody has joined it yet. */
    private boolean awaitsFighter;
    /** Themselves and not their ids: those in a chunk that unloads can no longer be found in the level. */
    private final Set<Mob> helpers = new HashSet<>();

    private long shieldUntil;
    /** What still breaks the shield; 0 when damage does not. */
    private double shieldLeft;
    private boolean shieldNeedsHelpers;
    private long lastRefusal = Long.MIN_VALUE;

    public BossBattle(StoryNpcEntity npc) {
        this.npc = npc;
        this.moves = new BossMoves(npc, this);
    }

    // ---- what others ask ----

    public boolean isRunning() { return running; }

    /** The phase that runs, counted from 1; 0 without a fight or without phases. */
    public int phaseNumber() { return running && boss() != null && boss().phase(phase) != null ? phase + 1 : 0; }

    /** How many players have fought since it began. */
    public int players() { return fought.size(); }

    /** Fighters who are alive and in the arena. */
    public List<ServerPlayer> fighters() { return fighters; }

    /** While this is so, the boss neither walks nor strikes: it is busy with an attack that everybody can see. */
    public boolean holdsStill() { return running && (now() < staggerUntil || moves.isBusy()); }

    public boolean isShielded() { return running && now() < shieldUntil; }

    /** The fight in the file of this NPC, or null when it has none that counts. */
    public @Nullable BossFight boss() {
        var mod = StoryNpcsAccess.mod(npc);
        if (mod == null || mod.getRegistry() == null) return null;
        BossFight boss = npc.getState().resolvePlainDefinition(mod.getRegistry()).map(NpcDefinition::getBoss).orElse(null);
        return boss == null || !boss.isEnabled() || npc.isHired() || !ServerSettings.BOSSES_ENABLED.get() ? null : boss;
    }

    // ---- the fight ----

    /** Every tick of the NPC on the server. */
    public void tick() {
        BossFight boss = boss();
        if (boss == null) {
            // Near the world spawn it is there before its file is read.
            if (npc.getDefinition().isPresent()) seen = true;
            if (running) giveUp();
            return;
        }
        if (!seen) {
            seen = true;
            npc.recover();
        }
        long now = now();
        if (!running) {
            if ((now + npc.getId()) % 5 != 0) return;
            if (target() == null && !noticeSomebody(boss.startsWithin())) return;
            begin(boss, now);
        }
        if ((now + npc.getId()) % CENSUS_TICKS == 0 && !census(boss, now)) return;
        int next = boss.phaseAfter(phase, healthPercent(), now - phaseSince);
        if (next != phase) enter(boss, next, now);
        if (shieldUntil != 0) tickShield(now);
        if (now < staggerUntil) moves.hold();
        else moves.tick(boss, now);
    }

    /** Whoever comes too near is taken on. */
    private boolean noticeSomebody(double blocks) {
        if (blocks <= 0 || !npc.isAlive() || npc.isHiddenDefeat()) return false;
        ServerPlayer near = level().players().stream()
                .filter(player -> canFight(player) && npc.distanceToSqr(player) <= blocks * blocks)
                .min(Comparator.comparingDouble(npc::distanceToSqr)).filter(npc::hasLineOfSight).orElse(null);
        if (near == null) return false;
        npc.getThreatManager().addThreat(near.getUUID(), THREAT_OF_PRESENCE);
        return target() != null;
    }

    /** Starts the fight without waiting for a blow. The boss takes on the nearest player it sees. */
    public boolean begin() {
        BossFight boss = boss();
        if (boss == null || running || !npc.isAlive() || npc.isHiddenDefeat()) return false;
        beginByCommand(boss);
        return true;
    }

    private void beginByCommand(BossFight boss) {
        awaitsFighter = true;
        begin(boss, now());
    }

    private void begin(BossFight boss, long now) {
        running = true;
        BlockPos home = npc.getStartPosition();
        Vec3 there = home == null ? npc.position() : Vec3.atBottomCenterOf(home);
        centre = boss.arena() == 0 || there.distanceTo(npc.position()) <= boss.arena() ? there : npc.position();
        fought.clear();
        emptySince = -1;
        say(boss.getStartLine());
        music.play(boss.getMusic());
        census(boss, now);
        grow(boss);
        enter(boss, 0, now);
        publish(NpcBossFightEvent.What.STARTED);
    }

    private void enter(BossFight boss, int index, long now) {
        moves.cancel();
        phase = index;
        phaseSince = now;
        BossPhase begun = boss.phase(index);
        if (begun == null) return;
        wear(begun.getLook());
        boolean first = index == 0;
        int still = 0;
        if (!first || begun.getShieldSeconds() != null) {
            still = Math.min(begun.shieldTicks(), MAX_STAGGER_TICKS);
            if (begun.shieldTicks() > 0) raiseShield(begun.shieldTicks(), 0, false);
        }
        staggerUntil = now + still;
        moves.restUntil(now + still + begun.pause());
        NamespacedId animation = begun.getAnimation() != null || first ? begun.getAnimation()
                : NamespacedId.of("storynpcs", "roar");
        if (animation != null) npc.playAnimation(animation);
        if (begun.getSound() != null || !first) {
            sound(begun.getSound() != null ? begun.getSound() : "minecraft:entity.ravager.roar", npc.position(), 1.5F, 0.9F);
        }
        say(begun.getLine());
        if (begun.getMusic() != null && !begun.getMusic().isBlank()) music.play(begun.getMusic());
        if (begun.helpers() > 0) callHelpers(begun.getHelper(), begun.helpers(), 6);
        if (!first) publish(NpcBossFightEvent.What.PHASE);
    }

    /** Puts the fight at a phase, for {@code /storynpcs boss phase}. @param number counted from 1 */
    public boolean goTo(int number) {
        BossFight boss = boss();
        if (boss == null || number < 1 || number > boss.getPhases().size()) return false;
        if (!running) beginByCommand(boss);
        // Otherwise the next tick would go on to where the health says it is.
        BossPhase chosen = boss.phase(number - 1);
        BossPhase after = number < boss.getPhases().size() ? boss.phase(number) : null;
        double top = number > 1 && chosen.getBelowHealthPercent() != null ? chosen.getBelowHealthPercent() : 100;
        double floor = after != null && after.getBelowHealthPercent() != null ? after.getBelowHealthPercent() : 0;
        double percent = healthPercent();
        if (percent > top || percent <= floor) npc.setHealth((float) (npc.getMaxHealth() * top / 100));
        enter(boss, number - 1, now());
        return true;
    }

    /** Makes the boss do one attack now, for trying it out. @param number counted from 1 */
    public boolean show(int number) {
        BossFight boss = boss();
        if (boss == null) return false;
        if (!running) beginByCommand(boss);
        List<BossAttack> attacks = boss.attacksIn(phase);
        if (number < 1 || number > attacks.size()) return false;
        moves.cancel();
        staggerUntil = 0;
        return moves.start(attacks.get(number - 1), now());
    }

    // ---- who is there ----

    /** @return false when nobody was left and the boss started over */
    private boolean census(BossFight boss, long now) {
        ServerLevel level = level();
        double range = arena(boss);
        List<ServerPlayer> there = new ArrayList<>();
        if (awaitsFighter && target() == null) noticeSomebody(Math.min(range, CALL_BLOCKS));
        Set<UUID> known = new HashSet<>(npc.getFightLog().everybody());
        known.addAll(npc.getThreatManager().getThreatTable().keySet());
        for (UUID id : known) {
            if (!(level.getPlayerByUUID(id) instanceof ServerPlayer player)) continue;
            if (canFight(player) && isInside(player, range)) {
                there.add(player);
            } else {
                // Whoever ran away is not chased across the world.
                npc.getThreatManager().forgive(id);
            }
        }
        fighters = there;
        int before = fought.size();
        there.forEach(player -> fought.add(player.getUUID()));
        if (!there.isEmpty()) awaitsFighter = false;
        if (before != 0 && fought.size() > before) grow(boss);

        LivingEntity target = target();
        if (target == null && !there.isEmpty()) {
            there.stream().min(Comparator.comparingDouble(npc::distanceToSqr))
                    .ifPresent(near -> npc.getThreatManager().addThreat(near.getUUID(), THREAT_OF_PRESENCE));
        }
        music.tick(level, player -> isInside(player, range));
        helpers.removeIf(mob -> !isHere(mob));
        if (!there.isEmpty() || target != null) {
            emptySince = -1;
            return true;
        }
        if (emptySince < 0) emptySince = now;
        if (now - emptySince < Math.max(CENSUS_TICKS, boss.resetTicks())) return true;
        if (boss.resets() && ServerSettings.BOSSES_RESET.get()) startOver(boss);
        else giveUp();
        return false;
    }

    static boolean canFight(ServerPlayer player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator();
    }

    private boolean isInside(LivingEntity who, double range) {
        return who.level() == npc.level() && who.position().distanceToSqr(centre) <= range * range;
    }

    /** Without an arena a fighter is gone when nobody could still call it a fight. */
    private static double arena(BossFight boss) { return boss.arena() == 0 ? 96 : boss.arena(); }

    /** Whom the boss is fighting. */
    @Nullable LivingEntity target() {
        return npc.getThreatManager().getCurrentTarget().map(level()::getEntity)
                .filter(entity -> entity instanceof LivingEntity living && living.isAlive()
                        && !(living instanceof ServerPlayer player && !canFight(player)))
                .map(LivingEntity.class::cast).orElse(null);
    }

    /** More health for more players; what is missing stays missing in proportion. */
    private void grow(BossFight boss) {
        var health = npc.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) return;
        double factor = ServerSettings.BOSSES_HEALTH_PERCENT.get() / 100.0
                * (ServerSettings.BOSSES_GROW.get() ? boss.healthFactor(fought.size()) : 1);
        setMaxHealth(health, factor);
    }

    private void setMaxHealth(net.minecraft.world.entity.ai.attributes.AttributeInstance health, double factor) {
        float part = npc.getMaxHealth() > 0 ? npc.getHealth() / npc.getMaxHealth() : 1;
        health.removeModifier(HEALTH_KEY);
        if (factor != 1) {
            health.addTransientModifier(new AttributeModifier(HEALTH_KEY, HEALTH.toString(), factor - 1,
                    AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        if (npc.getHealth() > 0) npc.setHealth(Math.max(1, part * npc.getMaxHealth()));
    }

    // ---- damage, asked by BossDamage ----

    /** How much more the boss hurts now. */
    double damageFactor() {
        BossFight boss = boss();
        if (!running || boss == null) return 1;
        BossPhase now = boss.phase(phase);
        return ServerSettings.BOSSES_DAMAGE_PERCENT.get() / 100.0
                * (ServerSettings.BOSSES_GROW.get() ? boss.damageFactor(fought.size()) : 1)
                * (now == null ? 1 : now.damageDealt());
    }

    double damageTakenFactor() {
        BossFight boss = boss();
        BossPhase now = running && boss != null ? boss.phase(phase) : null;
        return now == null ? 1 : now.damageTaken();
    }

    /** Whether a blow from here does nothing. */
    boolean refuses(LivingEntity attacker) {
        BossFight boss = boss();
        if (boss == null || boss.arena() == 0 || !ServerSettings.BOSSES_ONLY_FROM_ARENA.get()) return false;
        Vec3 middle = centre;
        if (!running) {
            BlockPos home = npc.getStartPosition();
            if (home == null) return false;
            middle = Vec3.atBottomCenterOf(home);
            // Somebody moved the boss: the fight will be where it is now.
            if (middle.distanceTo(npc.position()) > boss.arena()) middle = npc.position();
        }
        return attacker.position().distanceToSqr(middle) > (double) boss.arena() * boss.arena();
    }

    /** Not more often than somebody can read it. */
    boolean mayExplainRefusal() {
        if (now() - lastRefusal < 40 && lastRefusal != Long.MIN_VALUE) return false;
        lastRefusal = now();
        return true;
    }

    /** The most a single blow can do, so that nobody misses a phase. */
    float mostDamage() {
        BossFight boss = boss();
        if (boss == null || !boss.showsEveryPhase()) return Float.MAX_VALUE;
        int next = (running ? phase : 0) + 1;
        if (next >= boss.getPhases().size()) return Float.MAX_VALUE;
        Integer below = boss.getPhases().get(next).getBelowHealthPercent();
        if (below == null) return Float.MAX_VALUE;
        return Math.max(0, npc.getHealth() - npc.getMaxHealth() * below / 100F);
    }

    // ---- shield and helpers ----

    void raiseShield(int ticks, double health, boolean withHelpers) {
        shieldUntil = now() + ticks;
        shieldLeft = health;
        shieldNeedsHelpers = withHelpers;
        npc.setShowsShield(true);
    }

    private void tickShield(long now) {
        if (now >= shieldUntil || shieldNeedsHelpers && now % CENSUS_TICKS == 0 && !hasHelpers()) {
            dropShield(now < shieldUntil);
        }
    }

    private void dropShield(boolean broken) {
        shieldUntil = 0;
        shieldNeedsHelpers = false;
        npc.setShowsShield(false);
        if (broken) {
            sound("minecraft:item.shield.break", npc.position(), 1.2F, 0.8F);
            level().sendParticles(ParticleTypes.CRIT, npc.getX(), npc.getY(0.6), npc.getZ(), 30, 0.5, 0.6, 0.5, 0.4);
        }
    }

    /** A blow against the shield. */
    void hitShield(float amount) {
        npc.level().playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE,
                0.8F, 0.9F + npc.getRandom().nextFloat() * 0.3F);
        level().sendParticles(ParticleTypes.ENCHANTED_HIT, npc.getX(), npc.getY(0.6), npc.getZ(), 8,
                npc.getBbWidth() / 2, 0.4, npc.getBbWidth() / 2, 0.1);
        if (shieldLeft > 0) {
            shieldLeft -= amount;
            if (shieldLeft <= 0) dropShield(true);
        }
    }

    boolean hasHelpers() { return !helpers.isEmpty(); }

    int helperCount() { return helpers.size(); }

    void callHelpers(@Nullable String id, int count, double radius) {
        NamespacedId who = mobOrNpc(id);
        if (who == null) return;
        helpers.addAll(SummonerWork.callHelpers(npc, level(), who, count, radius, target()));
    }

    /** {@code skeleton} alone is the mob, as everywhere in the game, unless there is an NPC of that name. */
    private @Nullable NamespacedId mobOrNpc(@Nullable String id) {
        NamespacedId who = id == null ? null : NamespacedId.parse(id).orElse(null);
        var mod = StoryNpcsAccess.mod(npc);
        if (who == null || id.contains(":") || mod != null && mod.getRegistry().getNpc(who).isPresent()) return who;
        return NamespacedId.of("minecraft", who.getPath());
    }

    private static boolean isHere(Mob mob) { return mob.isAlive() && !mob.isRemoved(); }

    private static void dismiss(Collection<Mob> helpers) {
        for (Mob mob : helpers) {
            if (isHere(mob) && mob.level() instanceof ServerLevel level) SummonerWork.sendAway(mob, level);
        }
    }

    // ---- the end ----

    /** Nobody is left: it is as if there had been no fight. */
    public void startOver() {
        if (running && boss() != null) startOver(boss());
    }

    private void startOver(BossFight boss) {
        say(boss.getResetLine());
        publish(NpcBossFightEvent.What.RESET);
        giveUp();
        npc.getThreatManager().clearAll();
        npc.setTarget(null);
        npc.getFightLog().clear();
        npc.removeAllEffects();
        npc.clearFire();
        npc.setHealth(npc.getMaxHealth());
        boolean goesBack = npc.getDefinition().map(NpcDefinition::getAi).map(ai -> ai.isReturnToStart()).orElse(false);
        if (goesBack && npc.position().distanceTo(centre) > MAX_WAY_HOME) {
            level().sendParticles(ParticleTypes.POOF, npc.getX(), npc.getY(0.5), npc.getZ(), 20, 0.4, 0.6, 0.4, 0.03);
            Vec3 post = npc.fightPost();
            Vec3 home = post != null && post.distanceTo(centre) <= MAX_WAY_HOME ? post : centre;
            npc.getNavigation().stop();
            npc.teleportTo(home.x, home.y, home.z);
            npc.takeFightPost();
        }
    }

    /** The boss was defeated. Its look stays for the body that lies there, see {@link #forget}. */
    public void won() {
        if (!running) return;
        publish(NpcBossFightEvent.What.DEFEATED);
        stop();
    }

    /** Also takes back what the fight changed about the NPC: before it comes back, flees or becomes another. */
    public void forget() {
        stop();
        wear(null);
        var health = npc.getAttribute(Attributes.MAX_HEALTH);
        if (health != null && health.getModifier(HEALTH_KEY) != null) setMaxHealth(health, 1);
    }

    private void giveUp() {
        npc.stopAnimation();
        forget();
    }

    /**
     * The entity leaves the world. When that is because its chunk unloads, the game is just walking
     * through the entities of the chunk, and a helper that left now would stop the server. So the
     * helpers go afterwards. They must go: the game keeps whoever is not saved in a chunk that unloads,
     * and shows them again with the chunk.
     */
    public void leave() {
        List<Mob> called = List.copyOf(helpers);
        helpers.clear();
        stop();
        if (called.isEmpty()) return;
        var server = level().getServer();
        server.tell(new TickTask(server.getTickCount(), () -> dismiss(called)));
    }

    /** The fight is over: nothing of it goes on. */
    public void stop() {
        moves.cancel();
        moves.forgetCooldowns();
        music.stop();
        if (!running) return;
        running = false;
        awaitsFighter = false;
        shieldUntil = 0;
        npc.setShowsShield(false);
        staggerUntil = 0;
        fighters = List.of();
        dismiss(helpers);
        helpers.clear();
    }

    // ---- small things ----

    private final BossMusic music = new BossMusic(false);

    private void wear(@Nullable BossLook look) {
        if (npc.getState().getLook() == look) return;
        npc.getState().setLook(look == null || look.changesNothing() ? null : look);
        npc.refreshLook();
    }

    double healthPercent() { return npc.getMaxHealth() > 0 ? 100.0 * npc.getHealth() / npc.getMaxHealth() : 0; }

    void say(@Nullable String line) {
        if (line == null || line.isBlank()) return;
        LivingEntity target = target();
        npc.getSpeaker().announce(line.replace("@player", target == null ? "traveller" : target.getName().getString())
                .replace("@npc", npc.getName().getString()));
    }

    /** @param id a sound of the game or of a resource pack, or {@code none} */
    void sound(String id, Vec3 at, float volume, float pitch) {
        ResourceLocation key = id.isBlank() || id.equals("none") ? null : ResourceLocation.tryParse(id);
        if (key == null) return;
        var known = BuiltInRegistries.SOUND_EVENT.getHolder(ResourceKey.create(Registries.SOUND_EVENT, key));
        if (known.isPresent()) {
            level().playSeededSound(null, at.x, at.y, at.z, known.get(), SoundSource.HOSTILE, volume, pitch,
                    npc.getRandom().nextLong());
        } else {
            level().playSound(null, at.x, at.y, at.z,
                    net.minecraft.sounds.SoundEvent.createVariableRangeEvent(key), SoundSource.HOSTILE, volume, pitch);
        }
    }

    private void publish(NpcBossFightEvent.What what) {
        var mod = StoryNpcsAccess.mod(npc);
        if (mod == null || mod.getEventPublisher() == null) return;
        NamespacedId id = npc.getDefinition().map(NpcDefinition::getId).orElse(null);
        if (id != null) {
            mod.getEventPublisher().publish(new NpcBossFightEvent(id, npc.getUUID(), what, phaseNumber(), fought.size()));
        }
    }

    private ServerLevel level() { return (ServerLevel) npc.level(); }

    private long now() { return npc.level().getGameTime(); }
}

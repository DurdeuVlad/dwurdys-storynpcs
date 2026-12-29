package com.storynpcs.entity;

import com.storynpcs.ai.NpcFollowFormationGoal;
import com.storynpcs.ai.NpcPatrolGoal;
import com.storynpcs.ai.NpcReturnToStartGoal;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.TacticalStance;
import com.storynpcs.domain.role.follower.FollowerRole;
import com.storynpcs.domain.role.follower.FormationType;
import com.storynpcs.network.StoryNpcsNetwork;
import com.storynpcs.permission.Right;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathType;

import java.util.Optional;

public class StoryNpcEntity extends PathfinderMob implements com.storynpcs.runtime.site.SeesSites {

    private static final EntityDataAccessor<String> DEFINITION_ID =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.STRING);

    /** Synced authored animation stance ordinal — renderers read the authored resting pose. */
    private static final EntityDataAccessor<Integer> ANIMATION_STANCE =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.INT);

    /** Synced active emote ordinal ({@link com.storynpcs.domain.npc.NpcEmote}); runtime-only. */
    private static final EntityDataAccessor<Integer> EMOTE =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.INT);

    /** Synced emote progress numerator (ticks elapsed); clients derive progress against EMOTE_TICKS_TOTAL. */
    private static final EntityDataAccessor<Integer> EMOTE_ELAPSED =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.INT);

    /** Synced emote duration denominator (total ticks). */
    private static final EntityDataAccessor<Integer> EMOTE_TICKS_TOTAL =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.INT);

    /**
     * Synced render view of the definition: id, display and marks as JSON. Clients have no
     * definition registry of their own (dedicated servers never send one, and the client entity's
     * state never learns its id), so without this every NPC rendered as the default skin with no
     * nameplate. Written by the server, read only by rendering and display projection.
     */
    private static final EntityDataAccessor<String> CLIENT_VIEW =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.STRING);

    /** The animation the NPC was told to play, or "". What it plays by itself follows from its display. */
    private static final EntityDataAccessor<String> ANIMATION =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.STRING);
    /** Game time when {@link #ANIMATION} started. */
    private static final EntityDataAccessor<Long> ANIMATION_START =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.LONG);
    /** Ordinal of the {@link com.storynpcs.domain.animation.Playback} of {@link #ANIMATION}. */
    private static final EntityDataAccessor<Integer> ANIMATION_PLAYBACK =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.INT);
    /** Whether it sits on something and keeps the way it faces, whoever it looks at. */
    private static final EntityDataAccessor<Boolean> SEATED =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> TALKING =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.BOOLEAN);

    private final StoryNpcState state = new StoryNpcState();
    /** Server: game time when the animation that was started is over; 0 when there is none. */
    private long animationUntil;
    /** Client: what the animations make of this NPC's figure. */
    private final com.storynpcs.entity.NpcFigure figure = new com.storynpcs.entity.NpcFigure(this);
    /** Server: the definition object last projected into CLIENT_VIEW (identity changes on save/reload). */
    private NpcDefinition clientViewSource;
    /** Client: parse cache for CLIENT_VIEW. */
    private String clientViewJson;
    private Optional<NpcDefinition> clientView = Optional.empty();
    private final com.storynpcs.ai.combat.ThreatManager threatManager = new com.storynpcs.ai.combat.ThreatManager();
    private final com.storynpcs.ai.combat.NpcAbilityController abilityController =
            new com.storynpcs.ai.combat.NpcAbilityController(this.random::nextDouble, () -> spellcasting().isFree());
    private final com.storynpcs.ai.combat.NpcSpellcasting spellcasting =
            new com.storynpcs.ai.combat.NpcSpellcasting(this);
    private final com.storynpcs.runtime.boss.BossBattle bossBattle = new com.storynpcs.runtime.boss.BossBattle(this);
    private final com.storynpcs.runtime.interaction.NpcSpeaker speaker =
            new com.storynpcs.runtime.interaction.NpcSpeaker(this);
    /** Per player, whether the availability conditions held at the last check; filled on demand. */
    private final java.util.Map<java.util.UUID, Boolean> availableTo = new java.util.HashMap<>();
    private BlockPos startPosition;
    /**
     * HIDE-defeat state: {@code >0} counts down to reappearance,
     * {@code <0} means hidden indefinitely, {@code 0} means not hidden.
     */
    private int hiddenDefeatTicksLeft = 0;
    /** Game time of the last threat-manager tick pulse (for real elapsed accounting). */
    private long lastThreatTickTime = Long.MIN_VALUE;
    /** Equipment items already warned as unresolvable — dedups refresh spam. */
    private final java.util.Set<String> unresolvableEquipmentItems = new java.util.HashSet<>();
    /**
     * Set once the authored drop table rolled on a real death and persisted in
     * NBT — a corpse reloaded mid-window re-resolves defeat for cleanup only;
     * authored drops and events must never fire twice (duplication exploit).
     */
    private boolean deathDropsResolved = false;
    private final com.storynpcs.ai.combat.FightLog fightLog = new com.storynpcs.ai.combat.FightLog();
    /** Who gets the drops of the death that is happening now; empty: whoever comes first. */
    private java.util.List<ServerPlayer> lootOwners = java.util.List.of();
    /** Set by /kill: an operator removing an NPC must not see it come back. */
    private boolean removalRequested = false;
    private static final String OUTLINE_FIXED = "StoryNpcOutlineFixed";
    /** Whether the entity was already invulnerable before entering hidden defeat. */
    private boolean wasInvulnerableBeforeHide = false;
    /** Whether the entity already had noPhysics before entering hidden defeat. */
    private boolean wasNoPhysicsBeforeHide = false;
    /**
     * Persistent-data flag for NPCs a spawner owns only while they are loaded:
     * they are never written to chunk data, so their spawner can count and
     * replace them without duplicates piling up on disk.
     */
    public static final String TRANSIENT_KEY = "StoryNpcTransient";
    /** Persistent-data flag for ambient NPCs that despawn far from players, like vanilla mobs. */
    public static final String NATURAL_KEY = "StoryNpcNatural";
    private static final EntityDataAccessor<Boolean> SHIELDED =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> SHOWN_LEVEL =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHOWN_RANK =
            SynchedEntityData.defineId(StoryNpcEntity.class, EntityDataSerializers.INT);
    private final NpcLeveling leveling = new NpcLeveling(this);
    private FollowerRole followerRole;
    private boolean loadingSavedData;
    /**
     * True once this entity has been restored from NBT. Disk-loaded entities
     * carry persisted health; {@link #applyDefinition()} must never heal them
     * back to authored max on re-projection — health is runtime state.
     */
    private boolean loadedFromDisk;
    /** Revision read back from NBT — defaults to 0 for pre-marker saves. */
    private int loadedDataRevision = 0;

    /** The persisted data revision this entity was loaded at; 0 for pre-marker saves. */
    public int getLoadedDataRevision() { return loadedDataRevision; }
    /** Server-authoritative emote lifecycle; the three EMOTE_* accessors mirror it to clients. */
    private final com.storynpcs.domain.npc.NpcEmoteState emoteState =
            new com.storynpcs.domain.npc.NpcEmoteState();

    public StoryNpcEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.threatManager.setAggroEventSink(this::publishAggroChange);
        this.threatManager.setNeverFights(id -> followerRole != null && followerRole.isOwnedBy(id));
    }

    /** Every threat-target transition is observable with its reason. */
    private void publishAggroChange(java.util.UUID target, boolean isAggro, String reason) {
        if (this.level() == null || this.level().isClientSide()) return;
        if (isAggro) {
            rememberFightPost();
        }
        if (isAggro && !isHiddenDefeat() && this.level() instanceof net.minecraft.server.level.ServerLevel level) {
            speaker.say(com.storynpcs.domain.npc.NpcVoice.Moment.ATTACK,
                    level.getEntity(target) instanceof LivingEntity victim ? victim : null);
        }
        StoryNpcs mod = StoryNpcsAccess.mod(this);
        if (mod == null || mod.getEventPublisher() == null) return;
        NamespacedId npcId = state.resolveDefinition(mod.getRegistry())
                .map(NpcDefinition::getId).orElse(null);
        if (npcId == null) return;
        mod.getEventPublisher().publish(
                new com.storynpcs.api.event.NpcAggroChangeEvent(npcId, target, isAggro, reason));
        dispatchScriptHook(isAggro ? com.storynpcs.script.ScriptHook.TARGET
                        : com.storynpcs.script.ScriptHook.TARGET_LOST,
                this.level().getPlayerByUUID(target) instanceof ServerPlayer player ? player : null);
    }

    /** At the slow walk of a wanderer, water stops an NPC almost entirely: it took minutes to leave a pond. */
    private static final double SWIM_SPEED = 3.0D;

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.ATTACK_DAMAGE, 2.0D)
                .add(Attributes.FOLLOW_RANGE, 32.0D)
                .add(Attributes.STEP_HEIGHT, 1.0625D)
                .add(net.neoforged.neoforge.common.NeoForgeMod.SWIM_SPEED, SWIM_SPEED);
    }

    /**
     * Placed NPCs never despawn. Vanilla removes any mob without the
     * persistence flag once players are far away, which would delete authored
     * NPCs from the world for good. Only unhired ambient spawns opt back in.
     */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return getPersistentData().getBooleanOr(NATURAL_KEY, false) && !isHired();
    }

    @Override
    public boolean shouldBeSaved() {
        return (!getPersistentData().getBooleanOr(TRANSIENT_KEY, false) || isHired())
                && super.shouldBeSaved();
    }

    /** Whether a player currently employs this NPC. */
    public boolean isHired() {
        return followerRole != null && followerRole.getOwnerUuid() != null;
    }

    /** Whether a player could hire this NPC right now. */
    public boolean isHireable() {
        return followerRole != null && followerRole.getOwnerUuid() == null && isAlive()
                && hiddenDefeatTicksLeft == 0
                && getDefinition().map(StoryNpcEntity::offersService).orElse(false);
    }

    /** A companion profile or a FOLLOWER job makes an NPC available for hire. */
    private static boolean offersService(NpcDefinition def) {
        return def.getCompanion() != null || (def.getJob() != null
                && def.getJob().getType() == com.storynpcs.domain.job.JobType.FOLLOWER);
    }

    /** The spot a hired NPC was ordered to hold, or null while it follows. */
    @org.jetbrains.annotations.Nullable
    public BlockPos holdPost() {
        return holdPost;
    }

    private BlockPos holdPost;
    private java.util.UUID observedOwner;

    /**
     * Reacts to every change of employer and order, whichever path made it
     * (panel, command, unpaid wage): a new employer owes wages from now on, a
     * dismissed NPC walks home, and a "stay" order pins the current spot.
     */
    private void tickEmployment(long now) {
        java.util.UUID owner = followerRole == null ? null : followerRole.getOwnerUuid();
        if (!java.util.Objects.equals(owner, observedOwner)) {
            var mod = StoryNpcsAccess.mod(this);
            if (observedOwner != null && mod != null) {
                mod.getFollowerGroup(this.level().getServer()).unregister(observedOwner, getUUID());
            }
            observedOwner = owner;
            holdPost = null;
            forgetFightPost();
            companionPaused = false;
            lastWageOutcome = null;
            companionWageLedger.setLastChargedPeriod(-1);
            this.getNavigation().stop();
            this.threatManager.forgive(owner); // a quarrel from before the hiring is over
            if (owner == null) {
                followerRole.setState(FollowerRole.State.STAYING);
                returnHome();
            }
        }
        if (owner == null) {
            return;
        }
        if (followerRole.getState() == FollowerRole.State.FOLLOWING) {
            holdPost = null;
        } else if (holdPost == null) {
            holdPost = this.blockPosition();
        }
        if (followerRole.getState() == FollowerRole.State.GUARDING && !companionPaused
                && this.tickCount % 20 == 0
                && this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            com.storynpcs.runtime.job.NpcJobRuntime.runGuard(this, serverLevel, GUARD_ORDER_RADIUS,
                    getDefinition().map(NpcDefinition::getJob)
                            .filter(job -> job.getType() == com.storynpcs.domain.job.JobType.GUARD)
                            .orElseGet(com.storynpcs.domain.job.JobConfig::new));
        }
    }

    /** How far a companion told to guard looks for monsters. */
    private static final double GUARD_ORDER_RADIUS = 12.0;

    /** Walks home when it is close, otherwise appears there. */
    private void returnHome() {
        BlockPos home = getStartPosition();
        if (home == null || home.getY() < this.level().getMinY()) {
            return;
        }
        double x = home.getX() + 0.5, y = home.getY(), z = home.getZ() + 0.5;
        if (this.distanceToSqr(x, y, z) > 24.0 * 24.0 || !this.getNavigation().moveTo(x, y, z, 1.0)) {
            this.teleportTo(x, y, z);
        }
    }

    /**
     * Forge on Minecraft 1.20.1 saved an entity's persistent data under this name.
     * NeoForge reads only its own and drops the old one with the next save, so the
     * marks that tie an NPC to its spawner are taken over while it is loaded.
     */
    private static final String FORGE_1201_DATA = "ForgeData";
    private static final java.util.Set<String> SPAWNER_MARKS = java.util.Set.of(
            com.storynpcs.runtime.spawner.NpcSpawnerRuntime.OWNER_KEY,
            com.storynpcs.runtime.job.NpcJobRuntime.JOB_SPAWNER_KEY,
            TRANSIENT_KEY, NATURAL_KEY);

    @Override
    public void load(net.minecraft.world.level.storage.ValueInput saved) {
        super.load(saved);
        CompoundTag old = saved.read(FORGE_1201_DATA, CompoundTag.CODEC).orElse(null);
        if (old == null) {
            return;
        }
        CompoundTag current = getPersistentData();
        for (String key : old.keySet()) {
            if ((SPAWNER_MARKS.contains(key) || key.startsWith("storynpcs:")) && !current.contains(key)) {
                current.put(key, old.get(key).copy());
            }
        }
    }

    /** Whether a spawner created this NPC and is responsible for replacing it after death. */
    public boolean isSpawnerManaged() {
        CompoundTag data = getPersistentData();
        return data.getBooleanOr(NATURAL_KEY, false) || data.getBooleanOr(TRANSIENT_KEY, false)
                || data.contains(com.storynpcs.runtime.spawner.NpcSpawnerRuntime.OWNER_KEY);
    }

    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return new com.storynpcs.ai.pathing.StoryNpcPathNavigator(this, level);
    }

    private com.storynpcs.ai.NpcAttendGoal attendGoal;
    private com.storynpcs.ai.NpcErrandGoal errand;
    private com.storynpcs.runtime.routine.NpcRoutine routine;

    /** Its day: what it does when. */
    public com.storynpcs.runtime.routine.NpcRoutine getRoutine() {
        return routine;
    }

    /** After its routine changed what it does. */
    public void refreshRoutine() {
        showPart();
        this.entityData.set(SEATED, routine.isResting());
        var mod = StoryNpcsAccess.mod(this);
        if (mod != null && !isHiddenDefeat()) {
            state.getDisplayName(mod.getRegistry()).ifPresent(name -> this.setCustomName(Component.literal(name)));
        }
    }

    /** Somebody on a chair turns only the head. */
    @Override
    protected net.minecraft.world.entity.ai.control.BodyRotationControl createBodyControl() {
        return new net.minecraft.world.entity.ai.control.BodyRotationControl(this) {
            @Override
            public void clientTick() {
                if (!entityData.get(SEATED)) {
                    super.clientTick();
                    return;
                }
                yBodyRot = getYRot();
                yHeadRot = net.minecraft.util.Mth.rotateIfNecessary(yHeadRot, yBodyRot, getMaxHeadYRot());
            }
        };
    }

    /** What scripts remember about this NPC until it is defeated or unloaded, see ScriptHostApi.setTemp. */
    private final java.util.Map<String, Object> scriptMemory = new java.util.HashMap<>();

    public java.util.Map<String, Object> getScriptMemory() {
        return scriptMemory;
    }

    /** Where a script has sent this NPC. */
    public com.storynpcs.ai.NpcErrandGoal getErrand() {
        return errand;
    }

    public com.storynpcs.runtime.interaction.NpcSpeaker getSpeaker() {
        return speaker;
    }

    private QuestPart questPart;

    /** What it does in a quest right now; null when it lives its own life. */
    public QuestPart getQuestPart() { return questPart; }

    public void setQuestPart(QuestPart part) {
        questPart = part;
        if (part == null || !part.isCopy()) return;
        // It has come for one thing only.
        goalSelector.removeAllGoals(goal -> goal instanceof com.storynpcs.ai.NpcWorkGoal || goal instanceof NpcPatrolGoal
                || goal instanceof NpcReturnToStartGoal || goal instanceof NpcWanderingStrollGoal
                || goal instanceof com.storynpcs.ai.NpcAuthoredBehaviorGoals.SeekShadeGoal
                || goal instanceof com.storynpcs.ai.NpcAuthoredBehaviorGoals.ShelterIndoorsGoal);
    }

    /** Stops for a player who is talking to it now. */
    public void attendTo(ServerPlayer player) {
        attendGoal.attendTo(player);
    }

    /** A player whom it attends to gives an answer: it stays until they have read what comes then. */
    public void hear(ServerPlayer player) { attendGoal.hear(player); }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        // B7 "panic": hurt panic outranks combat — MOVE-flag conflict with the
        // melee goal resolves to the earlier-registered (panic) goal.
        this.goalSelector.addGoal(1, new com.storynpcs.ai.NpcAuthoredBehaviorGoals.PanicOnHurtGoal(this, 1.2D));
        // B7 "avoid": selector-matched flight outranks engagement.
        this.goalSelector.addGoal(1, new com.storynpcs.ai.combat.NpcAvoidTargetsGoal(this));
        this.goalSelector.addGoal(2, new com.storynpcs.ai.combat.NpcMeleeAttackGoal(this, 1.25D));
        this.attendGoal = new com.storynpcs.ai.NpcAttendGoal(this);
        this.goalSelector.addGoal(2, this.attendGoal);
        this.errand = new com.storynpcs.ai.NpcErrandGoal(this);
        this.goalSelector.addGoal(3, this.errand);
        this.goalSelector.addGoal(3, new com.storynpcs.ai.NpcWalkWithGoal(this));
        this.goalSelector.addGoal(3, new NpcFollowFormationGoal(this, 1.0D, 1.35D, 1.75F, 24.0F));
        // Never at the same time as following: hired NPCs do their job without walking.
        this.goalSelector.addGoal(3, new com.storynpcs.ai.NpcWorkGoal(this));
        this.routine = new com.storynpcs.runtime.routine.NpcRoutine(this);
        this.goalSelector.addGoal(4, this.routine.walk());
        this.goalSelector.addGoal(4, new com.storynpcs.ai.NpcRestGoal(
                net.minecraft.world.entity.ai.goal.Goal.Flag.MOVE, routine::isResting));
        this.goalSelector.addGoal(4, new com.storynpcs.ai.NpcRestGoal(
                net.minecraft.world.entity.ai.goal.Goal.Flag.LOOK, routine::isAsleep));
        this.goalSelector.addGoal(4, new NpcPatrolGoal(this, 1.0D));
        this.goalSelector.addGoal(5, new NpcReturnToStartGoal(this, 1.0D));
        // B6 vocabulary goals — authored flags gate each wrapped primitive.
        this.goalSelector.addGoal(5, new com.storynpcs.ai.NpcAuthoredBehaviorGoals.SeekShadeGoal(this));
        this.goalSelector.addGoal(5, new com.storynpcs.ai.NpcAuthoredBehaviorGoals.DoorBustGoal(this));
        this.goalSelector.addGoal(5, new com.storynpcs.ai.NpcUseDoorsGoal(this));
        this.goalSelector.addGoal(6, new com.storynpcs.ai.NpcAuthoredBehaviorGoals.ShelterIndoorsGoal(this));
        // B6 "watch closest" — authored flag gates the vanilla look-at.
        this.goalSelector.addGoal(6, new com.storynpcs.ai.NpcAuthoredBehaviorGoals.WatchClosestGoal(this, 8.0F));
        this.goalSelector.addGoal(7, new NpcWanderingStrollGoal(this, 0.6D));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        // P3-3: sight-based target acquisition for attackOnSight definitions —
        // feeds chosen targets through the canonical threat pipeline.
        this.targetSelector.addGoal(1, new com.storynpcs.ai.combat.NpcAttackOnSightGoal(this));
        this.targetSelector.addGoal(1, new com.storynpcs.ai.combat.NpcDefendOwnerGoal(this));
        // P3-2: authored ranged attack — fires volleys at the threat target
        // inside the authored range/LOS envelope. Flagless, like acquisition.
        this.targetSelector.addGoal(2, new com.storynpcs.ai.combat.NpcRangedAttackGoal(this));
    }

    private static class NpcWanderingStrollGoal extends WaterAvoidingRandomStrollGoal {
        private final StoryNpcEntity npc;

        public NpcWanderingStrollGoal(StoryNpcEntity mob, double speedModifier) {
            super(mob, speedModifier);
            this.npc = mob;
        }

        @Override
        public boolean canUse() {
            // P4-1: pathing-disabled tiers never start a stroll — dormant
            // wanderers stand still instead of spending path finds.
            if (npc.isHired() || npc.simulationCapabilityPeriod(
                    com.storynpcs.sim.SimulationScheduler.Capability.PATHING) < 0) {
                return false;
            }
            var defOpt = npc.getDefinition();
            if (defOpt.isEmpty()) return false;
            var ai = defOpt.get().getAi();
            if (ai == null || ai.getMovementType() != com.storynpcs.domain.npc.NpcAi.MovementType.WANDERING) {
                return false;
            }
            return super.canUse() && !com.storynpcs.ai.NpcAuthoredBehaviorGoals.staysUnderRoof(npc);
        }

        @Override
        public boolean canContinueToUse() {
            return npc.simulationCapabilityPeriod(
                    com.storynpcs.sim.SimulationScheduler.Capability.PATHING) >= 0
                    && super.canContinueToUse();
        }

        @Override
        public void stop() {
            npc.getNavigation().stop();
            super.stop();
        }
    }

    public com.storynpcs.ai.combat.ThreatManager getThreatManager() {
        return threatManager;
    }

    /**
     * P4-1 goal-facing accessor for the simulation-tier budget: the effective
     * period in ticks for {@code capability} at this entity's current tier,
     * {@code -1} when the capability is disabled, {@code 1} when the scheduler
     * is absent or the entity is unevaluated (full fidelity). Consumers must
     * throttle on elapsed game ticks — see
     * {@link com.storynpcs.sim.SimulationScheduler#capabilityPeriod}.
     */
    public int simulationCapabilityPeriod(
            com.storynpcs.sim.SimulationScheduler.Capability capability) {
        var mod = com.storynpcs.StoryNpcsAccess.mod(this);
        var sim = mod != null ? mod.getSimulationScheduler() : null;
        return sim == null ? 1 : sim.capabilityPeriod(getUUID(), capability);
    }

    @Override
    public void aiStep() {
        if (!this.level().isClientSide() && this.tickCount % 20 == 0) {
            syncClientView();
            refreshAvailability();
        }
        // Hidden-defeat statues freeze: no super tick, no goals, no drift,
        // no portal progress — only the respawn countdown advances
        // (negative = hidden indefinitely).
        if (!this.level().isClientSide() && hiddenDefeatTicksLeft != 0) {
            if (this.getHealth() <= 0.0F) {
                // tickDeath() runs in tick(), outside this freeze — a statue
                // left at 0 HP (data merge, corrupt load) would corpse-remove.
                this.setHealth(Math.min(1.0f, this.getMaxHealth()));
            }
            this.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            this.getNavigation().stop();
            if (hiddenDefeatTicksLeft > 0) {
                hiddenDefeatTicksLeft--;
                if (hiddenDefeatTicksLeft == 0) {
                    reappearFromHiddenDefeat();
                }
            }
            return;
        }
        // Fail-safe for entities forced to 0 HP without resolving die()
        // (external setHealth / corrupt NBT): LivingEntity.isAlive() is
        // health-based in 1.21.1, so the guard is the `dead` flag — a husk
        // (dead=false, health=0) re-resolves through the defeat contract
        // instead of standing inert forever; an entity already dying
        // (dead=true) is left to vanilla corpse handling.
        if (!this.level().isClientSide() && !this.dead && !this.isRemoved()
                && this.getHealth() <= 0.0F) {
            die(this.damageSources().generic());
            return;
        }
        super.aiStep();
        // Vanilla does this only for monsters and players; without it no swing is ever seen.
        updateSwingTime();
        if (this.level().isClientSide()) {
            if (this.deathTime > 0 && this.getHealth() > 0.0F) {
                // Respawned after death: stand the model back up.
                this.deathTime = 0;
            }
            return;
        }
        // P9-2: script init fires once on the first live server tick, then the
        // per-tick hook — both budgeted dispatches, failures quarantined.
        if (!scriptInitFired) {
            scriptInitFired = true;
            dispatchScriptHook(com.storynpcs.script.ScriptHook.INIT, null);
        }
        dispatchScriptHook(com.storynpcs.script.ScriptHook.TICK, null);
        if (emoteState.tick()) {
            pushEmoteSync();
        } else if (emoteState.isActive()) {
            this.entityData.set(EMOTE_ELAPSED,
                    emoteState.totalTicks() - emoteState.remainingTicks());
        }
        long now = this.level().getGameTime();
        if (animationUntil != 0 && now >= animationUntil) stopAnimation();

        // P4-1: simulation-tier capability gates. Unevaluated actors (null
        // state — tier scan runs every 20 ticks) keep full fidelity; evaluated
        // actors degrade per the resolved tier budgets.
        var sim = com.storynpcs.StoryNpcsAccess.mod(this) != null
                ? com.storynpcs.StoryNpcsAccess.mod(this).getSimulationScheduler() : null;
        boolean sensingDue = sim == null || sim.stateOf(this.getUUID()) == null
                || sim.shouldRun(this.getUUID(),
                        com.storynpcs.sim.SimulationScheduler.Capability.SENSING, now);

        // Threat calm-down runs on the sensing grid, throttled to ~20 game
        // ticks per pulse by the elapsed-time marker itself. Gating on
        // tickCount % 20 instead would intersect a per-entity phase with the
        // scheduler's global-grid sensing window — for NEARBY/DISTANT tiers
        // most phases never coincide, so the timer would stall forever
        // (self-locking aggro: in-combat actors can never leave DISTANT).
        if (sensingDue && (lastThreatTickTime == Long.MIN_VALUE
                || now - lastThreatTickTime >= 20)) {
            // The sensing budget can defer pulses — pass the real elapsed
            // ticks so the authored calm-down duration stays in game ticks
            // instead of stretching with the call cadence.
            int elapsed = lastThreatTickTime == Long.MIN_VALUE
                    ? 20 : (int) Math.min(20_000, now - lastThreatTickTime);
            lastThreatTickTime = now;
            this.threatManager.tick(5, elapsed);
        }

        bossBattle.tick();
        if (bossBar != null && bossBattle.isRunning() && this.tickCount % 4 == 0) {
            bossBar.setProgress(this.getHealth() / this.getMaxHealth());
        }

        // #147: authored combat abilities — UPDATE trigger. The controller
        // enforces its own per-entity minimum update period plus per-ability
        // cooldowns, so the per-tick cost is a map lookup when nothing is due.
        tickAbilities(now);
        spellcasting.tick();

        tickEmployment(now);
        routine.tick(now);
        if (this.tickCount % 20 == 0) {
            leveling.tick();
            // Also far away, or somebody who walks off keeps the bar for good.
            updateBossBar();
            tickCompanionWages(now);
            tickCompanionEffects(now);
            com.storynpcs.runtime.transport.TransportStations.foundByPlayersNear(this);
            if (!routine.isAsleep()) tickSocialRoles(now);
            tickAuthoredRegen();
            speaker.tick(now);
        }

        if (getDefinition().isPresent()) {
            oldBuilding.recognize(jobInstance);
            if (jobInstance == null
                    || jobInstance.getConfig().getType() != com.storynpcs.domain.job.JobType.CHUNK_LOADER) {
                sharedChunkHold = false;
                releaseJobForcedChunks(); // it may have had that job until now
            }
        }
        // P6-4: per-tick due check — each job honors its own tickPeriod budget.
        if (jobInstance != null && jobInstance.shouldRun(now)
                && !companionPaused && routine.mayWork(jobInstance)) {
            com.storynpcs.runtime.job.NpcJobRuntime.run(this, jobInstance);
            jobInstance.markRan(now);
        }
    }

    /**
     * Authored combat abilities (#147): evaluates UPDATE-triggered abilities
     * against the current threat target. The controller self-throttles to
     * {@code MIN_UPDATE_PERIOD_TICKS}; absent abilities or no live target
     * short-circuit before any outcome computation.
     */
    private void tickAbilities(long now) {
        var abilities = getDefinition().map(NpcDefinition::getAbilities).orElse(java.util.List.of());
        if (abilities.isEmpty() || bossBattle.holdsStill()) {
            return;
        }
        // Same tier budget as melee/ranged combat — a DORMANT NPC must not
        // keep pulling or teleporting toward a stale threat target.
        if (simulationCapabilityPeriod(
                com.storynpcs.sim.SimulationScheduler.Capability.COMBAT) <= 0) {
            return;
        }
        var targetUuid = threatManager.getCurrentTarget();
        if (targetUuid.isEmpty() || !(this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            return;
        }
        if (!(serverLevel.getEntity(targetUuid.get()) instanceof LivingEntity victim) || !victim.isAlive()) {
            return;
        }
        applyAbilityOutcomes(
                this.abilityController.onUpdate(abilities, abilityEventInput(victim, 0, now)),
                victim);
    }

    /** The spell of another mod that this NPC is casting. */
    public com.storynpcs.ai.combat.NpcSpellcasting spellcasting() { return spellcasting; }

    /** For NPCs with spells, so that these help friends and never hurt them. Some spells ask the caster, some the other one. */
    @Override
    protected boolean considersEntityAsAlly(net.minecraft.world.entity.Entity other) {
        if (super.considersEntityAsAlly(other)) return true;
        if (this.level().isClientSide() || !(other instanceof LivingEntity living)) return false;
        return this.hasSpells() && com.storynpcs.ai.combat.Sides.isFriend(this, living)
                || other instanceof StoryNpcEntity caster && caster.hasSpells()
                && com.storynpcs.ai.combat.Sides.isFriend(caster, this);
    }

    public boolean hasSpells() {
        return getDefinition().filter(npc -> npc.getAbilities().stream().anyMatch(ability ->
                ability.getType() == com.storynpcs.domain.ability.AbilityType.SPELL)).isPresent();
    }

    /**
     * ATTACK-triggered abilities after a landed hit (melee goal or projectile
     * impact). Server-side only; callers are already in server code paths.
     */
    public void fireAbilitiesOnAttack(LivingEntity target) {
        if (this.level().isClientSide() || target == null || !target.isAlive()) {
            return;
        }
        // Landing blows keeps the fight alive: calming down is for an enemy that got away.
        if (threatManager.getCurrentTarget().filter(target.getUUID()::equals).isPresent()) {
            threatManager.addThreat(target.getUUID(), 1);
        }
        var abilities = getDefinition().map(NpcDefinition::getAbilities).orElse(java.util.List.of());
        if (abilities.isEmpty()) {
            return;
        }
        applyAbilityOutcomes(
                this.abilityController.onAttack(abilities,
                        abilityEventInput(target, 0, this.level().getGameTime())),
                target);
    }

    private com.storynpcs.ai.combat.NpcAbilityController.EventInput abilityEventInput(
            LivingEntity actor, double damage, long gameTime) {
        var def = getDefinition().orElse(null);
        return new com.storynpcs.ai.combat.NpcAbilityController.EventInput(
                def != null ? def.getId() : null,
                def != null && def.getDisplay() != null ? def.getDisplay().getName() : "StoryNPC",
                getHealth(), Math.max(1.0, getMaxHealth()),
                getX(), getY(), getZ(),
                actor.getX(), actor.getY(), actor.getZ(),
                damage, gameTime, actor.getUUID(), actor instanceof ServerPlayer,
                threatManager.getStrikes(actor.getUUID()), resolveActorStanding(actor));
    }

    /**
     * Resolves the attacker's faction standing toward this NPC's faction for
     * {@code FACTION_STANDING} ability conditions: players read progression
     * faction scores against authored thresholds; NPC actors resolve through
     * the inter-faction relationship matrix. Null when unresolvable.
     */
    private com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing resolveActorStanding(
            LivingEntity actor) {
        var mod = StoryNpcsAccess.mod(this);
        if (mod == null) {
            return null;
        }
        var ownFactionId = getState().getFactionId(mod.getRegistry()).orElse(null);
        if (actor instanceof ServerPlayer player) {
            var progressionRepo = mod.getProgressionRepository();
            if (progressionRepo == null || ownFactionId == null) {
                return null;
            }
            var faction = mod.getRegistry().getFaction(ownFactionId).orElse(null);
            int defaultPoints = faction != null ? faction.getDefaultPoints() : 1000;
            int score = progressionRepo.getOrCreate(player.getUUID())
                    .getFactionScore(ownFactionId, defaultPoints);
            if (score < (faction != null ? faction.getHostileThreshold() : 500)) {
                return com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing.HOSTILE;
            }
            if (score >= (faction != null ? faction.getFriendlyThreshold() : 1500)) {
                return com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing.FRIENDLY;
            }
            return com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing.NEUTRAL;
        }
        if (actor instanceof StoryNpcEntity otherNpc && ownFactionId != null) {
            var otherFactionId = otherNpc.getState().getFactionId(mod.getRegistry()).orElse(null);
            if (otherFactionId == null) {
                return null;
            }
            if (ownFactionId.equals(otherFactionId)) {
                return com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing.FRIENDLY;
            }
            var relationship = com.storynpcs.domain.ai.FactionRelationshipProvider
                    .fromFactions(mod.getRegistry().getAllFactions())
                    .relationship(ownFactionId, otherFactionId);
            return switch (relationship) {
                case HOSTILE -> com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing.HOSTILE;
                case FRIENDLY -> com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing.FRIENDLY;
                default -> com.storynpcs.domain.rule.condition.FactionStandingCondition.Standing.NEUTRAL;
            };
        }
        return null;
    }

    /** Applies controller outcomes to real entities; DAMAGE_MULTIPLIER is consumed by the hurt() caller. */
    private void applyAbilityOutcomes(
            java.util.List<com.storynpcs.ai.combat.NpcAbilityController.AbilityOutcome> outcomes,
            LivingEntity victim) {
        for (var outcome : outcomes) {
            switch (outcome.kind()) {
                case TARGET_VELOCITY -> {
                    victim.setDeltaMovement(victim.getDeltaMovement()
                            .add(outcome.dx(), outcome.dy(), outcome.dz()));
                    victim.hurtMarked = true;
                }
                case TARGET_SLOWNESS -> victim.addEffect(new MobEffectInstance(
                        MobEffects.SLOWNESS, outcome.durationTicks(), outcome.amplifier()),
                        this);
                case CAST_SPELL -> {
                    if (!spellcasting.start(outcome.spell(), victim)) {
                        abilityController.spellFailed(outcome.spell(), this.level().getGameTime());
                    }
                }
                case SELF_TELEPORT -> teleportTo(outcome.dx(), outcome.dy(), outcome.dz());
                case BONUS_DAMAGE -> {
                    // This runs immediately after the triggering hit landed,
                    // so the victim's invulnerability window is already full.
                    // Vanilla hurt() would clamp the bonus to
                    // max(0, bonus - lastHurt) — the authored bonus damage
                    // must land additively, so clear the window first. Same
                    // reason applyAuthoredAreaDamage skips the direct victim.
                    victim.invulnerableTime = 0;
                    victim.hurt(damageSources().mobAttack(this), (float) outcome.amount());
                }
                case DAMAGE_MULTIPLIER -> { } // consumed by hurt() before damage is applied
            }
        }
    }

    /**
     * Authored regeneration (P3-2 stats contract): once per second — the
     * combat rate applies while a threat target is engaged, the idle rate
     * otherwise. Bounded to [0, 1000] HP/s by the schema clamps.
     */
    private void tickAuthoredRegen() {
        if (!isAlive() || getHealth() >= getMaxHealth()) {
            return;
        }
        var stats = getDefinition().map(d -> d.getStats()).orElse(null);
        if (stats == null) {
            return;
        }
        double rate = threatManager.getCurrentTarget().isPresent()
                ? stats.getCombatRegenPerSecond()
                : stats.getHealthRegenPerSecond();
        if (rate > 0) {
            heal((float) rate);
        }
    }

    /**
     * P6-5: apply the companion's stage multiplier + talent effects as
     * transient attribute modifiers, refreshed whenever the resolved
     * projection changes (stage advance, talent re-auth, profile remove).
     * Runs on the 20-tick social cadence — projection math is a bounded scan
     * (≤16 stages, ≤32 talents) and the signature check is a hash compare.
     */
    private void tickCompanionEffects(long now) {
        var projection = companionProfile == null
                ? com.storynpcs.domain.companion.CompanionEffects.Projection.NONE
                : com.storynpcs.domain.companion.CompanionEffects.summarize(
                        companionProfile, companionHiredTick < 0 ? 0 : now - companionHiredTick);
        int signature = projection.hashCode();
        if (signature == lastCompanionEffectSignature) {
            return;
        }
        lastCompanionEffectSignature = signature;
        applyModifier(COMPANION_STAGE_DAMAGE_MOD, Attributes.ATTACK_DAMAGE,
                projection.stageMultiplier() - 1.0,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        applyModifier(COMPANION_STAGE_HEALTH_MOD, Attributes.MAX_HEALTH,
                projection.stageMultiplier() - 1.0,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        applyModifier(COMPANION_TALENT_DAMAGE_MOD, Attributes.ATTACK_DAMAGE,
                projection.damageBonus(),
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE);
        applyModifier(COMPANION_TALENT_ARMOR_MOD, Attributes.ARMOR,
                projection.armorBonus(),
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE);
        applyModifier(COMPANION_TALENT_SPEED_MOD, Attributes.MOVEMENT_SPEED,
                projection.speedBonusFraction(),
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        if (this.getHealth() > this.getMaxHealth()) {
            this.setHealth(this.getMaxHealth());
        }
    }

    private static final net.minecraft.resources.Identifier COMPANION_STAGE_DAMAGE_MOD =
            net.minecraft.resources.Identifier.parse("storynpcs:companion_stage_damage");
    private static final net.minecraft.resources.Identifier COMPANION_STAGE_HEALTH_MOD =
            net.minecraft.resources.Identifier.parse("storynpcs:companion_stage_health");
    private static final net.minecraft.resources.Identifier COMPANION_TALENT_DAMAGE_MOD =
            net.minecraft.resources.Identifier.parse("storynpcs:companion_talent_damage");
    private static final net.minecraft.resources.Identifier COMPANION_TALENT_ARMOR_MOD =
            net.minecraft.resources.Identifier.parse("storynpcs:companion_talent_armor");
    private static final net.minecraft.resources.Identifier COMPANION_TALENT_SPEED_MOD =
            net.minecraft.resources.Identifier.parse("storynpcs:companion_talent_speed");

    void applyModifier(net.minecraft.resources.Identifier id,
            net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
            double amount,
            net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation operation) {
        var attr = this.getAttribute(attribute);
        if (attr == null) {
            return;
        }
        var existing = attr.getModifier(id);
        if (Math.abs(amount) < 1.0e-9) {
            if (existing != null) {
                attr.removeModifier(id);
            }
            return;
        }
        if (existing != null && Math.abs(existing.amount() - amount) < 1.0e-9) {
            return;
        }
        attr.addOrUpdateTransientModifier(
                new net.minecraft.world.entity.ai.attributes.AttributeModifier(id, amount, operation));
    }

    /** Effective carried-item capacity for this companion (P6-5; wave-2 UI consumes it). */
    public int companionCarryCapacity() {
        if (companionProfile == null) {
            return com.storynpcs.domain.companion.CompanionEffects.BASE_CARRY_CAPACITY;
        }
        var projection = com.storynpcs.domain.companion.CompanionEffects.summarize(
                companionProfile, companionAgeTicks());
        return com.storynpcs.domain.companion.CompanionEffects.effectiveCarryCapacity(projection);
    }

    /** Companion wage charge + insufficient-funds/unload policy handling. */
    private void tickCompanionWages(long now) {
        if (companionProfile == null || followerRole == null
                || followerRole.getOwnerUuid() == null || !isAlive()) {
            return;
        }
        var mod = com.storynpcs.StoryNpcsAccess.mod(this);
        if (mod == null || mod.getApplicationService() == null) {
            return;
        }
        if (companionHiredTick < 0) {
            companionHiredTick = now; // first observed owner tick = hire edge
        }
        var outcome = mod.getApplicationService().chargeCompanionWage(
                followerRole.getOwnerUuid(), this.getUUID(),
                companionProfile, companionWageLedger, companionHiredTick, now);
        if (outcome == lastWageOutcome) {
            return; // only message on transitions — never spam the owner
        }
        var previous = lastWageOutcome;
        lastWageOutcome = outcome;
        var owner = this.level().getServer() != null
                ? this.level().getServer().getPlayerList().getPlayer(followerRole.getOwnerUuid())
                : null;
        switch (outcome) {
            case ALREADY_CHARGED -> companionPaused = false;
            case CHARGED -> {
                companionPaused = false;
                if (previous == com.storynpcs.service.StoryNpcsApplicationService
                        .CompanionWageOutcome.INSUFFICIENT_PAUSED && owner != null) {
                    owner.sendSystemMessage(Component.translatable(
                            "message.storynpcs.companion.resumed", getName()), true);
                }
            }
            case INSUFFICIENT_PAUSED -> {
                companionPaused = true;
                if (owner != null) {
                    owner.sendSystemMessage(Component.translatable(
                            "message.storynpcs.companion.unpaid_paused", getName(),
                            com.storynpcs.item.Payment.amount(this.registryAccess(),
                                    companionProfile.getWageItem(), companionProfile.getWageAmount())), true);
                }
            }
            case INSUFFICIENT_DISMISSED -> {
                companionPaused = false;
                followerRole.setOwnerUuid(null);
                if (owner != null) {
                    owner.sendSystemMessage(Component.translatable(
                            "message.storynpcs.companion.unpaid_left", getName()), true);
                }
            }
            case INSUFFICIENT_KEPT -> {
                companionPaused = false;
                if (owner != null) {
                    owner.sendSystemMessage(Component.translatable(
                            "message.storynpcs.companion.unpaid_kept", getName()), true);
                }
            }
            case OWNER_OFFLINE_DESPAWN -> {
                companionPaused = false;
                this.discard();
            }
            case OWNER_OFFLINE_PAUSED -> companionPaused = true;
            case PROGRESSION_UNAVAILABLE -> {
                companionPaused = true;
                if (owner != null) {
                    owner.sendSystemMessage(Component.translatable(
                            "message.storynpcs.companion.data_unreadable", getName()), true);
                }
            }
            default -> { }
        }
    }

    /** Ticks between two gestures; an arm that never rests looks broken. */
    private static final int GESTURE_PAUSE = 30;
    private long nextGestureAt;
    /** Which way it looked before it turned to somebody. */
    @org.jetbrains.annotations.Nullable
    private Float yawBeforeGesture;

    private void turnBackAfterGesture(long now) {
        if (yawBeforeGesture == null || now < nextGestureAt + GESTURE_PAUSE) {
            return;
        }
        if (this.getNavigation().isDone() && threatManager.getCurrentTarget().isEmpty()) {
            this.setYRot(yawBeforeGesture);
            this.yBodyRot = yawBeforeGesture;
        }
        yawBeforeGesture = null;
    }

    /**
     * Lifts the arm, and turns to somebody if there is somebody. Does not disturb a fight.
     * @return whether there was a gesture; not while the last one is only just over
     */
    public boolean gesture(@org.jetbrains.annotations.Nullable net.minecraft.world.entity.Entity towards) {
        long now = this.level().getGameTime();
        if (now < nextGestureAt || this.isSleeping() || threatManager.getCurrentTarget().isPresent()) {
            return false;
        }
        nextGestureAt = now + GESTURE_PAUSE;
        if (towards != null && towards != this) {
            this.getLookControl().setLookAt(towards, 60.0F, 40.0F);
            if (this.getNavigation().isDone() && !this.isPassenger()) {
                float yaw = (float) Math.toDegrees(Math.atan2(
                        towards.getZ() - this.getZ(), towards.getX() - this.getX())) - 90.0F;
                if (yawBeforeGesture == null) {
                    yawBeforeGesture = this.getYRot();
                }
                this.setYRot(yaw);
                this.yBodyRot = yaw;
                this.setYHeadRot(yaw);
            }
        }
        this.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        playMoment(com.storynpcs.domain.animation.AnimationMoment.WORKING);
        return true;
    }

    /** Bard buff pulses and healer scans — bounded by each role's own cadence. */
    private void tickSocialRoles(long now) {
        turnBackAfterGesture(now);
        if (!(this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel)
                || companionPaused || !isAlive()) {
            return;
        }
        if (bardRole != null && now >= bardNextPlayTick) {
            bardNextPlayTick = now + Math.max(20, bardRole.getCooldownTicks());
            var buffRl = bardRole.getBuffEffect() != null
                    ? net.minecraft.resources.Identifier.tryParse(bardRole.getBuffEffect().toString())
                    : null;
            var buff = buffRl != null
                    ? net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(buffRl).orElse(null)
                    : null;
            if (buff != null) {
                double r2 = bardRole.getEffectRadiusBlocks() * bardRole.getEffectRadiusBlocks();
                var players = serverLevel.getEntitiesOfClass(net.minecraft.server.level.ServerPlayer.class,
                        this.getBoundingBox().inflate(bardRole.getEffectRadiusBlocks()),
                        p -> p.isAlive() && p.distanceToSqr(this) <= r2);
                for (var p : players) {
                    p.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                            buff, Math.max(20, bardRole.getPlayDurationTicks()), 0, true, true));
                }
                if (!players.isEmpty()) {
                    com.storynpcs.runtime.NpcGestures.bless(this, players);
                    com.storynpcs.runtime.NpcGestures.song(this,
                            bardRole.getSongId() == null ? null : bardRole.getSongId().toString());
                }
            }
        }
        if (healerRole != null
                && now - healerLastScanTick >= Math.max(1, healerRole.getScanPeriodTicks())) {
            healerLastScanTick = now;
            double r2 = healerRole.getRangeBlocks() * healerRole.getRangeBlocks();
            var box = this.getBoundingBox().inflate(healerRole.getRangeBlocks());
            net.minecraft.world.entity.LivingEntity best = null;
            double bestMissing = 0;
            for (var entity : serverLevel.getEntitiesOfClass(
                    net.minecraft.world.entity.LivingEntity.class, box,
                    e -> e.isAlive() && e != this && e.distanceToSqr(this) <= r2)) {
                boolean eligible = switch (healerRole.getTargetPolicy()) {
                    case PLAYERS_ONLY -> entity instanceof net.minecraft.server.level.ServerPlayer;
                    case ALLIES -> entity instanceof net.minecraft.server.level.ServerPlayer
                            || entity instanceof StoryNpcEntity;
                    case ANY_LIVING -> true;
                };
                if (!eligible) continue;
                double missing = entity.getMaxHealth() - entity.getHealth();
                if (missing > bestMissing && missing >= 1.0) {
                    var last = healerCooldowns.get(entity.getUUID());
                    if (last != null && now - last < healerRole.getCooldownTicks()) continue;
                    best = entity;
                    bestMissing = missing;
                }
            }
            if (best != null) {
                best.heal(healerRole.getHealAmount());
                com.storynpcs.runtime.NpcGestures.heal(this, best);
                healerCooldowns.put(best.getUUID(), now);
            }
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DEFINITION_ID, "");
        builder.define(CLIENT_VIEW, "");
        builder.define(ANIMATION_STANCE, com.storynpcs.domain.npc.NpcAi.AnimationStance.NORMAL.ordinal());
        builder.define(EMOTE, com.storynpcs.domain.npc.NpcEmote.NONE.ordinal());
        builder.define(EMOTE_ELAPSED, 0);
        builder.define(EMOTE_TICKS_TOTAL, 0);
        builder.define(ANIMATION, "");
        builder.define(ANIMATION_START, 0L);
        builder.define(ANIMATION_PLAYBACK, 0);
        builder.define(TALKING, false);
        builder.define(SEATED, false);
        builder.define(SHIELDED, false);
        builder.define(SHOWN_LEVEL, 0);
        builder.define(SHOWN_RANK, com.storynpcs.domain.level.NpcRank.NORMAL.ordinal());
    }

    // ---- level ----

    /** The level of this NPC, 0 when it has none. On a client, 0 also when the server does not show it. */
    public int getNpcLevel() {
        return this.level().isClientSide() ? this.entityData.get(SHOWN_LEVEL) : leveling.level();
    }

    public com.storynpcs.domain.level.NpcRank getNpcRank() {
        if (!this.level().isClientSide()) return leveling.rank();
        var ranks = com.storynpcs.domain.level.NpcRank.values();
        return ranks[net.minecraft.util.Mth.clamp(this.entityData.get(SHOWN_RANK), 0, ranks.length - 1)];
    }

    /** Damage from the definition as it counts at the level of this NPC. Server only. */
    public double levelDamage(double written) {
        return leveling.damage(written);
    }

    /** Full health, also when it was read from the disk just now and its level is not counted yet. */
    public void recover() {
        leveling.forgetWounds();
        this.setHealth(this.getMaxHealth());
    }

    /** Gives this NPC the level of the one who called it, for good. Its rank stays its own. */
    public void takeLevelOf(StoryNpcEntity caller) {
        if (caller.getNpcLevel() > 0) leveling.give(caller.getNpcLevel(), null);
    }

    /**
     * Gives this NPC a level that its definition does not say; 0 goes back to the definition.
     * @param rank null for the rank of the definition
     */
    public void giveLevel(int level, @org.jetbrains.annotations.Nullable com.storynpcs.domain.level.NpcRank rank) {
        leveling.give(level, rank);
    }

    void showLevel(int level, com.storynpcs.domain.level.NpcRank rank) {
        this.entityData.set(SHOWN_LEVEL, level);
        this.entityData.set(SHOWN_RANK, rank.ordinal());
    }

    /** The place that decides in which region this NPC is at home, also while it wanders. */
    BlockPos homeOrPlace() {
        return startPosition == null ? this.blockPosition() : startPosition;
    }

    /** Vanilla adds experience for equipment; a level counts for all of it. */
    @Override
    protected int getBaseExperienceReward(net.minecraft.server.level.ServerLevel level) {
        return (int) Math.round(super.getBaseExperienceReward(level) * leveling.experienceFactor());
    }

    /** The experience that this player gets for an amount this NPC gives. */
    private int experienceFor(int amount, @org.jetbrains.annotations.Nullable ServerPlayer player) {
        var mod = StoryNpcsAccess.mod(this);
        if (player == null || mod == null || leveling.level() == 0) return amount;
        return (int) Math.round(amount * com.storynpcs.domain.level.LevelGrowth.shareForPlayer(leveling.level(),
                mod.getPlayerLevels().of(player),
                com.storynpcs.config.ServerSettings.LEVELS_FULL_XP_LEVELS_BELOW.get().intValue()));
    }

    /**
     * Plays an animation of this world or one that comes with the mod, from its start. One that
     * repeats or stays goes on until {@link #stopAnimation} or the next animation.
     * @return false when there is no such animation
     */
    public boolean playAnimation(com.storynpcs.domain.common.NamespacedId id) {
        return playAnimation(id, 0);
    }

    /**
     * Keeps an animation going for so many ticks; one that is made to end is repeated. When the NPC
     * is already playing it, it goes on without starting anew. With 0 ticks it plays as it was made.
     * @return false when there is no such animation
     */
    public boolean playAnimation(com.storynpcs.domain.common.NamespacedId id, int ticks) {
        var animation = findAnimation(id);
        if (animation == null) return false;
        long now = this.level().getGameTime();
        var playback = animation.getPlayback();
        boolean ends = playback == com.storynpcs.domain.animation.Playback.ONCE;
        if (ticks <= 0) {
            play(id, playback, ends ? now + withWayBack(animation) : Long.MAX_VALUE);
        } else if (animationUntil != 0 && id.equals(playedAnimation())) {
            animationUntil = now + ticks;
        } else {
            play(id, ends ? com.storynpcs.domain.animation.Playback.REPEAT : playback, now + ticks);
        }
        return true;
    }

    public void stopAnimation() {
        if (this.level().isClientSide()) return;
        animationUntil = 0;
        this.entityData.set(ANIMATION, "");
    }

    /** The animation the NPC was told to play, or null. */
    public com.storynpcs.domain.common.NamespacedId playedAnimation() {
        String id = this.entityData.get(ANIMATION);
        return id.isEmpty() ? null : com.storynpcs.domain.common.NamespacedId.of(id);
    }

    /** One round of the animation the author chose for a blow or for work; never in place of a running one. */
    public void playMoment(com.storynpcs.domain.animation.AnimationMoment moment) {
        if (animationUntil != 0) return;
        var id = getDefinition().map(NpcDefinition::getDisplay)
                .map(display -> display.getAnimations().get(moment)).orElse(null);
        var animation = findAnimation(id);
        if (animation == null) return;
        play(id, com.storynpcs.domain.animation.Playback.ONCE,
                this.level().getGameTime() + withWayBack(animation));
    }

    private com.storynpcs.domain.animation.NpcAnimation findAnimation(com.storynpcs.domain.common.NamespacedId id) {
        var mod = StoryNpcsAccess.mod(this);
        return id == null || this.level().isClientSide() || mod == null ? null : mod.getRegistry().findAnimation(id);
    }

    private static int withWayBack(com.storynpcs.domain.animation.NpcAnimation animation) {
        return animation.length() + com.storynpcs.domain.animation.AnimationSampler.CHANGE_TICKS;
    }

    private void play(com.storynpcs.domain.common.NamespacedId id,
                      com.storynpcs.domain.animation.Playback playback, long until) {
        animationUntil = until;
        this.entityData.set(ANIMATION, id.toString());
        this.entityData.set(ANIMATION_START, this.level().getGameTime());
        this.entityData.set(ANIMATION_PLAYBACK, playback.ordinal());
    }

    long animationStart() { return this.entityData.get(ANIMATION_START); }

    com.storynpcs.domain.animation.Playback animationPlayback() {
        var all = com.storynpcs.domain.animation.Playback.values();
        return all[Math.floorMod(this.entityData.get(ANIMATION_PLAYBACK), all.length)];
    }

    /** Whether a player is talking to the NPC or has its shop open. */
    public boolean isTalking() { return this.entityData.get(TALKING); }

    /** Whether players see a shield around it, as in a boss fight. */
    public boolean showsShield() { return this.entityData.get(SHIELDED); }
    public void setShowsShield(boolean shielded) { this.entityData.set(SHIELDED, shielded); }

    public void setTalking(boolean talking) { this.entityData.set(TALKING, talking); }

    /** Client: how the NPC's figure is held. */
    public com.storynpcs.entity.NpcFigure figure() { return figure; }

    /**
     * Starts an emote for {@code durationTicks} (clamped per
     * {@link com.storynpcs.domain.npc.NpcEmote#MAX_DURATION_TICKS}); passing
     * {@link com.storynpcs.domain.npc.NpcEmote#NONE} stops the active emote.
     * Server-authoritative — client calls are ignored since the lifecycle lives
     * on the server and mirrors down through the synced data.
     */
    public void playEmote(com.storynpcs.domain.npc.NpcEmote emote, int durationTicks) {
        if (this.level().isClientSide()) return;
        emoteState.start(emote, durationTicks);
        pushEmoteSync();
    }

    public void stopEmote() {
        playEmote(com.storynpcs.domain.npc.NpcEmote.NONE, 0);
    }

    /** The emote currently rendered — resolved from synced data on the client. */
    public com.storynpcs.domain.npc.NpcEmote activeEmote() {
        if (this.level().isClientSide()) {
            int total = this.entityData.get(EMOTE_TICKS_TOTAL);
            int elapsed = this.entityData.get(EMOTE_ELAPSED);
            return total > 0 && elapsed < total
                    ? com.storynpcs.domain.npc.NpcEmote.byOrdinal(this.entityData.get(EMOTE))
                    : com.storynpcs.domain.npc.NpcEmote.NONE;
        }
        return emoteState.current();
    }

    /** Normalized emote progress in {@code [0,1]} for pose interpolation; 0 when inactive. */
    public float emoteProgress() {
        if (this.level().isClientSide()) {
            int total = this.entityData.get(EMOTE_TICKS_TOTAL);
            return total <= 0 ? 0f
                    : Math.min(1f, this.entityData.get(EMOTE_ELAPSED) / (float) total);
        }
        return emoteState.progress();
    }

    private void pushEmoteSync() {
        this.entityData.set(EMOTE, emoteState.current().ordinal());
        this.entityData.set(EMOTE_TICKS_TOTAL, emoteState.totalTicks());
        this.entityData.set(EMOTE_ELAPSED,
                emoteState.totalTicks() - emoteState.remainingTicks());
    }

    /** The authored resting animation stance resolved from the definition. */
    public com.storynpcs.domain.npc.NpcAi.AnimationStance animationStance() {
        int ordinal = this.entityData.get(ANIMATION_STANCE);
        var stances = com.storynpcs.domain.npc.NpcAi.AnimationStance.values();
        return ordinal >= 0 && ordinal < stances.length
                ? stances[ordinal] : com.storynpcs.domain.npc.NpcAi.AnimationStance.NORMAL;
    }

    public String getDefinitionId() {
        return this.entityData.get(DEFINITION_ID);
    }

    public void setDefinitionId(String definitionId) {
        this.entityData.set(DEFINITION_ID, definitionId != null ? definitionId : "");
        this.state.setDefinitionId(definitionId);
        if (!loadingSavedData && (this.state.getActorId() == null || this.state.getActorId().isBlank())) {
            // Every fresh entity receives its own logical actor. Clones must not
            // collapse into one actor merely because they share a definition.
            this.state.setActorId("storynpcs:actor/" + this.getUUID());
        }
        applyDefinition();
        if (!loadingSavedData) {
            refreshActorProjection();
        }
    }

    /** Durable logical identity associated with this entity projection. */
    public String getActorId() {
        return state.getActorId();
    }

    public void setActorId(String actorId) {
        state.setActorId(actorId);
        refreshActorProjection();
    }

    private void refreshActorProjection() {
        if (this.level().isClientSide()) {
            return;
        }
        StoryNpcs mod = StoryNpcsAccess.mod(this);
        net.minecraft.server.MinecraftServer server = this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel
                ? serverLevel.getServer()
                : null;
        if (mod == null || mod.getActorLifecycleService(server) == null) {
            return;
        }
        try {
            NamespacedId actorId = NamespacedId.of(getActorId());
            NamespacedId definitionId = NamespacedId.of(getDefinitionId());
            var result = mod.getActorLifecycleService(server).bindProjection(actorId, definitionId, this.getUUID());
            if (!result.applied()) {
                StoryNpcs.LOGGER.warn("Could not bind StoryNPC actor {} to projection {}: {}",
                        actorId, this.getUUID(), result.diagnostic());
            }
        } catch (RuntimeException e) {
            StoryNpcs.LOGGER.warn("Could not bind StoryNPC projection {}: {}", this.getUUID(), e.getMessage());
            try {
                NamespacedId actorId = NamespacedId.of(getActorId());
                mod.getActorLifecycleService(server).failProjection(actorId, this.getUUID(), e.getMessage());
            } catch (RuntimeException ignored) {
                // An invalid logical actor ID cannot be represented in a lifecycle event;
                // the warning above remains the diagnostic for malformed legacy NBT.
            }
        }
    }

    private static final String FIGHT_POST_KEY = "storynpcs:fight_post";

    /**
     * An NPC that stands somewhere notes the spot when a fight begins, a hit lands or a player pushes it,
     * and goes back to it afterwards. It is the spot itself, not {@link #getStartPosition()}: owners also move
     * NPCs with commands, and those belong where they were put last.
     */
    private void rememberFightPost() {
        if (isHired() || isHiddenDefeat() || routine.step() != null || getPersistentData().contains(FIGHT_POST_KEY)
                || getPersistentData().contains(com.storynpcs.runtime.job.NpcWorker.POST_KEY)) {
            return; // a companion follows; a worker and whoever has a daily routine go back by themselves
        }
        boolean stands = getDefinition().map(NpcDefinition::getAi)
                .filter(ai -> ai.isReturnToStart()
                        && ai.getMovementType() == com.storynpcs.domain.npc.NpcAi.MovementType.STANDING)
                .isPresent();
        if (stands) {
            CompoundTag post = new CompoundTag();
            post.putDouble("x", getX());
            post.putDouble("y", getY());
            post.putDouble("z", getZ());
            post.putFloat("yaw", getYRot());
            getPersistentData().put(FIGHT_POST_KEY, post);
        }
    }

    /** Where it stood before the fight or the push, or null when it has nowhere to go back to. */
    @org.jetbrains.annotations.Nullable
    public net.minecraft.world.phys.Vec3 fightPost() {
        if (!getPersistentData().contains(FIGHT_POST_KEY)) return null;
        CompoundTag post = getPersistentData().getCompoundOrEmpty(FIGHT_POST_KEY);
        return new net.minecraft.world.phys.Vec3(post.getDoubleOr("x", 0.0), post.getDoubleOr("y", 0.0), post.getDoubleOr("z", 0.0));
    }

    /** It is back at its post, and looks the way it did before. */
    public void takeFightPost() {
        if (getPersistentData().contains(FIGHT_POST_KEY)) {
            net.minecraft.world.phys.Vec3 post = fightPost();
            // The last step too, or many small pushes would move it away little by little.
            if (position().distanceToSqr(post) < 1) {
                setPos(post);
                setDeltaMovement(0, getDeltaMovement().y, 0);
                getMoveControl().setWantedPosition(post.x, post.y, post.z, 0);
            }
            face(getPersistentData().getCompoundOrEmpty(FIGHT_POST_KEY).getFloatOr("yaw", 0.0F));
            forgetFightPost();
        }
    }

    public void forgetFightPost() {
        getPersistentData().remove(FIGHT_POST_KEY);
    }

    /** Where it belongs right now: its home, or the place where it spends this part of its day. */
    public BlockPos getStartPosition() {
        BlockPos place = routine == null ? null : routine.place();
        return place == null ? homePosition() : place;
    }

    /** Where it was set down. */
    public BlockPos homePosition() {
        if (startPosition == null) {
            // Never pin a below-world position — a lazy snapshot taken while
            // the entity falls out of the world would make every future
            // return-to-start unreachable.
            BlockPos here = this.blockPosition();
            if (here.getY() >= this.level().dimensionType().minY()) {
                startPosition = here;
            }
        }
        return startPosition;
    }

    public void setStartPosition(BlockPos startPosition) {
        this.startPosition = startPosition;
        forgetFightPost();
        if (routine != null) routine.forgetHome();
    }

    public StoryNpcState getState() {
        return state;
    }

    public Optional<NpcDefinition> getDefinition() {
        if (state == null) return Optional.empty();
        var mod = StoryNpcsAccess.mod(this);
        return mod != null ? state.resolveDefinition(mod.getRegistry()) : Optional.empty();
    }

    /**
     * The definition as rendering should see it. On the server this is {@link #getDefinition()};
     * on the client it is the synced render view (display + marks only), falling back to a local
     * registry lookup when no view has arrived yet.
     */
    public Optional<NpcDefinition> getRenderDefinition() {
        if (!this.level().isClientSide()) return getDefinition();
        String json = this.entityData.get(CLIENT_VIEW);
        if (!json.equals(clientViewJson)) {
            clientViewJson = json;
            clientView = com.storynpcs.domain.npc.NpcClientView.fromJson(json);
        }
        return clientView.isPresent() ? clientView : getDefinition();
    }

    /** Server: re-projects the render view when the resolved definition object changed. */
    public void syncClientView() {
        if (this.level().isClientSide()) return;
        NpcDefinition def = getDefinition().orElse(null);
        if (def == clientViewSource && def != null) return;
        clientViewSource = def;
        updateHitbox();
        String json = def == null ? "" : com.storynpcs.domain.npc.NpcClientView.toJson(def);
        if (!json.equals(this.entityData.get(CLIENT_VIEW))) {
            this.entityData.set(CLIENT_VIEW, json);
        }
    }

    /** Client: set on the figure in the NPC editor, which stands in no world. */
    private boolean preview = false;

    /** True for the figure an editor screen draws; it has no name plate of its own. */
    public boolean isPreview() { return preview; }

    /** Client: makes this entity, which is not in the world, look like {@code definition}. */
    public void showPreviewOf(NpcDefinition definition) {
        preview = true;
        this.entityData.set(CLIENT_VIEW, com.storynpcs.domain.npc.NpcClientView.toJson(definition));
        if (definition.getAi() != null) applyAnimationStance(definition.getAi().getAnimationStance());
        if (definition.getInventory() != null) applyEquipmentProjection(definition.getInventory());
        updateHitbox();
    }

    /** One-shot init-hook latch — scripts init on the first live server tick. */
    private boolean scriptInitFired = false;

    /**
     * P9-2: dispatch an entity hook to the scripts bound in this NPC's
     * definition. Every dispatch is metered+quarantined by the script runtime;
     * this seam adds only the context assembly. A missing mod/runtime or a
     * definition without bound scripts is a silent no-op — scripting is an
     * optional authored layer, never an entity invariant.
     */
    private boolean dispatchScriptHook(com.storynpcs.script.ScriptHook hook,
                                    net.minecraft.server.level.ServerPlayer player) {
        var mod = StoryNpcsAccess.mod(this);
        if (mod == null || mod.getApplicationService() == null) {
            return false;
        }
        var definition = getDefinition().orElse(null);
        if (definition == null || definition.getScripts().isEmpty()) {
            return false;
        }
        try {
            return !mod.getScriptRuntime().dispatchFor(hook,
                    com.storynpcs.script.api.ScriptContext.of(hook.jsName(),
                            getDefinitionId(), getUUID().toString(),
                            player == null ? null : player.getUUID().toString(),
                            player == null ? null : player.getScoreboardName(),
                            level().dimension().identifier().toString()),
                    definition.getScripts()).isEmpty();
        } catch (RuntimeException dispatchFailure) {
            // The scheduler isolates script failures itself; this guard keeps a
            // lookup/runtime hiccup from breaking the entity tick path.
            StoryNpcs.LOGGER.debug("Script hook {} dispatch failed for {}: {}",
                    hook, getDefinitionId(), dispatchFailure.toString());
            return false;
        }
    }

    private final com.storynpcs.domain.npc.DisplayProjectionCache displayProjectionCache =
            new com.storynpcs.domain.npc.DisplayProjectionCache();

    /**
     * The resolved display projection for this entity, or null when the
     * definition/display is unavailable. Content-fingerprinted so definition
     * edits re-resolve while identical frames reuse the cached projection.
     */
    public com.storynpcs.domain.npc.DisplayProjection displayProjection() {
        Optional<NpcDefinition> def = getRenderDefinition();
        if (def.isEmpty() || def.get().getDisplay() == null) return null;
        var look = displayProjectionCache.projectionFor(getUUID(), def.get().getDisplay());
        if (!look.isMob()) return look;
        if (look != mobLook) {
            mobLook = look;
            MobBody body = MobBody.create(look, this.level()).orElse(null);
            mobBody = this.level().isClientSide() ? body : null;
            mobSeenAt = Integer.MIN_VALUE;
            if (body == null) {
                // Its mod is missing: the NPC shows as a human until it is back.
                sizedMobLook = look;
            } else {
                var size = body.size();
                sizedMobLook = look.withBody(size.width(), size.height(), size.eyeHeight());
            }
        }
        return sizedMobLook;
    }

    /** The look that {@link #mobBody} was made for, and the same one with the size of that mob. */
    private com.storynpcs.domain.npc.DisplayProjection mobLook, sizedMobLook;
    private MobBody mobBody;
    private int mobSeenAt = Integer.MIN_VALUE;

    /** Client: the mob this NPC looks like, ready to be drawn; null for a human body. */
    @org.jetbrains.annotations.Nullable
    public MobBody mobBody() {
        var look = displayProjection();
        if (look == null || !look.isMob() || mobBody == null) return null;
        boolean unseen = mobSeenAt == Integer.MIN_VALUE;
        mobSeenAt = this.tickCount;
        if (unseen) mobBody.tick(this);
        else mobBody.follow(this);
        return mobBody;
    }

    /** Client: draws a human instead, after the mob could not be drawn. */
    public void giveUpMobBody() { mobBody = null; }

    /** Client: moves the mob this NPC looks like, as long as somebody sees it. */
    public void tickMobBody() {
        if (mobBody != null && mobSeenAt != Integer.MIN_VALUE && this.tickCount - mobSeenAt <= 20) {
            mobBody.tick(this);
        }
    }

    /** On a chair, boat or horse the body goes down to where its legs bend; a mob sits as it always does. */
    @Override
    public net.minecraft.world.phys.Vec3 getVehicleAttachmentPoint(net.minecraft.world.entity.Entity vehicle) {
        var look = displayProjection();
        if (look == null) return super.getVehicleAttachmentPoint(vehicle);
        double scale = look.scaleY() * look.modelSize() / 5.0;
        net.minecraft.world.phys.Vec3 seat = look != mobLook && look.isMob()
                ? MobBody.type(look.mobId()).map(type -> type.getDimensions().attachments()
                        .get(net.minecraft.world.entity.EntityAttachment.VEHICLE, 0, this.getYRot())).orElse(net.minecraft.world.phys.Vec3.ZERO)
                : new net.minecraft.world.phys.Vec3(0, look.sitDown(), 0);
        return seat.scale(scale);
    }

    /** The box in which one sees it: a dragon's wings reach far out of the box that players can hit. */
    public net.minecraft.world.phys.AABB seenBox(net.minecraft.world.phys.AABB box) {
        return mobBody == null ? box : box.inflate(box.getXsize(), box.getYsize() / 2, box.getZsize());
    }

    /** The hitbox of the authored size; null while the NPC has the size of its entity type. */
    private com.storynpcs.domain.npc.DisplayProjection.ProjectedHitbox authoredHitbox;
    private static final float HEAD_ABOVE_BOX = 0.2F;
    /** Above zero while the NPC itself moves, see {@link #withWalkingBody}. */
    private int walkingBody = 0;

    /** Takes over the hitbox of the current definition, or on a client of the synced view. */
    private void updateHitbox() {
        var hitbox = projectedHitbox();
        var body = this.getType().getDimensions();
        if (hitbox != null && Math.abs(hitbox.width() - body.width()) < 1.0E-4F
                && Math.abs(hitbox.height() - body.height()) < 1.0E-4F) {
            hitbox = null;
        }
        if (hitbox != null && hitbox.height() > body.height() && !displayProjection().isMob()) {
            // The head of a player-shaped model ends 0.2 blocks above the box. That grows with the
            // size, and a giant's forehead and name plate would be left out.
            float above = HEAD_ABOVE_BOX * (hitbox.height() / body.height() - 1.0F);
            hitbox = new com.storynpcs.domain.npc.DisplayProjection.ProjectedHitbox(
                    hitbox.width(), hitbox.height() + above, hitbox.eyeHeight(), hitbox.solid());
        }
        if (!java.util.Objects.equals(hitbox, authoredHitbox)) {
            authoredHitbox = hitbox;
            this.refreshDimensions();
        }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (CLIENT_VIEW.equals(key) && this.level().isClientSide()) updateHitbox();
    }

    /** What others click, hit and see over: the authored size, or the normal body while it walks. */
    net.minecraft.world.entity.EntityDimensions currentSize() {
        var type = this.getType().getDimensions();
        var body = type.scale(this.getScale());
        return authoredHitbox == null || walkingBody > 0 ? body
                : body.scale(authoredHitbox.width() / type.width(), authoredHitbox.height() / type.height());
    }

    /**
     * Eyes of a small NPC are at its own height, or shots at it would pass over it. A big one keeps
     * the eyes of a normal body: other mobs look for the eyes, which would be inside the ceiling of
     * every room lower than the NPC.
     */
    float eyeHeightFor(float normal) {
        return authoredHitbox == null || walkingBody > 0 ? normal
                : Math.min(normal, authoredHitbox.eyeHeight() * this.getScale());
    }

    /**
     * Runs {@code action} while this NPC has the body of a normal-sized one. Walking, path finding,
     * pushing and suffocation go by that body whatever the authored size is: a giant still gets
     * through the doors and under the ceilings of the place it was put in, and a tiny NPC does not
     * slip out through a gap. Only what others do to the NPC goes by its authored size.
     */
    public <T> T withWalkingBody(java.util.function.Supplier<T> action) {
        if (authoredHitbox == null) return action.get();
        if (walkingBody++ == 0) this.refreshDimensions();
        try {
            return action.get();
        } finally {
            if (--walkingBody == 0) this.refreshDimensions();
        }
    }

    @Override
    public void tick() {
        withWalkingBody(() -> {
            super.tick();
            return null;
        });
        if (this.level().isClientSide()) tickMobBody();
    }

    @Override
    public void move(net.minecraft.world.entity.MoverType type, net.minecraft.world.phys.Vec3 movement) {
        withWalkingBody(() -> {
            super.move(type, movement);
            return null;
        });
    }

    /** Others bump into the normal body, not into the whole space a giant takes up. */
    @Override
    public void push(net.minecraft.world.entity.Entity other) {
        if (!level().isClientSide() && isInAnotherLookThan(other)) return;
        if (authoredHitbox == null || withWalkingBody(this::getBoundingBox).intersects(other.getBoundingBox())) {
            if (other instanceof Player && !level().isClientSide()) rememberFightPost();
            super.push(other);
        }
    }

    /** Those whom nobody sees together walk through each other, or people would be shoved about by nothing. */
    private boolean isInAnotherLookThan(net.minecraft.world.entity.Entity other) {
        if (other instanceof ServerPlayer player) return !broadcastToPlayer(player);
        return other instanceof StoryNpcEntity npc
                && !java.util.Objects.equals(storynpcs$siteView(), npc.storynpcs$siteView());
    }

    /** The command: whoever brings the NPC to another place wants it to stay there. */
    @Override
    public boolean teleportTo(net.minecraft.server.level.ServerLevel level, double x, double y, double z,
                              java.util.Set<net.minecraft.world.entity.Relative> relative, float yaw, float pitch,
                              boolean resetCamera) {
        forgetFightPost();
        return super.teleportTo(level, x, y, z, relative, yaw, pitch, resetCamera);
    }

    /** Vanilla moves a mob that grows to a free spot; an NPC stays where it was put. */
    @Override
    public void refreshDimensions() {
        boolean physicsOff = this.noPhysics;
        this.noPhysics = true;
        try {
            super.refreshDimensions();
        } finally {
            this.noPhysics = physicsOff;
        }
    }

    /**
     * Hitbox dimensions are applied through {@link StoryNpcHitboxHandler}, which
     * projects the display contract via {@code EntityEvent.Size}; statue mode
     * (hitboxState 1) additionally disables pushing.
     */
    public com.storynpcs.domain.npc.DisplayProjection.ProjectedHitbox projectedHitbox() {
        var projection = displayProjection();
        return projection != null ? projection.hitbox() : null;
    }

    @Override
    public boolean isPushable() {
        if (routine != null && routine.isResting()) return false;
        Optional<NpcDefinition> def = getDefinition();
        if (def.isPresent() && def.get().getDisplay() != null
                && def.get().getDisplay().getHitboxState() == 1) {
            return false;
        }
        return super.isPushable();
    }

    public static void onLivingKnockback(
            net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof StoryNpcEntity npc) || npc.level().isClientSide()) {
            return;
        }
        npc.getDefinition()
                .map(NpcDefinition::getStats)
                .map(stats -> stats.getResistances())
                .ifPresent(resistances -> event.setStrength(
                        resistances.scaleKnockback(event.getStrength())));
    }

    public void applyDefinition() {
        var mod = StoryNpcsAccess.mod(this);
        if (mod == null) return;
        // Push the new display/marks to tracking clients right away.
        clientViewSource = null;
        syncClientView();

        // The whole nameplate projection is hidden-guarded: re-writing
        // customName while hidden would re-arm the crosshair-pick plate
        // (shouldShowName renders hasCustomName on invisible entities).
        // Reappearance re-applies the authored name.
        if (!isHiddenDefeat()) {
            state.getDisplayName(mod.getRegistry()).ifPresent(name -> {
                this.setCustomName(Component.literal(name));
                this.setCustomNameVisible(true);
            });
        }

        state.getStats(mod.getRegistry()).ifPresent(stats -> {
            var maxHealthAttr = this.getAttribute(Attributes.MAX_HEALTH);
            // A resolved-corpse husk reloading mid-window must stay at 0 HP —
            // restoring health here would resurrect it carrying
            // deathDropsResolved, silently eating the next real death's
            // authored drops and events.
            if (maxHealthAttr != null && stats.getMaxHealth() > 0) {
                maxHealthAttr.setBaseValue(stats.getMaxHealth());
            }
            var speedAttr = this.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speedAttr != null && stats.getMovementSpeed() > 0) {
                speedAttr.setBaseValue(stats.getMovementSpeed());
            }
            var damageAttr = this.getAttribute(Attributes.ATTACK_DAMAGE);
            if (damageAttr != null) {
                damageAttr.setBaseValue(stats.getAttackDamage());
            }
            var knockbackAttr = this.getAttribute(Attributes.ATTACK_KNOCKBACK);
            if (knockbackAttr != null && stats.getMelee() != null) {
                knockbackAttr.setBaseValue(stats.getMelee().getKnockbackStrength());
            }
            var followAttr = this.getAttribute(Attributes.FOLLOW_RANGE);
            if (followAttr != null && stats.getAggroRange() > 0) {
                followAttr.setBaseValue(stats.getAggroRange());
            }
            // Unconditional: an authored 0 must clear a previously applied
            // reward, not leave the stale value armed on the live entity.
            this.xpReward = Math.max(0, stats.getXpReward());
        });
        leveling.refresh();
        if (!deathDropsResolved && !loadedFromDisk) {
            this.setHealth(this.getMaxHealth());
        }

        state.resolveDefinition(mod.getRegistry()).ifPresent(def -> {
            if (def.getAi() != null) {
                if (this.getNavigation() instanceof GroundPathNavigation groundNav) {
                    // B6 door vocabulary: open when doorInteract or doorBust —
                    // busting still requires the navigator to route to doors.
                    groundNav.setCanOpenDoors(def.getAi().isDoorInteract() || def.getAi().isDoorBust());
                }
                this.setPathfindingMalus(PathType.WATER, def.getAi().isAvoidWater() ? -1.0F : 0.0F);
                this.threatManager.setAggroDurationTicks(def.getAi().getAggroDurationTicks());
                if (!isHiddenDefeat()) {
                    // A hidden statue re-asserts its own posture — a definition
                    // refresh must not visibly resurface it mid-countdown.
                    applyAnimationStance(def.getAi().getAnimationStance());
                }
            }
            var display = def.getDisplay();
            if (display != null) {
                // Hidden visibility is authoritative entity state, but must not
                // resurface a hidden-defeat statue mid-countdown.
                if (!isHiddenDefeat()) {
                    this.setInvisible(display.getVisibility() == 1);
                }
            }

            // P3-4: authored equipment projects onto the live equipment slots —
            // armor renders/protects and hand items are visible. Drop chances
            // are pinned to 0 so vanilla never double-dips the authored drop
            // table; drops are exclusively the authored contract.
            if (def.getInventory() != null) {
                applyEquipmentProjection(def.getInventory());
            }

            // P6 bindings: scheduled job instance + social/companion profiles.
            var previousJob = this.jobInstance;
            this.jobInstance = null;
            if (def.getJob() != null) {
                try {
                    // JobInstance construction re-validates the config — an
                    // invalid job that bypassed load validation fails closed
                    // here instead of breaking the entity spawn path.
                    this.jobInstance = new com.storynpcs.domain.job.JobInstance(
                            this.getUUID(), def.getJob());
                    publishJobTransition(this.jobInstance, null);
                } catch (RuntimeException jobFailure) {
                    com.storynpcs.StoryNpcs.LOGGER.warn(
                            "NPC {} carries an invalid job config - job disabled: {}",
                            def.getId(), jobFailure.getMessage());
                }
            }
            if (previousJob != null && previousJob.getState()
                    != com.storynpcs.domain.job.JobInstance.State.STOPPED) {
                // Stopped whether the job was removed or replaced — a swapped
                // instance must not linger as an orphan RUNNING marker (also
                // releases its transient builder-schematic cache).
                var preStop = previousJob.getState();
                previousJob.stop();
                publishJobTransition(previousJob, preStop);
            }
            this.companionProfile = def.getCompanion();
            this.bardRole = def.getBard();
            this.healerRole = def.getHealer();
            this.postmanRole = def.getPostman();
            if (offersService(def)) {
                if (this.followerRole == null) {
                    this.followerRole = new FollowerRole(); // free for hire
                }
            } else if (this.followerRole != null && this.followerRole.getOwnerUuid() == null) {
                this.followerRole = null;
            }
            if (this.companionProfile == null) {
                this.companionPaused = false;
                this.lastWageOutcome = null;
            }

            // P9-2: CONVERSATION/PUPPET jobs bind their scriptId to a scheduler
            // script slot — dispatch budgets/quarantine apply at run time.
            var scheduler = mod.getScriptScheduler();
            if (scheduler != null && this.conversationScriptId != null) {
                scheduler.unregister(this.conversationScriptId);
            }
            this.conversationScriptId = null;
            if (scheduler != null && this.jobInstance != null) {
                var scriptId = this.jobInstance.getConfig().getScriptId();
                var type = this.jobInstance.getConfig().getType();
                if (scriptId != null && (type == com.storynpcs.domain.job.JobType.CONVERSATION
                        || type == com.storynpcs.domain.job.JobType.PUPPET)) {
                    var boundScriptId = java.util.UUID.nameUUIDFromBytes(
                            (getUUID() + "|" + scriptId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    if (scheduler.register(boundScriptId, this.getUUID())) {
                        this.conversationScriptId = boundScriptId;
                    } else {
                        com.storynpcs.StoryNpcs.LOGGER.warn(
                                "Script scheduler capacity reached; disabling script for actor {}", getUUID());
                    }
                }
            }
        });
    }

    /** Changes this NPC alone, see {@link com.storynpcs.domain.npc.NpcPart}. */
    public void changePart(java.util.function.Consumer<com.storynpcs.domain.npc.NpcPart> change) {
        var part = state.getPart() == null ? new com.storynpcs.domain.npc.NpcPart() : state.getPart();
        state.setPart(part);
        change.accept(part);
        showPart();
    }

    /** Gives it a new place; {@link #endPart} brings it back to the old one. */
    public void movePost(net.minecraft.world.phys.Vec3 place) {
        BlockPos before = homePosition();
        changePart(part -> {
            if (part.home() == null && before != null) {
                boolean there = before.closerToCenterThan(this.position(), 1.5);
                part.setHome(there ? this.getX() : before.getX() + 0.5, there ? this.getY() : before.getY(),
                        there ? this.getZ() : before.getZ() + 0.5, this.getYRot());
            }
        });
        routine.interrupt(); // at once, or it goes on with what it was doing for up to a second
        setStartPosition(BlockPos.containing(place));
    }

    public boolean hasPart() {
        return state.getPart() != null;
    }

    /** The NPC is again as its definition says, where it was before. */
    public void endPart() {
        var part = state.getPart();
        if (part == null) return;
        state.setPart(null);
        errand.forget();
        stopEmote();
        double[] home = part.home();
        if (home != null) {
            this.getNavigation().stop();
            this.teleportTo(home[0], home[1], home[2]);
            face((float) home[3]);
            setStartPosition(BlockPos.containing(home[0], home[1], home[2]));
        }
        showPart();
    }

    /** Turns the whole body. */
    public void face(float yaw) {
        this.setYRot(yaw);
        this.yBodyRot = yaw;
        this.setYHeadRot(yaw);
    }

    /** The fight of this NPC as a boss; it asks for nothing while the NPC is none. */
    public com.storynpcs.runtime.boss.BossBattle bossBattle() { return bossBattle; }

    /** After a phase of a boss fight changed how the NPC looks. */
    public void refreshLook() {
        showPart();
        var mod = StoryNpcsAccess.mod(this);
        if (mod != null && !isHiddenDefeat()) {
            state.getDisplayName(mod.getRegistry()).ifPresent(name -> this.setCustomName(Component.literal(name)));
        }
        if (bossBar != null) {
            // Its color and name are chosen when it appears.
            bossBar.removeAllPlayers();
            bossBar = null;
            updateBossBar();
        }
    }

    private void showPart() {
        clientViewSource = null;
        syncClientView();
        getDefinition().ifPresent(npc -> {
            if (npc.getAi() != null && !isHiddenDefeat()) applyAnimationStance(npc.getAi().getAnimationStance());
            applyEquipmentProjection(npc.getInventory() == null
                    ? new com.storynpcs.domain.npc.NpcInventory() : npc.getInventory());
            var speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null && npc.getStats() != null && npc.getStats().getMovementSpeed() > 0) {
                speed.setBaseValue(npc.getStats().getMovementSpeed());
            }
        });
    }

    /**
     * Projects authored equipment onto the live entity slots: armor and hand
     * items render for clients and feed vanilla combat/attribute behavior.
     * Slots absent from the authored map are cleared so a definition refresh
     * that removes an item strips it. The PROJECTILE slot is authored intent
     * for the ranged contract only — it has no live equipment position.
     */
    private void applyEquipmentProjection(com.storynpcs.domain.npc.NpcInventory inventory) {
        applyEquipmentSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,
                inventory, com.storynpcs.domain.npc.NpcInventory.ItemSlot.HELMET);
        applyEquipmentSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,
                inventory, com.storynpcs.domain.npc.NpcInventory.ItemSlot.CHESTPLATE);
        applyEquipmentSlot(net.minecraft.world.entity.EquipmentSlot.LEGS,
                inventory, com.storynpcs.domain.npc.NpcInventory.ItemSlot.LEGGINGS);
        applyEquipmentSlot(net.minecraft.world.entity.EquipmentSlot.FEET,
                inventory, com.storynpcs.domain.npc.NpcInventory.ItemSlot.BOOTS);
        applyEquipmentSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
                inventory, com.storynpcs.domain.npc.NpcInventory.ItemSlot.RIGHT_HAND);
        applyEquipmentSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND,
                inventory, com.storynpcs.domain.npc.NpcInventory.ItemSlot.LEFT_HAND);
    }

    private void applyEquipmentSlot(net.minecraft.world.entity.EquipmentSlot slot,
                                    com.storynpcs.domain.npc.NpcInventory inventory,
                                    com.storynpcs.domain.npc.NpcInventory.ItemSlot authored) {
        // Authored drops are the only drop contract — pin the vanilla drop
        // chance to 0 so equipped gear can never double-dip the drop table.
        this.setDropChance(slot, 0.0F);
        var authoredStack = inventory.getEquipment().get(authored);
        if (authoredStack == null) {
            this.setItemSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
            return;
        }
        var stack = resolveAuthoredStack(authoredStack, "equipment " + authored);
        this.setItemSlot(slot, stack != null ? stack : net.minecraft.world.item.ItemStack.EMPTY);
    }

    /**
     * Resolves an authored {@code NpcItemStack} to a live ItemStack: item id,
     * bounded count, and — when authored — the server-authored
     * {@code components} payload applied through
     * {@link com.storynpcs.item.SavedItemData} (never client-provided NBT).
     * Unknown items resolve null; unparseable component payloads are dropped
     * with a warn-once and the un-enchanted item still applies — a broken
     * payload must not silently delete the authored item.
     */
    public net.minecraft.world.item.ItemStack resolveAuthoredStack(
            com.storynpcs.domain.npc.NpcItemStack authored, String context) {
        var rl = net.minecraft.resources.Identifier.tryParse(
                authored.itemId().toString());
        var item = rl != null
                ? com.storynpcs.item.SavedItemData.item(rl).orElse(null)
                : null;
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            if (unresolvableEquipmentItems.add(context + "=" + authored.itemId())) {
                com.storynpcs.StoryNpcs.LOGGER.warn(
                        "NPC {} {}: unknown item '{}' - skipped",
                        this.getUUID(), context, authored.itemId());
            }
            return null;
        }
        var stack = new net.minecraft.world.item.ItemStack(item,
                Math.min(authored.count(), item.getDefaultMaxStackSize()));
        var components = authored.components();
        if (components != null && !components.isBlank()) {
            try {
                com.storynpcs.item.SavedItemData.apply(this.level().registryAccess(), stack, components);
            } catch (RuntimeException e) {
                if (unresolvableEquipmentItems.add(context + "=" + authored.itemId() + "#components")) {
                    com.storynpcs.StoryNpcs.LOGGER.warn(
                            "NPC {} {}: invalid components payload dropped: {}",
                            this.getUUID(), context, e.getMessage());
                }
            }
        }
        return stack;
    }

    /**
     * Maps the authored resting stance onto entity state: synced for renderers
     * and applied as a pose where the vanilla vocabulary has an equivalent.
     * A combat/loaded entity keeps its current pose — stance only applies
     * while the NPC is not in a vehicle and not dead.
     */
    private void applyAnimationStance(com.storynpcs.domain.npc.NpcAi.AnimationStance stance) {
        var resolved = stance != null ? stance : com.storynpcs.domain.npc.NpcAi.AnimationStance.NORMAL;
        this.entityData.set(ANIMATION_STANCE, resolved.ordinal());
        if (!this.isAlive() || this.isPassenger() || this.getPose() == net.minecraft.world.entity.Pose.DYING) {
            return;
        }
        switch (resolved) {
            case SNEAKING -> this.setPose(net.minecraft.world.entity.Pose.CROUCHING);
            case SITTING -> this.setPose(net.minecraft.world.entity.Pose.SITTING);
            case LYING -> this.setPose(net.minecraft.world.entity.Pose.SLEEPING);
            case NORMAL, DANCING, AIMING -> this.setPose(net.minecraft.world.entity.Pose.STANDING);
            default -> this.setPose(net.minecraft.world.entity.Pose.STANDING);
        }
    }

    /** The bound conversation/puppet script slot, or null when none is registered. */
    public java.util.UUID conversationScriptId() {
        return conversationScriptId;
    }

    /** Server-side boss bar bound to the display contract; null when disabled. */
    private net.minecraft.server.level.ServerBossEvent bossBar;

    // ---- P6 runtime: scheduled job instance + companion/social-role state ----
    private com.storynpcs.domain.job.JobInstance jobInstance;
    private com.storynpcs.runtime.job.NpcWorker worker;
    /** The job for which {@link #worker} was made, or could not be made. */
    private com.storynpcs.domain.job.JobInstance workerJob;

    private final com.storynpcs.runtime.job.OldBuilding oldBuilding = new com.storynpcs.runtime.job.OldBuilding();

    /** What this NPC built before the buildings of the mod changed. */
    public com.storynpcs.runtime.job.OldBuilding getOldBuilding() {
        return oldBuilding;
    }

    /** The builder or farmer in this NPC, or {@code null} if it has no job that is done by hand. */
    public com.storynpcs.runtime.job.NpcWorker getWorker() {
        var job = this.jobInstance != null && routine.mayWork(this.jobInstance) ? this.jobInstance : null;
        if (job != workerJob) {
            closeWorker();
            workerJob = job;
            worker = job == null ? null : com.storynpcs.runtime.job.NpcWorker.start(this, job);
        }
        return worker;
    }

    /** Tries again to make a worker for the job the next time one is asked for. */
    public void retryWork() {
        closeWorker();
    }

    private void closeWorker() {
        if (worker != null) {
            worker.close();
            worker = null;
        }
        workerJob = null;
    }
    private com.storynpcs.domain.companion.CompanionProfile companionProfile;
    private com.storynpcs.domain.role.social.BardRole bardRole;
    private com.storynpcs.domain.role.social.HealerRole healerRole;
    private com.storynpcs.domain.role.social.PostmanRole postmanRole;
    /** Durable wage ledger — persisted in the Companion NBT tag. */
    private final com.storynpcs.domain.companion.WageLedger companionWageLedger =
            new com.storynpcs.domain.companion.WageLedger();
    private long companionHiredTick = -1;
    private boolean companionPaused;
    /** Signature of the last applied companion effect projection — skips modifier churn when unchanged. */
    private int lastCompanionEffectSignature = -1;
    private com.storynpcs.service.StoryNpcsApplicationService.CompanionWageOutcome lastWageOutcome;
    /** P9-2: script bound through the bounded scheduler for CONVERSATION/PUPPET jobs. */
    private java.util.UUID conversationScriptId;
    private long bardNextPlayTick;
    private long healerLastScanTick = -1;
    /** Per-player ITEM_GIVER cooldowns — insertion-bounded so a crowd cannot grow it. */
    private final java.util.Map<java.util.UUID, Long> itemGiverCooldowns =
            new java.util.LinkedHashMap<>(32, 0.75f, false) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<java.util.UUID, Long> e) {
                    return size() > 128;
                }
            };
    /** Per-target healer cooldowns — same bound. */
    private final java.util.Map<java.util.UUID, Long> healerCooldowns =
            new java.util.LinkedHashMap<>(32, 0.75f, false) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<java.util.UUID, Long> e) {
                    return size() > 128;
                }
            };
    /** Chunks force-loaded by a CHUNK_LOADER job — released on entity removal. */
    private final java.util.Set<net.minecraft.world.level.ChunkPos> jobForcedChunks =
            new java.util.HashSet<>();
    private boolean chunkHoldStarted;
    /** Saved by every version in which an NPC has a claim of its own on the chunks that it keeps loaded. */
    public static final String OWN_CHUNK_TICKETS = "OwnChunkTickets";
    /** Saved without {@link #OWN_CHUNK_TICKETS}, and its job has not run since. */
    private boolean sharedChunkHold;
    /** Job types already reported as unsupported — one log line per entity per type. */
    private final java.util.Set<com.storynpcs.domain.job.JobType> unsupportedJobsLogged =
            java.util.EnumSet.noneOf(com.storynpcs.domain.job.JobType.class);

    /** Returns true the first time a job type is logged as unsupported. */
    public boolean markUnsupportedJobLogged(com.storynpcs.domain.job.JobType type) {
        return unsupportedJobsLogged.add(type);
    }

    /**
     * Reconciles the display boss-bar contract with the live ServerBossEvent.
     * Runs periodically on the server thread; the event tracks viewers within
     * 64 blocks (the vanilla boss-bar visibility range) and follows the
     * entity's health fraction. Mode 0 removes the bar entirely.
     */
    private void updateBossBar() {
        var projection = displayProjection();
        if (projection == null || projection.bossBarMode() == 0 || !this.isAlive()
                // Mode 2 is "while fighting".
                || (projection.bossBarMode() == 2 && this.threatManager.getCurrentTarget().isEmpty())) {
            if (bossBar != null) {
                bossBar.removeAllPlayers();
                bossBar = null;
            }
            return;
        }
        if (bossBar == null) {
            net.minecraft.world.BossEvent.BossBarColor color;
            try {
                color = net.minecraft.world.BossEvent.BossBarColor.valueOf(projection.bossBarColor().name());
            } catch (IllegalArgumentException e) {
                color = net.minecraft.world.BossEvent.BossBarColor.PINK;
            }
            bossBar = new net.minecraft.server.level.ServerBossEvent(java.util.UUID.randomUUID(),
                    bossBarTitle(projection.name()),
                    color, net.minecraft.world.BossEvent.BossBarOverlay.PROGRESS);
        }
        bossBar.setName(bossBarTitle(projection.name()));
        bossBar.setProgress(this.getMaxHealth() > 0 ? this.getHealth() / this.getMaxHealth() : 0.0f);
        if (this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            for (var p : serverLevel.players()) {
                if (p.distanceToSqr(this) <= 64.0 * 64.0 && !isHiddenFrom(p)) {
                    bossBar.addPlayer(p);
                } else {
                    bossBar.removePlayer(p);
                }
            }
        }
    }

    private Component bossBarTitle(String name) {
        Component plain = Component.literal(name != null ? name : "StoryNPC");
        int shown = this.entityData.get(SHOWN_LEVEL);
        return shown < 1 ? plain : LevelText.of(shown, leveling.rank()).append(" ").append(plain);
    }

    /** Defeat resolution honors the authored mode contract (P3-2, issue #59). */
    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        // An already-dead entity never re-resolves — prevents a second
        // NpcDefeatedEvent during the corpse window (kill() reaches die()
        // directly, bypassing hurt()'s isDeadOrDying check).
        if (this.dead) {
            return;
        }
        if (this.deathDropsResolved) {
            // Reloaded corpse-husk: the defeat contract already resolved and
            // authored drops already rolled before unload — run only the
            // vanilla corpse path so the body cleans up normally.
            super.die(source);
            return;
        }
        if (questPart != null && !this.level().isClientSide() && questPart.onFall(source)) {
            this.setHealth(this.getMaxHealth());
            return;
        }
        // A resolved defeat never re-resolves: bypass-invulnerability sources
        // (void, /kill) hitting a hidden statue must not reset the respawn
        // countdown or republish the defeat event. The forced health is
        // restored because vanilla tickDeath() (driven by tick(), not our
        // frozen aiStep) would corpse-remove a hidden statue left at 0 HP.
        if (hiddenDefeatTicksLeft != 0) {
            this.setHealth(Math.min(1.0f, this.getMaxHealth()));
            return;
        }
        if (!this.level().isClientSide() && !this.isRemoved()) {
            // P9-2: killed hook fires before the defeat-mode resolution so a
            // scripted reaction observes the kill regardless of outcome mode.
            speaker.say(com.storynpcs.domain.npc.NpcVoice.Moment.DEATH,
                    source.getEntity() instanceof LivingEntity killer ? killer : null);
            errand.forget();
            dispatchScriptHook(com.storynpcs.script.ScriptHook.KILLED,
                    source.getEntity() instanceof ServerPlayer sp ? sp : null);
            com.storynpcs.runtime.job.SummonerWork.dismissWhenDone(this, jobInstance);
            bossBattle.won();
            // One that comes back starts afresh: what it was in the middle of is over.
            scriptMemory.clear();
            routine.interrupt(); // its chair is free for others
            var mod = StoryNpcsAccess.mod(this);
            if (mod != null && mod.getRegistry() != null) {
                // Resolve unconditionally — authored defeat semantics are not
                // coupled to the event bus being reachable.
                var statsOpt = state.getStats(mod.getRegistry());
                if (statsOpt.isPresent()) {
                    var stats = statsOpt.get();
                    var decision = com.storynpcs.domain.npc.DefeatResolution.resolve(stats);
                    // DIE (and unresolved stats) take the normal death path;
                    // HIDE/FLEE suppress it — no corpse, drops, XP, or removal.
                    // The event publishes AFTER the mode dispatch so
                    // subscribers observe post-dispatch state (a HIDE
                    // subscriber sees isHiddenDefeat()==true, a FLEE
                    // subscriber sees the threshold-restored health).
                    if (!decision.performsDeath()) {
                        switch (decision.mode()) {
                            case HIDE -> enterHiddenDefeat(decision.hiddenTicks());
                            case FLEE -> fleeDefeat(decision, source);
                            default -> { }
                        }
                        publishDefeatedEvent(mod, stats);
                        // No LivingDeathEvent fires for these outcomes.
                        mod.getQuestWorldTracker().onDefeated(this, source);
                        fightLog.clear();
                        return;
                    }
                    publishDefeatedEvent(mod, stats);
                    // B7 "transform" vocabulary: on a lethal defeat the
                    // projection rebinds to the authored definition at full
                    // health instead of leaving a corpse. Only resolvable
                    // targets transform — an unbound transform id falls back
                    // to the authored death path.
                    var transformId = state.resolveDefinition(mod.getRegistry())
                            .map(NpcDefinition::getAi)
                            .map(com.storynpcs.domain.npc.NpcAi::getDefeatTransformId)
                            .orElse(null);
                    if (transformId != null
                            && mod.getRegistry().getNpc(transformId).isPresent()) {
                        transformInto(transformId);
                        return;
                    }
                }
            }
        }
        super.die(source);
    }

    /**
     * B7 transform: rebind this projection to the new definition and restore
     * full health. The logical actor identity is kept — a transformed NPC is
     * still the same actor — but all authored projections re-apply. Health is
     * restored explicitly because disk-loaded entities never auto-heal on
     * re-application.
     */
    private void transformInto(NamespacedId definitionId) {
        bossBattle.forget();
        this.deathDropsResolved = false;
        this.threatManager.clearAll();
        this.setTarget(null);
        this.setDefinitionId(definitionId.asString());
        this.setHealth(this.getMaxHealth());
    }

    private void publishDefeatedEvent(StoryNpcs mod,
                                      com.storynpcs.domain.npc.NpcStats stats) {
        if (mod.getEventPublisher() == null) {
            return;
        }
        NamespacedId definitionId = state.resolveDefinition(mod.getRegistry())
                .map(NpcDefinition::getId).orElse(null);
        var defeat = stats.getDefeat();
        mod.getEventPublisher().publish(new com.storynpcs.api.event.NpcDefeatedEvent(
                definitionId, this.getUUID(),
                defeat != null ? defeat.getMode() : com.storynpcs.domain.npc.NpcStats.Defeat.Mode.DIE,
                stats.getRespawnTimeSeconds(), stats.getXpReward()));
    }

    /**
     * Authored drop contract (P3-4, VERIFIED_TARGET_SOURCE): on a real death
     * each occupied drop entry rolls independently against its authored
     * chance, winning stacks spawn as world items at the NPC's eye position
     * (40-tick pickup delay, small random scatter), and the authored
     * {@code minExp}..{@code maxExp} range rolls into experience orbs.
     * {@code AUTO_PICKUP} delivers to the killer player's inventory instead
     * (leftovers stay in the world; orbs spawn at the killer); {@code NOTHING}
     * suppresses the table entirely. HIDE/FLEE never reach this — they skip
     * {@code super.die}. Equipment itself never drops: its vanilla drop
     * chances are pinned to 0 in {@link #applyEquipmentProjection}.
     */
    @Override
    protected void tickDeath() {
        if (this.level().isClientSide() || this.isRemoved()
                || this.deathTime + 1 < CORPSE_TICKS) {
            super.tickDeath();
            return;
        }
        int respawnTicks = respawnTicksAfterDeath();
        if (respawnTicks <= 0) {
            super.tickDeath();
            return;
        }
        // The body leaves with the usual puff of smoke, and the NPC waits
        // hidden until its authored respawn time brings it back home.
        this.level().broadcastEntityEvent(this, (byte) 60);
        this.deathTime = 0;
        this.dead = false;
        this.deathDropsResolved = false;
        this.removeAllEffects();
        this.clearFire();
        enterHiddenDefeat(respawnTicks);
    }

    /** Vanilla corpse window before a dead body is removed. */
    private static final int CORPSE_TICKS = 20;

    /**
     * Ticks until a dead NPC returns, or 0 when death is final: the authored
     * respawn time is zero, a spawner replaces it, or its definition is gone.
     */
    private int respawnTicksAfterDeath() {
        var mod = StoryNpcsAccess.mod(this);
        if (mod == null || removalRequested || isSpawnerManaged()) {
            return 0;
        }
        return state.getStats(mod.getRegistry())
                .map(com.storynpcs.domain.npc.DefeatResolution::resolve)
                .map(com.storynpcs.domain.npc.DefeatResolution.Decision::respawnTicks)
                .orElse(0);
    }

    @Override
    protected void dropAllDeathLoot(net.minecraft.server.level.ServerLevel level,
                                    DamageSource source) {
        if (this.deathDropsResolved) {
            // A resolved corpse reloading mid-window never re-rolls.
            return;
        }
        this.deathDropsResolved = true;
        var mod = StoryNpcsAccess.mod(this);
        this.lootOwners = mod == null ? java.util.List.of() : mod.getKillCredit().lootOwners(this, source);
        try {
            super.dropAllDeathLoot(level, source);
            dropAuthoredLoot(level, source, mod);
        } finally {
            this.lootOwners = java.util.List.of();
            this.fightLog.clear();
        }
    }

    public com.storynpcs.ai.combat.FightLog getFightLog() {
        return fightLog;
    }

    /** With loot of their own, all of them also get the full experience. */
    @Override
    protected void dropExperience(net.minecraft.server.level.ServerLevel level,
                                  @org.jetbrains.annotations.Nullable net.minecraft.world.entity.Entity killer) {
        if (lootOwners.isEmpty()) {
            if (getLastHurtByPlayer() instanceof ServerPlayer hunter) {
                int all = this.xpReward;
                this.xpReward = experienceFor(all, hunter);
                super.dropExperience(level, killer);
                this.xpReward = all;
            } else {
                super.dropExperience(level, killer);
            }
            return;
        }
        if (wasExperienceConsumed() || !shouldDropExperience()
                || !level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.MOB_DROPS)) {
            return;
        }
        for (ServerPlayer owner : lootOwners) {
            int reward = net.neoforged.neoforge.event.EventHooks.getExperienceDrop(
                    this, owner, experienceFor(getExperienceReward(level, killer), owner));
            net.minecraft.world.entity.ExperienceOrb.award(level, owner.position(), reward);
        }
    }

    private void dropAuthoredLoot(net.minecraft.server.level.ServerLevel level, DamageSource source,
                                  StoryNpcs mod) {
        var inventory = mod != null
                ? state.resolveDefinition(mod.getRegistry())
                        .map(NpcDefinition::getInventory).orElse(null)
                : null;
        if (inventory == null
                || inventory.getLootMode() == com.storynpcs.domain.npc.NpcInventory.LootMode.NOTHING) {
            return;
        }
        if (!lootOwners.isEmpty()) {
            for (ServerPlayer owner : lootOwners) {
                dropOwnLoot(level, mod, inventory, owner);
            }
            return;
        }
        // Seeded off the world RNG — the roller itself stays headless and
        // fixed-seed fixtures exercise identical semantics in JUnit.
        var roll = com.storynpcs.domain.npc.NpcDropRoll.roll(inventory, leveling.level(),
                new java.util.Random(this.getRandom().nextLong()));
        // VERIFIED_TARGET_SOURCE: the target resolves tameable/pet kills to
        // the owner (NoppesUtilServer.GetDamageSourcee) — a wolf kill is the
        // owner's kill for AUTO_PICKUP delivery.
        net.minecraft.world.entity.Entity killer = source.getEntity();
        if (killer instanceof net.minecraft.world.entity.OwnableEntity ownable
                && ownable.getOwner() != null) {
            killer = ownable.getOwner();
        }
        boolean autoPickup = inventory.getLootMode()
                == com.storynpcs.domain.npc.NpcInventory.LootMode.AUTO_PICKUP
                && killer instanceof Player;

        java.util.List<com.storynpcs.domain.npc.NpcItemStack> dropped =
                new java.util.ArrayList<>(roll.drops().size());
        for (var rolled : roll.drops()) {
            var stack = resolveDropStack(rolled.item());
            if (stack == null || stack.isEmpty()) continue;
            // Counted before the item enters the world: other mods may merge or
            // collect it there at once, which empties this stack.
            int rolledCount = countOf(stack);
            if (autoPickup && killer instanceof Player player) {
                // Faithful port of the target's AUTO_PICKUP branch: the item
                // entity exists in the world with a short pickup delay, the
                // killer's inventory absorbs what it can (mutating the entity's
                // stack to the remainder), take() credits that entity so the
                // pickup packet/statistics fire, and a fully-absorbed entity
                // discards — leftovers stay in the world.
                var entity = new net.minecraft.world.entity.item.ItemEntity(
                        level, this.getX(), this.getY() - 0.3F + this.getEyeHeight(),
                        this.getZ(), stack);
                entity.setPickUpDelay(2);
                mod.getBossLog().mark(entity, this, rolled.item());
                level.addFreshEntity(entity);
                net.minecraft.world.item.Item pickedItem = stack.getItem();
                int before = stack.getCount();
                if (player instanceof ServerPlayer winner) com.storynpcs.item.Coins.absorb(winner, stack);
                if (!stack.isEmpty()) player.getInventory().add(stack);
                int absorbed = before - stack.getCount();
                if (absorbed > 0) {
                    player.take(entity, absorbed);
                    player.awardStat(net.minecraft.stats.Stats.ITEM_PICKED_UP.get(pickedItem), absorbed);
                    player.onItemPickup(entity);
                    if (player instanceof ServerPlayer winner) mod.getBossLog().pickedUp(winner, entity, absorbed);
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            net.minecraft.sounds.SoundEvents.ITEM_PICKUP,
                            net.minecraft.sounds.SoundSource.PLAYERS, 0.2F,
                            ((this.getRandom().nextFloat() - this.getRandom().nextFloat()) * 0.7F + 1.0F) * 2.0F);
                }
                if (stack.isEmpty()) {
                    entity.remove(net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
                }
                dropped.add(com.storynpcs.domain.npc.NpcItemStack.of(
                        rolled.item().itemId(), rolledCount, rolled.item().components()));
                continue;
            }
            spawnWorldDrop(stack, mod, rolled.item());
            dropped.add(com.storynpcs.domain.npc.NpcItemStack.of(
                    rolled.item().itemId(), rolledCount, rolled.item().components()));
        }
        int coins = coinsOf(roll);
        if (coins > 0) {
            dropped.add(droppedCoins(coins));
            if (autoPickup && killer instanceof ServerPlayer winner) com.storynpcs.item.Coins.give(winner, coins);
            else scatter(new net.minecraft.world.entity.item.ItemEntity(level, this.getX(),
                    this.getY() - 0.3F + this.getEyeHeight(), this.getZ(), com.storynpcs.item.Coins.stack(coins)));
        }
        int experience = experienceFor((int) Math.round(roll.experience() * leveling.experienceFactor()),
                com.storynpcs.runtime.party.KillCredit.playerBehind(source.getEntity()));
        int exp = experience;
        while (exp > 0) {
            int value = net.minecraft.world.entity.ExperienceOrb.getExperienceValue(exp);
            exp -= value;
            var orbPos = autoPickup ? killer : this;
            level.addFreshEntity(new net.minecraft.world.entity.ExperienceOrb(
                    level, orbPos.getX(), orbPos.getY(), orbPos.getZ(), value));
        }
        if (mod != null && mod.getEventPublisher() != null
                && (!dropped.isEmpty() || experience > 0)) {
            NamespacedId definitionId = state.resolveDefinition(mod.getRegistry())
                    .map(NpcDefinition::getId).orElse(null);
            mod.getEventPublisher().publish(new com.storynpcs.api.event.NpcLootDroppedEvent(
                    definitionId, this.getUUID(),
                    killer != null ? killer.getUUID() : null,
                    java.util.List.copyOf(dropped), experience));
        }
    }

    /** How many it was before the inventory or another mod took some of it. */
    private static int countOf(net.minecraft.world.item.ItemStack stack) {
        int coins = com.storynpcs.item.Coins.in(stack);
        return coins > 0 ? coins : Math.min(stack.getCount(), com.storynpcs.domain.npc.NpcItemStack.MAX_COUNT);
    }

    private int coinsOf(com.storynpcs.domain.npc.NpcDropRoll.Result roll) {
        return (int) Math.min(Math.round(roll.coins() * leveling.experienceFactor()),
                com.storynpcs.domain.common.ItemKind.MOST_COINS);
    }

    private static com.storynpcs.domain.npc.NpcItemStack droppedCoins(int amount) {
        return com.storynpcs.domain.npc.NpcItemStack.of(com.storynpcs.domain.common.ItemKind.COIN.itemId(), amount, "");
    }

    /** One roll that only this player can pick up. */
    private void dropOwnLoot(net.minecraft.server.level.ServerLevel level, StoryNpcs mod,
                             com.storynpcs.domain.npc.NpcInventory inventory, ServerPlayer owner) {
        var roll = com.storynpcs.domain.npc.NpcDropRoll.roll(inventory, leveling.level(),
                new java.util.Random(this.getRandom().nextLong()));
        boolean pickUp = owner.isAlive() && inventory.getLootMode()
                == com.storynpcs.domain.npc.NpcInventory.LootMode.AUTO_PICKUP;
        double walk = com.storynpcs.config.ServerSettings.LOOT_WALK_BLOCKS.get();
        boolean atFeet = pickUp || owner.isAlive()
                && owner.distanceToSqr(this) > walk * walk;
        var dropped = new java.util.ArrayList<com.storynpcs.domain.npc.NpcItemStack>();
        for (var rolled : roll.drops()) {
            var stack = resolveDropStack(rolled.item());
            if (stack == null || stack.isEmpty()) continue;
            dropped.add(com.storynpcs.domain.npc.NpcItemStack.of(rolled.item().itemId(), countOf(stack),
                    rolled.item().components()));
            if (atFeet) {
                var item = new OwnedLoot(level, owner.getX(), owner.getY() + 0.3, owner.getZ(), stack, owner.getUUID());
                item.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                item.setPickUpDelay(pickUp ? 0 : 10);
                mod.getBossLog().mark(item, this, rolled.item());
                level.addFreshEntity(item);
                if (pickUp) item.playerTouch(owner); // what does not fit stays there
            } else {
                var item = new OwnedLoot(level, this.getX(), this.getY() - 0.3F + this.getEyeHeight(), this.getZ(),
                        stack, owner.getUUID());
                mod.getBossLog().mark(item, this, rolled.item());
                scatter(item);
            }
        }
        int coins = coinsOf(roll);
        if (coins > 0) {
            dropped.add(droppedCoins(coins));
            if (pickUp) {
                com.storynpcs.item.Coins.give(owner, coins);
            } else {
                var from = atFeet ? owner : this;
                scatter(new OwnedLoot(level, from.getX(), from.getY() + (atFeet ? 0.3 : this.getEyeHeight() - 0.3),
                        from.getZ(), com.storynpcs.item.Coins.stack(coins), owner.getUUID()));
            }
        }
        int experience = experienceFor((int) Math.round(roll.experience() * leveling.experienceFactor()), owner);
        if (experience > 0) {
            net.minecraft.world.entity.ExperienceOrb.award(level, owner.position(), experience);
        }
        if (mod.getEventPublisher() != null && (!dropped.isEmpty() || experience > 0)) {
            mod.getEventPublisher().publish(new com.storynpcs.api.event.NpcLootDroppedEvent(
                    state.resolveDefinition(mod.getRegistry()).map(NpcDefinition::getId).orElse(null),
                    this.getUUID(), owner.getUUID(), java.util.List.copyOf(dropped), experience));
        }
    }

    /** Resolves an authored drop to a live {@code ItemStack}, or null when the item is unknown. */
    private net.minecraft.world.item.ItemStack resolveDropStack(
            com.storynpcs.domain.npc.NpcItemStack authored) {
        return com.storynpcs.domain.common.ItemKind.isCoins(authored.itemId().toString())
                ? com.storynpcs.item.Coins.stack(authored.count()) : resolveAuthoredStack(authored, "drop");
    }

    /** World-drop spawn — VERIFIED_TARGET_SOURCE geometry: eye-level, 40-tick delay, random scatter. */
    private void spawnWorldDrop(net.minecraft.world.item.ItemStack stack, StoryNpcs mod,
                                com.storynpcs.domain.npc.NpcItemStack drop) {
        var item = new net.minecraft.world.entity.item.ItemEntity(
                this.level(), this.getX(), this.getY() - 0.3F + this.getEyeHeight(), this.getZ(), stack);
        mod.getBossLog().mark(item, this, drop);
        scatter(item);
    }

    private void scatter(net.minecraft.world.entity.item.ItemEntity entity) {
        entity.setPickUpDelay(40);
        float spread = this.getRandom().nextFloat() * 0.5F;
        float angle = this.getRandom().nextFloat() * (float) Math.PI * 2.0F;
        entity.setDeltaMovement(
                -net.minecraft.util.Mth.sin(angle) * spread, 0.2F,
                net.minecraft.util.Mth.cos(angle) * spread);
        this.level().addFreshEntity(entity);
    }

    /**
     * /kill and Entity.kill() are removal intent, not damage — they discard a
     * defeat-resolved projection outright (a hidden statue or authored-FLEE
     * NPC would otherwise survive, still reporting "Killed" to the admin).
     * DIE-mode NPCs take the normal death path so corpse/drops resolve.
     */
    @Override
    public void kill(net.minecraft.server.level.ServerLevel level) {
        if (hiddenDefeatTicksLeft != 0) {
            this.discard();
            return;
        }
        var mod = StoryNpcsAccess.mod(this);
        boolean survives = !this.level().isClientSide() && mod != null && mod.getRegistry() != null
                && state.getStats(mod.getRegistry())
                        .map(stats -> !com.storynpcs.domain.npc.DefeatResolution.resolve(stats).performsDeath())
                        .orElse(false);
        if (survives) {
            this.discard();
            return;
        }
        this.removalRequested = true;
        super.kill(level);
    }

    /**
     * HIDE defeat: the projection becomes an invisible, invulnerable,
     * non-physical statue and reappears at its start position once the
     * authored respawn timer elapses. {@code ticks < 0} stays hidden until
     * removal (authored respawn time <= 0).
     */
    private void enterHiddenDefeat(int ticks) {
        bossBattle.forget();
        this.hiddenDefeatTicksLeft = ticks;
        this.setHealth(Math.min(1.0f, this.getMaxHealth()));
        this.threatManager.clearAll();
        this.setTarget(null);
        this.getNavigation().stop();
        // Clear transient pose/use state so the statue never reappears
        // mid-action (e.g. still sleeping or drawing a bow).
        this.setPose(net.minecraft.world.entity.Pose.STANDING);
        this.stopUsingItem();
        this.stopRiding();
        this.ejectPassengers();
        this.setInvisible(true);
        // Glowing outline renders on invisible entities — suppress it while
        // hidden and restore the authored flag on reappearance.
        this.setGlowingTag(false);
        // Custom nameplates render on invisible entities too — including the
        // crosshair-pick plate (shouldShowName checks hasCustomName). Clearing
        // the synced name suppresses it; reappear re-applies the authored one.
        this.setCustomNameVisible(false);
        this.setCustomName(null);
        this.wasInvulnerableBeforeHide = this.isInvulnerable();
        this.wasNoPhysicsBeforeHide = this.noPhysics;
        this.setInvulnerable(true);
        this.noPhysics = true;
        if (bossBar != null) {
            bossBar.removeAllPlayers();
            bossBar = null;
        }
    }

    /**
     * FLEE defeat: survive at the authored threshold, disengage, return home.
     * Bypass-invulnerability sources (void, /kill) teleport home directly —
     * pathfinding cannot resolve a position below the world floor, so
     * navigation would leave the NPC in an endless void-flee treadmill.
     */
    private void fleeDefeat(com.storynpcs.domain.npc.DefeatResolution.Decision decision,
                            net.minecraft.world.damagesource.DamageSource source) {
        bossBattle.forget();
        this.setHealth(Math.max(1.0f, this.getMaxHealth() * decision.healthAfterFraction()));
        this.threatManager.clearAll();
        this.setTarget(null);
        this.getNavigation().stop();
        if (decision.returnsHome()) {
            net.minecraft.core.BlockPos home = getStartPosition();
            this.fallDistance = 0.0F; // banked fall damage must not kill on arrival
            if (home == null || home.getY() < this.level().dimensionType().minY()) {
                // A lazy-snapshotted or corrupted home below the world floor
                // can never resolve — flee in place instead.
                return;
            }
            if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                this.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
            } else {
                this.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1.2);
            }
        }
    }

    /**
     * Ends the hidden window: teleport home, restore to full health, and
     * re-activate physics/visibility. Emits {@link com.storynpcs.api.event.NpcRespawnedEvent}.
     */
    private void reappearFromHiddenDefeat() {
        forgetFightPost();
        net.minecraft.core.BlockPos home = getStartPosition();
        // A home below the world floor (lazy snapshot, corrupt NBT) resolves
        // in place — never teleport into the void.
        if (home != null && home.getY() >= this.level().dimensionType().minY()) {
            this.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        }
        this.fallDistance = 0.0F;
        leveling.onReturn();
        this.setHealth(this.getMaxHealth());
        // Restore the *authored* visibility flag — an authored visibility=1
        // NPC must stay invisible after the hide/respawn cycle.
        boolean authoredInvisible = getDefinition()
                .map(d -> d.getDisplay() != null && d.getDisplay().getVisibility() == 1)
                .orElse(false);
        this.setInvisible(authoredInvisible);
        this.setInvulnerable(wasInvulnerableBeforeHide);
        this.noPhysics = wasNoPhysicsBeforeHide;
        // Re-apply the authored nameplate the same way applyDefinition does.
        var modForName = StoryNpcsAccess.mod(this);
        if (modForName != null) {
            state.getDisplayName(modForName.getRegistry()).ifPresent(name -> {
                this.setCustomName(net.minecraft.network.chat.Component.literal(name));
                this.setCustomNameVisible(true);
            });
        }
        // Nothing seeded during the frozen window may survive reappearance —
        // event-bus threat writes (witness scans, shout alerts) are suppressed
        // while hidden, and this clears any path that slipped through.
        this.threatManager.clearAll();
        this.setTarget(null);
        getDefinition().map(d -> d.getAi())
                .ifPresent(ai -> applyAnimationStance(ai.getAnimationStance()));
        var mod = StoryNpcsAccess.mod(this);
        if (mod != null && mod.getEventPublisher() != null) {
            NamespacedId definitionId = state.resolveDefinition(mod.getRegistry())
                    .map(NpcDefinition::getId).orElse(null);
            mod.getEventPublisher().publish(new com.storynpcs.api.event.NpcRespawnedEvent(
                    definitionId, this.getUUID()));
        }
    }

    /**
     * A HIDE-resolved statue is not a valid hostile target and must not
     * change dimensions (a portal transfer mid-countdown would restore it at
     * start coordinates in the wrong dimension).
     */
    /**
     * Hidden-defeat invisibility is posture, not effect-derived. Vanilla
     * recomputes the flag from {@code activeEffects} whenever
     * {@code effectsDirty} fires — any effect add/update/remove on a statue
     * clears it, resurfacing the NPC mid-countdown. Re-pin it here.
     */
    @Override
    protected void updateInvisibilityStatus() {
        if (isHiddenDefeat()) {
            this.setInvisible(true);
            return;
        }
        super.updateInvisibilityStatus();
    }

    // ---- availability: which players this NPC is there for ----

    /** Whether the authored availability conditions hold for this player (checked once a second). */
    public boolean isAvailableTo(ServerPlayer player) {
        var availability = getDefinition().map(NpcDefinition::getAvailability).orElse(null);
        if (availability == null || availability.getConditions().isEmpty()) return true;
        return availableTo.computeIfAbsent(player.getUUID(), id -> checkAvailability(player));
    }

    private boolean checkAvailability(ServerPlayer player) {
        var mod = StoryNpcsAccess.mod(this);
        return mod == null || mod.getApplicationService() == null
                || mod.getApplicationService().isNpcAvailableTo(player.getUUID(), getDefinition().orElse(null));
    }

    /**
     * True when this player must not notice the NPC at all. An operator with a
     * creator tool in hand still sees it, or nobody could edit it again.
     */
    public boolean isHiddenFrom(ServerPlayer player) {
        return (isEscortedBy(player) || !isAvailableTo(player) && !ownedBy(player)
                && getDefinition().map(d -> d.getAvailability().getOtherwise()
                        == com.storynpcs.domain.npc.NpcAvailability.Otherwise.HIDE).orElse(false))
                && !(Right.NPCS.has(player)
                        && (com.storynpcs.item.CreatorToolItem.isCreatorTool(player.getMainHandItem().getItem())
                        || com.storynpcs.item.CreatorToolItem.isCreatorTool(player.getOffhandItem().getItem())));
    }

    /** Whether a copy of it walks with this player, who would see it twice. */
    private boolean isEscortedBy(ServerPlayer player) {
        var mod = questPart != null ? null : StoryNpcsAccess.mod(this);
        return mod != null && mod.getQuestWorldTracker().encounters().hides(this, player);
    }

    /** A hired companion never vanishes from the player who pays for it. */
    private boolean ownedBy(ServerPlayer player) {
        return followerRole != null && followerRole.isOwnedBy(player.getUUID());
    }

    /** The game asks this before it shows an entity to a player. */
    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return super.broadcastToPlayer(player) && !isHiddenFrom(player);
    }

    // ---- places that look different: an NPC of one look lives among the blocks of that look ----

    private com.storynpcs.runtime.site.SiteView siteView;
    private NpcDefinition siteViewOf;
    private long siteViewRevision = -1;

    @Override
    public com.storynpcs.runtime.site.SiteView storynpcs$siteView() {
        if (this.level().isClientSide()) return null;
        var mod = StoryNpcsAccess.mod(this);
        if (mod == null || !mod.getSites().inUse()) return null;
        NpcDefinition definition = getDefinition().orElse(null);
        if (definition == null) return null;
        if (definition != siteViewOf || mod.getSites().revision() != siteViewRevision) {
            siteView = mod.getSites().viewOf(this, definition);
            siteViewOf = definition;
            siteViewRevision = mod.getSites().revision();
        }
        return siteView;
    }

    /** NPCs of the world itself still see a player who stands where only that player sees no wall. */
    @Override
    public boolean hasLineOfSight(net.minecraft.world.entity.Entity target) {
        if (super.hasLineOfSight(target)) return true;
        return storynpcs$siteView() == null && com.storynpcs.runtime.site.SiteSight.of(target) != null
                && target instanceof ServerPlayer player && player.level() == this.level() && player.hasLineOfSight(this);
    }

    /**
     * Re-checks the conditions and shows or hides the NPC where that changed.
     * The game itself only re-checks when the player or the NPC moves.
     */
    public void refreshAvailability() {
        boolean conditional = getDefinition().map(NpcDefinition::getAvailability)
                .map(a -> !a.getConditions().isEmpty()).orElse(false);
        if (!conditional && !wasConditional) return;
        wasConditional = conditional;
        availableTo.clear();
        refreshViewers();
    }

    /** Decides again which players see it. The game does that only when somebody moves. */
    public void refreshViewers() {
        if (!(this.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        var tracked = level.getChunkSource().chunkMap.entityMap.get(this.getId());
        if (tracked == null) return;
        for (ServerPlayer player : level.players()) {
            tracked.updatePlayer(player);
        }
    }

    private boolean wasConditional;

    // ---- voice ----

    private Optional<net.minecraft.sounds.SoundEvent> authoredSound(com.storynpcs.domain.npc.NpcVoice.Cue cue) {
        return getDefinition().map(NpcDefinition::getVoice).flatMap(voice -> voice.soundFor(cue))
                .map(net.minecraft.resources.Identifier::tryParse)
                .map(net.minecraft.sounds.SoundEvent::createVariableRangeEvent)
                .or(() -> mobSound(cue));
    }

    /** An NPC that looks like a cow is also hurt like one, unless its author chose a sound. */
    private Optional<net.minecraft.sounds.SoundEvent> mobSound(com.storynpcs.domain.npc.NpcVoice.Cue cue) {
        String name = switch (cue) {
            case HURT -> "hurt";
            case DEATH -> "death";
            case STEP -> "step";
            default -> null;
        };
        if (name == null) return Optional.empty();
        return getDefinition().map(NpcDefinition::getDisplay)
                .map(display -> net.minecraft.resources.Identifier.tryParse(display.mobId()))
                .map(mob -> mob.withPath("entity." + mob.getPath() + "." + name))
                .flatMap(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT::getOptional);
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getAmbientSound() {
        return isHiddenDefeat() ? null
                : authoredSound(com.storynpcs.domain.npc.NpcVoice.Cue.IDLE).orElse(super.getAmbientSound());
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) {
        return authoredSound(com.storynpcs.domain.npc.NpcVoice.Cue.HURT).orElse(super.getHurtSound(source));
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return authoredSound(com.storynpcs.domain.npc.NpcVoice.Cue.DEATH).orElse(super.getDeathSound());
    }

    @Override
    protected void playStepSound(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        var step = authoredSound(com.storynpcs.domain.npc.NpcVoice.Cue.STEP);
        if (step.isPresent()) this.playSound(step.get(), 0.15F, 1.0F);
        else super.playStepSound(pos, state);
    }

    @Override
    public float getVoicePitch() {
        return super.getVoicePitch() * getDefinition().map(NpcDefinition::getVoice)
                .map(com.storynpcs.domain.npc.NpcVoice::getPitch).orElse(1.0F);
    }

    @Override
    public boolean doHurtTarget(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.Entity target) {
        authoredSound(com.storynpcs.domain.npc.NpcVoice.Cue.ATTACK)
                .ifPresent(sound -> this.playSound(sound, getSoundVolume(), getVoicePitch()));
        return super.doHurtTarget(level, target);
    }

    @Override
    public boolean killedEntity(net.minecraft.server.level.ServerLevel level, LivingEntity victim,
                                DamageSource source) {
        speaker.say(com.storynpcs.domain.npc.NpcVoice.Moment.KILL, victim);
        return super.killedEntity(level, victim, source);
    }

    public boolean isHiddenDefeat() {
        return hiddenDefeatTicksLeft != 0;
    }

    /**
     * A hidden-defeat statue must not dimension-transfer mid-countdown — the
     * restored entity would reappear at start coordinates in the wrong
     * dimension.
     */
    @Override
    public boolean canTeleport(net.minecraft.world.level.Level oldLevel,
                               net.minecraft.world.level.Level newLevel) {
        return hiddenDefeatTicksLeft == 0 && super.canTeleport(oldLevel, newLevel);
    }

    public FollowerRole getFollowerRole() {
        return followerRole;
    }

    public void setFollowerRole(FollowerRole followerRole) {
        this.followerRole = followerRole;
    }

    /**
     * Read-only views for the player-facing companion panel (#150). The panel
     * renders these verbatim; mutations stay on the canonical service paths.
     */
    public com.storynpcs.domain.companion.CompanionProfile getCompanionProfile() {
        return companionProfile;
    }

    public boolean isCompanionPaused() {
        return companionPaused;
    }

    /** Ticks this companion has been hired, or {@code 0} when never hired. */
    public long companionAgeTicks() {
        return companionHiredTick < 0
                ? 0 : Math.max(0, this.level().getGameTime() - companionHiredTick);
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        // A hidden-defeat statue is not interactable — FAIL (not PASS) so the
        // item-use fallback (name tags, leads) cannot reach it either. This
        // check precedes the hand filter so off-hand items are blocked too.
        if (hiddenDefeatTicksLeft != 0) {
            return InteractionResult.FAIL;
        }

        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }

        // Prevent interacting while dead, spectating, or through solid obstacles without line of sight (VULN-12).
        // Runs before the creator-tool fall-through so tools can't bypass walls either.
        if (!player.isAlive() || player.isSpectator() || !this.hasLineOfSight(player)) {
            return InteractionResult.FAIL;
        }

        // Creator tools inspect/mutate rather than interact — PASS so the
        // fall-through to Item#interactLivingEntity reaches them (#148, #195,
        // #197). Without this, every SUCCESS path below would consume the
        // interact first and no tool could ever fire on a StoryNPC — the wand
        // editor, dialogue-wand graph editor, cloner, pather, mounter,
        // teleporter, remover, soulstone, and NBT book would all be dead on
        // any NPC, dialogued or not. The check precedes the client-side
        // SUCCESS so tools pass through on both sides.
        if (com.storynpcs.item.CreatorToolItem.isCreatorTool(player.getItemInHand(hand).getItem())) {
            return InteractionResult.PASS;
        }

        if (this.level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (player instanceof ServerPlayer serverPlayer) {
            if (!isAvailableTo(serverPlayer) && !ownedBy(serverPlayer)) {
                if (isHiddenFrom(serverPlayer)) return InteractionResult.FAIL;
                String refusal = getDefinition().map(d -> d.getAvailability().getRefusal()).orElse("");
                if (refusal.isEmpty()) {
                    serverPlayer.sendSystemMessage(Component.translatableEscape(
                            "message.storynpcs.npc_not_available", this.getName().getString()), true);
                } else {
                    speaker.tell(serverPlayer, refusal.replace("@player", serverPlayer.getName().getString())
                            .replace("@npc", this.getName().getString()));
                }
                return InteractionResult.SUCCESS;
            }
            var mod = StoryNpcsAccess.mod(this);
            if (routine.refusesTalk(serverPlayer)) return InteractionResult.SUCCESS;
            attendGoal.attendTo(serverPlayer);
            com.storynpcs.runtime.transport.TransportStations.foundBy(serverPlayer, this);
            // P9-2: interact hook — budgeted, before the dialogue/follower flow.
            boolean scripted = dispatchScriptHook(com.storynpcs.script.ScriptHook.INTERACT, serverPlayer);

            // Shift-right-click to cycle follower states if player is owner
            if (followerRole != null && followerRole.isOwnedBy(serverPlayer.getUUID()) && serverPlayer.isShiftKeyDown()) {
                FollowerRole.State nextState = switch (followerRole.getState()) {
                    case FOLLOWING -> FollowerRole.State.STAYING;
                    case STAYING -> FollowerRole.State.GUARDING;
                    case GUARDING -> FollowerRole.State.FOLLOWING;
                };

                if (mod != null) {
                    NamespacedId npcId = null;
                    try {
                        npcId = NamespacedId.of(getDefinitionId());
                    } catch (Exception ignored) {}
                    if (npcId != null) {
                        mod.getApplicationService().mutateFollowerState(
                                com.storynpcs.service.FollowerStateMutationRequest.setState(
                                        "player", serverPlayer.getUUID(), serverPlayer.getUUID(),
                                        npcId, nextState, java.util.UUID.randomUUID()),
                                followerRole);
                    } else {
                        followerRole.setState(nextState);
                    }
                } else {
                    followerRole.setState(nextState);
                }

                serverPlayer.sendSystemMessage(orderMessage(nextState), true);
                return InteractionResult.SUCCESS;
            }

            if (mod != null) {
                var closed = mod.getWorldEvents().closing(this);
                if (closed.isPresent()) {
                    serverPlayer.sendSystemMessage(com.storynpcs.runtime.PlayerText.of(
                            "message.storynpcs.event.closed", this.getName().getString(), closed.get().getName()), true);
                    return InteractionResult.SUCCESS;
                }
                // Before the dialogue opens, so it can react to a finished quest.
                mod.getQuestWorldTracker().onNpcInteract(serverPlayer, this);
                var viewOpt = state.interact(serverPlayer.getUUID(), mod.getApplicationService(), mod.getRegistry(),
                        this.getUUID(), this.level().dimension().identifier().toString(), this.getX(), this.getY(), this.getZ());
                if (viewOpt.isPresent()) {
                    // P9-2: dialogue opening on a scripted actor is a DIALOG
                    // hook dispatch — the bound script observes the event
                    // through the budgeted scheduler.
                    dispatchScriptHook(com.storynpcs.script.ScriptHook.DIALOG);
                    StoryNpcsNetwork.sendOpenDialogue(serverPlayer, viewOpt.get());
                    return InteractionResult.SUCCESS;
                } else if (!serverPlayer.isShiftKeyDown()) {
                    // No dialogue — surface configured roles instead of "nothing to say"
                    boolean spoke = speaker.say(com.storynpcs.domain.npc.NpcVoice.Moment.INTERACT, serverPlayer);
                    if (com.storynpcs.runtime.interaction.NpcRoleOpener.open(serverPlayer, this,
                            com.storynpcs.domain.role.NpcRoleKind.AUTO)) {
                        return InteractionResult.SUCCESS;
                    }
                    // A script that answers clicks has done so, or decided to stay silent.
                    if (spoke || scripted) {
                        return InteractionResult.SUCCESS;
                    }
                    if (Right.NPCS.has(serverPlayer)) {
                        serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.npc_has_no_dialogue_configured_or",
                    this.getName().getString(), getDefinitionId()));
                    } else {
                        serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.has_nothing_to_say", this.getName().getString()), true);
                    }
                    return InteractionResult.SUCCESS;
                }
            }
        }

        return super.mobInteract(player, hand);
    }

    /** One line telling the owner what the companion was ordered to do. */
    public Component orderMessage(FollowerRole.State order) {
        return Component.translatable("message.storynpcs.companion."
                + order.name().toLowerCase(java.util.Locale.ROOT), getName());
    }

    /** ITEM_GIVER job: hands the player what is due to them. */
    public void giveJobItemTo(ServerPlayer player, NpcDefinition def) {
        com.storynpcs.runtime.job.GiverWork.give(this, player, def, itemGiverCooldowns);
    }

    /** Postman role: hands over pending quest mail within the authored range. */
    public void deliverMailTo(ServerPlayer player, NpcDefinition def, StoryNpcs mod) {
        double range = def.getPostman().getDeliveryRangeBlocks();
        if (player.distanceToSqr(this) > range * range) {
            return;
        }
        var mail = mod != null && mod.getApplicationService() != null
                ? mod.getApplicationService().deliverQuestMail(
                        player.getUUID(), def.getPostman().getMailboxCapacity())
                : java.util.Optional.<com.storynpcs.service.StoryNpcsApplicationService
                        .MailDeliverySummary>empty();
        if (mail.isEmpty()) {
            player.sendSystemMessage(Component.translatable(
                    "message.storynpcs.postman.none", getName()), true);
            return;
        }
        com.storynpcs.runtime.NpcGestures.deliver(this, player);
        var summary = mail.get();
        player.sendSystemMessage(Component.translatable(
                "message.storynpcs.postman.delivers", getName(), summary.mailsClaimed()));
        com.storynpcs.runtime.quest.KeptItems.show(player, summary);
    }

    /**
     * P9-2: dispatch a script hook for the bound CONVERSATION/PUPPET script
     * through the budgeted scheduler. The script body emotes the script id —
     * failures count toward the scheduler's consecutive-failure quarantine.
     */
    public void dispatchScriptHook(com.storynpcs.script.ScriptHook hook) {
        var mod = com.storynpcs.StoryNpcsAccess.mod(this);
        var scheduler = mod != null ? mod.getScriptScheduler() : null;
        if (scheduler == null || conversationScriptId == null || this.level().isClientSide()) {
            return;
        }
        scheduler.dispatch(conversationScriptId, hook, this::runConversationScriptBody);
    }

    /** Built-in script body for conversation/puppet jobs: a bounded emote line. */
    private void runConversationScriptBody() {
        if (!(this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            return;
        }
        String line = getName().getString() + " performs "
                + (jobInstance != null && jobInstance.getConfig().getScriptId() != null
                ? jobInstance.getConfig().getScriptId().getPath() : "a conversation");
        for (var p : serverLevel.getEntitiesOfClass(net.minecraft.server.level.ServerPlayer.class,
                this.getBoundingBox().inflate(16.0))) {
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("§7" + line), true);
        }
    }

    /** CHUNK_LOADER job bookkeeping — forced chunks must never outlive the actor. */
    public java.util.Set<net.minecraft.world.level.ChunkPos> jobForcedChunks() {
        return jobForcedChunks;
    }

    /** @return true the first time after the NPC was loaded */
    public boolean startsHoldingChunks() {
        boolean first = !chunkHoldStarted;
        chunkHoldStarted = true;
        return first;
    }

    /** @return true once, when the chunks it keeps loaded are still in the list of /forceload */
    public boolean takeSharedChunkHold() {
        boolean shared = sharedChunkHold;
        sharedChunkHold = false;
        return shared;
    }

    /**
     * P6-4 job lifecycle event: publishes the observed {@link
     * com.storynpcs.domain.job.JobInstance.State} transition (null previous =
     * bind). The contract is the instance lifecycle, not config identity — a
     * re-applied definition produces a STOPPED + RUNNING pair. No-ops
     * client-side or when the observed state did not actually change.
     */
    private void publishJobTransition(com.storynpcs.domain.job.JobInstance job,
                                      com.storynpcs.domain.job.JobInstance.State previous) {
        if (job == null || previous == job.getState() || this.level().isClientSide()) {
            return;
        }
        var mod = StoryNpcsAccess.mod(this);
        if (mod == null || mod.getEventPublisher() == null) {
            return;
        }
        var definitionId = state.resolveDefinition(mod.getRegistry())
                .map(NpcDefinition::getId).orElse(null);
        mod.getEventPublisher().publish(new com.storynpcs.api.event.NpcJobLifecycleEvent(
                definitionId, this.getUUID(), job.getConfig().getType(),
                previous, job.getState()));
    }

    private void releaseJobForcedChunks() {
        if (jobForcedChunks.isEmpty()
                || !(this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            jobForcedChunks.clear();
            return;
        }
        for (var pos : jobForcedChunks) {
            com.storynpcs.runtime.job.ChunkTickets.letGo(this, serverLevel, pos);
        }
        jobForcedChunks.clear();
    }

    @Override
    public boolean isInvulnerableTo(net.minecraft.server.level.ServerLevel serverLevel, DamageSource source) {
        if (super.isInvulnerableTo(serverLevel, source)) {
            return true;
        }
        if (questPart != null && source.getEntity() instanceof Player) {
            return true;
        }
        if (source.getEntity() instanceof Player player && player.isCreative()) {
            return false;
        }
        // VULN-52: OUT_OF_WORLD (void) must NEVER grant invulnerability; otherwise a PASSIVE NPC
        // falling into the void runs the hurt tick forever, causing a CPU-saturating loop.
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        var defOpt = getDefinition();
        // Unloaded / missing definition must NOT default to invulnerable ghost entity (VULN-15)
        if (defOpt.isEmpty()) {
            return false;
        }
        // P3-2: authored immunity toggles — per-source vetoes that apply
        // regardless of stance. "Sunlight" maps to DRY_OUT — the vanilla
        // sun-exposure damage source; daylight fire is covered by fire.
        var authoredImmunities = defOpt.get().getStats() != null
                ? defOpt.get().getStats().getImmunities() : null;
        if (authoredImmunities != null) {
            if (authoredImmunities.isFall()
                    && source.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) {
                return true;
            }
            if (authoredImmunities.isFire()
                    && source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) {
                return true;
            }
            if (authoredImmunities.isDrowning()
                    && source.is(net.minecraft.tags.DamageTypeTags.IS_DROWNING)) {
                return true;
            }
            if (authoredImmunities.isSunlight()
                    && source.is(net.minecraft.world.damagesource.DamageTypes.DRY_OUT)) {
                return true;
            }
            if (authoredImmunities.isPotion()
                    && (source.is(net.minecraft.world.damagesource.DamageTypes.MAGIC)
                    || source.is(net.minecraft.world.damagesource.DamageTypes.INDIRECT_MAGIC))) {
                return true;
            }
        }
        var mod = StoryNpcsAccess.mod(this);
        // VULN-55: read effective stance from per-entity override first
        TacticalStance stance = (mod != null)
                ? state.getEffectiveTacticalStance(mod.getRegistry())
                : (defOpt.get().getAi() != null ? defOpt.get().getAi().getTacticalStance() : null);
        if (questPart != null || stance != null && stance != TacticalStance.PASSIVE) {
            return false; // non-PASSIVE stance NPCs take normal damage
        }
        return true; // PASSIVE stance is invulnerable to non-bypassing damage
    }

    @Override
    public boolean canBeLeashed() {
        // VULN-50: Prevent any player from leashing StoryNPCs — all leash requests are rejected
        return false;
    }

    /** A sweeping sword pushes before it hurts. */
    @Override
    public void knockback(double strength, double x, double z) {
        if (this.level().isClientSide() || this.level().players().stream().noneMatch(player ->
                player.distanceToSqr(this) < 16 * 16
                        && com.storynpcs.ai.combat.WitnessProtectionManager.isSparedBySweep(this, player))) {
            super.knockback(strength, x, z);
        }
    }

    @Override
    public boolean hurtServer(net.minecraft.server.level.ServerLevel serverLevel, DamageSource source, float amount) {
        if (isInvulnerableTo(serverLevel, source) || source.getDirectEntity() instanceof Player player
                && com.storynpcs.ai.combat.WitnessProtectionManager.isSparedBySweep(this, player)) {
            return false;
        }
        // P9-2: damaged hook — budgeted; runs before threat/ability outcomes so
        // a scripted reaction observes the pre-mitigation hit.
        if (!this.level().isClientSide()) {
            rememberFightPost(); // the hit may throw it back, also when it does not fight about it
            dispatchScriptHook(com.storynpcs.script.ScriptHook.DAMAGED,
                    source.getEntity() instanceof ServerPlayer sp ? sp : null);
        }
        // A hidden statue absorbs hits but never provokes — no threat writes.
        if (!this.level().isClientSide() && hiddenDefeatTicksLeft == 0
                && source.getEntity() instanceof LivingEntity attacker) {
            // Prevent self-targeting loop (VULN-19)
            if (attacker != this && !attacker.getUUID().equals(this.getUUID())) {
                boolean sameFaction = false;
                var mod = StoryNpcsAccess.mod(this);
                if (attacker instanceof StoryNpcEntity otherNpc && mod != null) {
                    var myFaction = this.getState().getFactionId(mod.getRegistry());
                    var otherFaction = otherNpc.getState().getFactionId(mod.getRegistry());
                    if (myFaction.isPresent() && otherFaction.isPresent() && myFaction.get().equals(otherFaction.get())) {
                        sameFaction = true; // Friendly fire between same faction NPCs
                    }
                }
                // Only evaluate non-player hits here; player hits are evaluated with tolerance by WitnessProtectionManager (VULN-17)
                if (!sameFaction && !(attacker instanceof ServerPlayer)) {
                    this.threatManager.evaluateHit(attacker.getUUID(), this.level().getGameTime(), 0, 60);
                }

                // #147: DAMAGED-triggered abilities — BLOCK scales the hit,
                // pull/push/snare/teleport react to the attacker. Skip when
                // vanilla i-frames would reject the hit outright so cooldowns
                // are not burned on zero-damage invocations. The gate must
                // compare the resistance-scaled amount — the same value
                // super.hurt() will compare against lastHurt — or amplified
                // hits would deal differential damage without firing.
                float scaledAmount = scaleByAuthoredResistances(source, amount);
                if (this.invulnerableTime > INVULNERABLE_DURATION / 2.0F
                        && scaledAmount <= this.lastHurt) {
                    return super.hurtServer(serverLevel, source, scaledAmount);
                }
                var abilityOutcomes = this.abilityController.onDamaged(
                        getDefinition().map(NpcDefinition::getAbilities).orElse(java.util.List.of()),
                        abilityEventInput(attacker, amount, this.level().getGameTime()));
                float damageMultiplier = 1.0F;
                for (var outcome : abilityOutcomes) {
                    if (outcome.kind() == com.storynpcs.ai.combat.NpcAbilityController.OutcomeKind.DAMAGE_MULTIPLIER) {
                        damageMultiplier *= (float) outcome.amount();
                    }
                }
                applyAbilityOutcomes(abilityOutcomes, attacker);
                return super.hurtServer(serverLevel, source, scaleByAuthoredResistances(source, amount * damageMultiplier));
            }
        }
        return super.hurtServer(serverLevel, source, scaleByAuthoredResistances(source, amount));
    }

    /**
     * Authored damage-resistance channels (P3-2, ADR-007): incoming damage is
     * scaled by the target-faithful {@code 2.0 - resistance} — {@code 0.0}
     * resistance is vulnerability (double damage), {@code 1.0} normal, and
     * {@code 2.0} immunity. Persisted out-of-range values pass through
     * unclamped (target NBT-read quirk): a value above {@code 2.0} produces a
     * negative scale and can heal on hit, matching the target. Scaling happens
     * after threat evaluation: a fully resisted hit still provokes.
     */
    private float scaleByAuthoredResistances(DamageSource source, float amount) {
        if (amount <= 0) {
            return amount;
        }
        var stats = getDefinition().map(d -> d.getStats()).orElse(null);
        var resistances = stats != null ? stats.getResistances() : null;
        if (resistances == null) {
            return amount;
        }
        double multiplier = resistances.damageScaleFor(
                source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE),
                source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION),
                source.getDirectEntity() instanceof LivingEntity);
        return (float) (amount * multiplier);
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effectInstance) {
        // P3-2: authored potion immunity rejects harmful effects entirely —
        // complementing the magic-damage veto in isInvulnerableTo.
        var stats = getDefinition().map(d -> d.getStats()).orElse(null);
        var immunities = stats != null ? stats.getImmunities() : null;
        if (immunities != null && immunities.isPotion()
                && effectInstance.getEffect().value().getCategory()
                        == net.minecraft.world.effect.MobEffectCategory.HARMFUL) {
            return false;
        }
        return super.canBeAffected(effectInstance);
    }

    @Override
    public void makeStuckInBlock(net.minecraft.world.level.block.state.BlockState state,
                                 net.minecraft.world.phys.Vec3 multiplier) {
        // P3-2: authored cobweb immunity — web blocks never impose the
        // slowdown multiplier; other makeStuckInBlock blocks behave normally.
        var stats = getDefinition().map(d -> d.getStats()).orElse(null);
        var immunities = stats != null ? stats.getImmunities() : null;
        if (immunities != null && immunities.isCobweb()
                && state.is(net.minecraft.world.level.block.Blocks.COBWEB)) {
            return;
        }
        super.makeStuckInBlock(state, multiplier);
    }

    /** Unlike {@link #remove}, this is called when only the chunk unloads as well. */
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!this.level().isClientSide()) {
            bossBattle.leave();
            spellcasting.stop();
        }
        if (bossBar == null) return;
        bossBar.removeAllPlayers();
        bossBar = null;
    }

    @Override
    public void remove(RemovalReason reason) {
        // Path goals never outlive the entity: cancel navigation before the
        // lifecycle transition so no off-tick path mutation can leak past unload.
        this.getNavigation().stop();
        this.threatManager.clearAll();
        StoryNpcs mod = StoryNpcsAccess.mod(this);
        if (!this.level().isClientSide()) {
            if (mod != null && conversationScriptId != null) {
                mod.getScriptScheduler().unregister(conversationScriptId);
                conversationScriptId = null;
            }
            // P6-4: jobs stop on actor unload/removal — policy decides pause vs stop.
            if (jobInstance != null) {
                if (reason.shouldDestroy()) {
                    com.storynpcs.runtime.job.SummonerWork.dismissWhenDone(this, jobInstance);
                }
                var preUnload = jobInstance.getState();
                jobInstance.onActorUnload();
                publishJobTransition(jobInstance, preUnload);
            }
            closeWorker();
            routine.leave(reason.shouldDestroy());
            releaseJobForcedChunks();
            // P4-2: drop any squad target claim so the slot is reclaimable.
            if (mod != null) {
                mod.releaseSquadAssignment(this.getUUID());
            }
        }
        net.minecraft.server.MinecraftServer server = this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel
                ? serverLevel.getServer()
                : null;
        String actorIdValue = getActorId();
        if (!this.level().isClientSide() && mod != null && mod.getActorLifecycleService(server) != null
                && actorIdValue != null && !actorIdValue.isBlank()) {
            try {
                NamespacedId actorId = NamespacedId.of(actorIdValue);
                if (reason == RemovalReason.UNLOADED_TO_CHUNK) {
                    mod.getActorLifecycleService(server).unloadProjection(actorId, this.getUUID());
                } else {
                    mod.getActorLifecycleService(server).despawnProjection(actorId, this.getUUID());
                }
            } catch (RuntimeException e) {
                StoryNpcs.LOGGER.warn("Could not detach StoryNPC actor from projection {}: {}", this.getUUID(), e.getMessage());
            }
        }
        super.remove(reason);
        if (followerRole != null && followerRole.getOwnerUuid() != null) {
            if (mod != null) {
                mod.getFollowerGroup(server).unregister(followerRole.getOwnerUuid(), this.getUUID());
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean(OWN_CHUNK_TICKETS, true);
        CompoundTag compound = new CompoundTag();
        compound.putBoolean(OUTLINE_FIXED, true);
        // ADR-007 ModRev-equivalent: the persisted data revision lets future
        // format changes distinguish pre-change saves during migration.
        EntityDataRevision.write(compound);
        oldBuilding.save(compound);
        leveling.save(compound);
        compound.putString("StoryNpcDefinitionId", getDefinitionId());
        // Never persist a blank actor ID — an entity loaded before the actor
        // runtime existed would otherwise carry StoryNpcActorId:"" forever,
        // permanently skipping legacy reconciliation on every later load.
        if (getActorId() != null && !getActorId().isBlank()) {
            compound.putString("StoryNpcActorId", getActorId());
        }
        if (startPosition != null) {
            compound.putInt("StartX", startPosition.getX());
            compound.putInt("StartY", startPosition.getY());
            compound.putInt("StartZ", startPosition.getZ());
        }
        if (followerRole != null) {
            CompoundTag followerTag = new CompoundTag();
            if (followerRole.getOwnerUuid() != null) {
                SavedTags.putUuid(followerTag, "Owner", followerRole.getOwnerUuid());
            }
            followerTag.putString("State", followerRole.getState().name());
            followerTag.putString("Formation", followerRole.getFormation().name());
            followerTag.putInt("Slot", followerRole.getFormationSlot());
            followerTag.putDouble("Spacing", followerRole.getFormationSpacing());
            followerTag.putInt("DaysHired", followerRole.getDaysHired());
            followerTag.putInt("DailyRate", followerRole.getDailyRate());
            if (holdPost != null) {
                followerTag.putLong("HoldPost", holdPost.asLong());
            }
            compound.put("Follower", followerTag);
        }
        if (companionHiredTick >= 0 || companionWageLedger.getLastChargedPeriod() >= 0) {
            CompoundTag companionTag = new CompoundTag();
            companionTag.putLong("HiredTick", companionHiredTick);
            companionTag.putLong("LastChargedWagePeriod", companionWageLedger.getLastChargedPeriod());
            companionTag.putBoolean("Paused", companionPaused);
            compound.put("Companion", companionTag);
        }
        if (hiddenDefeatTicksLeft != 0) {
            compound.putInt("HiddenDefeatTicksLeft", hiddenDefeatTicksLeft);
            compound.putBoolean("HiddenDefeatWasInvulnerable", wasInvulnerableBeforeHide);
            compound.putBoolean("HiddenDefeatWasNoPhysics", wasNoPhysicsBeforeHide);
        }
        if (state.getPart() != null) {
            compound.putString("StoryNpcPart", state.getPart().toJson());
        }
        if (deathDropsResolved) {
            compound.putBoolean("StoryNpcDeathResolved", true);
        }
        output.store(compound);
    }

    @Override
    protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput input) {
        super.readAdditionalSaveData(input);
        CompoundTag compound = SavedTags.read(input);
            if (!compound.getBooleanOr(OUTLINE_FIXED, false)) {
                // Up to 0.11 every NPC was saved with the glowing outline on.
                this.setGlowingTag(false);
            }
        loadingSavedData = true;
        loadedFromDisk = true;
        // Establish durable logical identity before definition binding. This prevents
        // a replacement projection from first registering a UUID-derived orphan actor.
        try {
            this.loadedDataRevision = EntityDataRevision.read(compound);
            // Somebody made by /summon was never saved at all.
            this.sharedChunkHold = loadedDataRevision != EntityDataRevision.PRE_MARKER
                    && !input.getBooleanOr(OWN_CHUNK_TICKETS, false);
            oldBuilding.load(compound, loadedDataRevision);
            leveling.load(compound);
            if (loadedDataRevision < EntityDataRevision.MORE_HEALTH && getMaxHealth() > HealthLimit.OF_THE_GAME) {
                // It was cut to the limit of the game, and would look badly wounded now.
                this.setHealth(getHealth() / HealthLimit.OF_THE_GAME * getMaxHealth());
            }
            if (compound.contains("StoryNpcActorId")) {
                this.state.setActorId(compound.getStringOr("StoryNpcActorId", ""));
            }
            // Hidden-defeat state must be restored BEFORE definition binding:
            // applyDefinition re-projects nameplate/glow/visibility and would
            // resurface a counting-down statue if it ran while hiddenTicks==0.
            if (compound.contains("HiddenDefeatTicksLeft")) {
                this.hiddenDefeatTicksLeft = compound.getIntOr("HiddenDefeatTicksLeft", 0);
            }
            // Resolved-corpse flag: a husk reloading mid-corpse-window runs
            // die() for cleanup only — authored drops/events never re-fire.
            this.deathDropsResolved = compound.getBooleanOr("StoryNpcDeathResolved", false);
            this.state.setPart(compound.contains("StoryNpcPart")
                    ? com.storynpcs.domain.npc.NpcPart.fromJson(compound.getStringOr("StoryNpcPart", "")) : null);
            if (compound.contains("StoryNpcDefinitionId")) {
                setDefinitionId(compound.getStringOr("StoryNpcDefinitionId", ""));
            }
            if (compound.contains("StartX") && compound.contains("StartY") && compound.contains("StartZ")) {
                this.startPosition = new BlockPos(compound.getIntOr("StartX", 0), compound.getIntOr("StartY", 0), compound.getIntOr("StartZ", 0));
            }
            if (compound.contains("Follower")) {
                CompoundTag followerTag = compound.getCompoundOrEmpty("Follower");
                this.followerRole = new FollowerRole();
                SavedTags.uuid(followerTag, "Owner").ifPresent(this.followerRole::setOwnerUuid);
                if (followerTag.contains("State")) {
                    try {
                        this.followerRole.setState(FollowerRole.State.valueOf(followerTag.getStringOr("State", "")));
                    } catch (Exception ignored) {}
                }
                if (followerTag.contains("Formation")) {
                    this.followerRole.setFormation(FormationType.fromString(followerTag.getStringOr("Formation", "")));
                }
                if (followerTag.contains("Slot")) {
                    this.followerRole.setFormationSlot(followerTag.getIntOr("Slot", 0));
                }
                if (followerTag.contains("Spacing")) {
                    this.followerRole.setFormationSpacing(followerTag.getDoubleOr("Spacing", 0.0D));
                }
                if (followerTag.contains("DaysHired")) {
                    this.followerRole.setDaysHired(followerTag.getIntOr("DaysHired", 0));
                }
                if (followerTag.contains("DailyRate")) {
                    this.followerRole.setDailyRate(followerTag.getIntOr("DailyRate", 0));
                }
                this.observedOwner = this.followerRole.getOwnerUuid();
                this.holdPost = followerTag.contains("HoldPost")
                        ? BlockPos.of(followerTag.getLongOr("HoldPost", 0L)) : null;
            }
            if (compound.contains("Companion")) {
                CompoundTag companionTag = compound.getCompoundOrEmpty("Companion");
                this.companionHiredTick = companionTag.getLongOr("HiredTick", 0L);
                this.companionWageLedger.setLastChargedPeriod(
                        companionTag.getLongOr("LastChargedWagePeriod", 0L));
                this.companionPaused = companionTag.getBooleanOr("Paused", false);
            }
            if (this.hiddenDefeatTicksLeft != 0) {
                this.wasInvulnerableBeforeHide = compound.getBooleanOr("HiddenDefeatWasInvulnerable", false);
                this.wasNoPhysicsBeforeHide = compound.getBooleanOr("HiddenDefeatWasNoPhysics", false);
                // Restore the full hidden-defeat posture — the countdown
                // surviving a world save must restore the suppression too.
                this.setInvisible(true);
                this.setInvulnerable(true);
                this.noPhysics = true;
                this.setGlowingTag(false);
                this.setCustomNameVisible(false);
                this.setCustomName(null);
            }
        } finally {
            loadingSavedData = false;
        }

        reconcileActorBinding();
    }

    /**
     * Binds this entity's projection to its logical actor. Spawn-area and forced
     * chunks deserialize entities during level load — before ServerStartedEvent
     * registers the server-scoped actor runtime — so the world lifecycle handler
     * re-runs this reconciliation once the runtime exists. A blank actor ID is
     * treated as unbound (legacy reconciliation), never persisted, so a
     * pre-runtime load cannot poison future migrations with an empty
     * {@code StoryNpcActorId} NBT value.
     */
    public void reconcileActorBinding() {
        // Discarded entities must not bind a projection they no longer hold —
        // a stale PROJECTED record would block the actor's next real projection.
        if (this.level().isClientSide() || this.isRemoved()) {
            return;
        }
        StoryNpcs mod = StoryNpcsAccess.mod(this);
        net.minecraft.server.MinecraftServer server = this.level() instanceof net.minecraft.server.level.ServerLevel serverLevel
                ? serverLevel.getServer()
                : null;
        if (mod == null || mod.getActorLifecycleService(server) == null) {
            return;
        }
        String actorId = getActorId();
        if (actorId == null || actorId.isBlank()) {
            if (getDefinitionId() == null || getDefinitionId().isBlank()) {
                return; // nothing to bind: no definition was ever assigned
            }
            try {
                NamespacedId definitionId = NamespacedId.of(getDefinitionId());
                var result = mod.getActorLifecycleService(server).bindLegacyProjection(definitionId, this.getUUID());
                if (result.applied() && result.actorId() != null) {
                    this.state.setActorId(result.actorId().toString());
                } else {
                    this.state.setActorId("");
                }
            } catch (RuntimeException e) {
                StoryNpcs.LOGGER.warn("Could not reconcile legacy StoryNPC projection {}: {}", this.getUUID(), e.getMessage());
            }
        } else {
            refreshActorProjection();
        }
    }
}

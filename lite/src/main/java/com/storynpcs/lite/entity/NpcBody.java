package com.storynpcs.lite.entity;

import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.entity.SavedTags;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import com.storynpcs.runtime.site.Walls;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent;
import org.bukkit.craftbukkit.entity.CraftCreature;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.event.CraftEventFactory;
import org.bukkit.craftbukkit.util.CraftLocation;
import org.bukkit.event.entity.EntityDeathEvent;
import org.jetbrains.annotations.Nullable;

/** What stands between the mod's NPC and Paper: its Bukkit side, its save and its look for clients. */
public abstract class NpcBody extends PathfinderMob implements Disguise.Wearer {
    private EntityDeathEvent death;
    private DisplayProjection shown;
    private boolean shownAngry;
    private Component shownLevel;
    private volatile Disguise disguise = Looks.PLAIN;
    private final Gestures gestures = new Gestures((com.storynpcs.entity.StoryNpcEntity) this);

    protected NpcBody(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        getBukkitEntity();
        // Made as a zombie, because Minecraft keeps the attributes of a mob by its type.
        var wanted = com.storynpcs.entity.StoryNpcEntity.createAttributes().build();
        BuiltInRegistries.ATTRIBUTE.listElements().filter(wanted::hasAttribute).forEach(attribute -> {
            if (getAttribute(attribute) == null) getAttributes().registerAttribute(attribute);
            getAttribute(attribute).setBaseValue(wanted.getBaseValue(attribute));
        });
        setHealth(getMaxHealth());
    }

    @Override public EntityType<?> getType() { return EntityType.MANNEQUIN; }

    @Override protected net.minecraft.network.chat.Component getTypeName() {
        return net.minecraft.network.chat.Component.literal("NPC");
    }

    /** Those of the zombie that it was made as. */
    @Override protected void dropFromLootTable(ServerLevel level, DamageSource source, boolean byPlayer) {}

    @Override public CraftEntity getBukkitEntity() {
        CraftEntity side = getBukkitEntityRaw();
        return side != null ? side : BukkitSide.set(this, new CraftCreature(level().getCraftServer(), this));
    }

    // ---- what NeoForge asks the mod about ----

    @Override protected EntityDimensions getDefaultDimensions(Pose pose) {
        var normal = getType().getDimensions();
        float scale = getScale();
        var asked = NeoForge.EVENT_BUS.post(new EntityEvent.Size(this, normal.scale(scale))).getNewSize();
        return asked.scale(1 / scale);
    }

    @Override public void knockback(double strength, double x, double z, Entity attacker,
                                    io.papermc.paper.event.entity.EntityKnockbackEvent.Cause cause) {
        float allowed = NeoForge.EVENT_BUS.post(new LivingKnockBackEvent(this, (float) strength)).getStrength();
        super.knockback(allowed, x, z, attacker, cause);
    }

    // ---- death ----

    @Override protected final EntityDeathEvent dropAllDeathLoot(ServerLevel level, DamageSource source) {
        death = null;
        dropLoot(level, source);
        return death;
    }

    /** The mod drops what the author chose here, and calls this for what Minecraft drops. */
    protected void dropLoot(ServerLevel level, DamageSource source) { death = super.dropAllDeathLoot(level, source); }

    // ---- saving ----

    /** What it was when the plugin stopped, because Paper saves the worlds only after that. */
    private CompoundTag last;

    public void keepForLastSave() {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registryAccess());
        saveWithoutId(output);
        last = output.buildResult();
    }

    @Override public void saveWithoutId(ValueOutput output, boolean all, boolean notSaveable, boolean forced) {
        if (last != null) {
            SavedTags.write(output, last);
            return;
        }
        Saved.write(this, output, inner -> super.saveWithoutId(inner, all, notSaveable, forced));
    }

    @Override public void load(ValueInput saved) { super.load(Saved.unwrap(this, saved)); }

    /** Minecraft would make a new entity of the vanilla type in the other world. */
    @Override public Entity teleport(TeleportTransition way) {
        if (way.newLevel() == level() || !(level() instanceof ServerLevel) || isRemoved()) return super.teleport(way);
        var target = PositionMoveRotation.calculateAbsolute(PositionMoveRotation.of(this), PositionMoveRotation.of(way), way.relatives());
        // Other plugins, and the mod itself, may forbid it.
        var asked = CraftEventFactory.callEntityTeleportEvent(this,
                CraftLocation.toBukkit(target.position(), way.newLevel(), target.yRot(), target.xRot()));
        if (asked.isCancelled()) return null;
        ejectPassengers();
        stopRiding();
        NpcBody there = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get()
                .create(way.newLevel(), net.minecraft.world.entity.EntitySpawnReason.DIMENSION_TRAVEL);
        there.restoreFrom(this);
        removeAfterChangingDimensions();
        there.teleportSetPosition(PositionMoveRotation.of(this),
                PositionMoveRotation.of(way), way.relatives());
        way.newLevel().addDuringTeleport(there);
        way.postTeleportTransition().onTransition(there);
        return there;
    }

    // ---- the ground, which may look otherwise to it than to the world ----

    private static final float STEP_EVERY = 1.7F;
    private static final double FARTHEST_SIGHT = 128;
    private float walked;
    /** While Minecraft looks whether there still is a bed below. */
    private boolean asksForBed;

    /** What it sees where that is not simply the world, or null. */
    private @Nullable SiteView otherGround(AABB box) { return level() instanceof ServerLevel ? SiteSight.near(this, box) : null; }

    @Override public void move(MoverType kind, Vec3 way) {
        SiteView view = noPhysics || isPassenger() ? null : otherGround(getBoundingBox().expandTowards(way));
        if (view == null) {
            super.move(kind, way);
            return;
        }
        BlockGetter seen = view.over(level());
        Vec3 gone = Walls.collide(this, seen, way);
        noPhysics = true;
        try {
            super.move(kind, gone);
        } finally {
            noPhysics = false;
        }
        boolean isStoppedX = !Mth.equal(way.x, gone.x), isStoppedZ = !Mth.equal(way.z, gone.z);
        horizontalCollision = isStoppedX || isStoppedZ;
        verticalCollision = way.y != gone.y;
        verticalCollisionBelow = verticalCollision && way.y < 0;
        setOnGroundWithMovement(verticalCollisionBelow, horizontalCollision, gone);
        BlockPos below = getOnPosLegacy();
        BlockState ground = seen.getBlockState(below);
        checkFallDamage(gone.y, onGround(), ground, below);
        if (isRemoved()) return;
        Vec3 speed = getDeltaMovement();
        double y = verticalCollision ? 0 : speed.y;
        setDeltaMovement(isStoppedX ? 0 : speed.x, y, isStoppedZ ? 0 : speed.z);
        walked += (float) gone.horizontalDistance();
        if (onGround() && !ground.isAir() && walked > STEP_EVERY) {
            walked = 0;
            playStepSound(below, ground);
        }
    }

    @Override public BlockState getInBlockState() {
        SiteView view = otherGround(getBoundingBox());
        BlockState seen = view == null ? null : view.at(blockPosition());
        return seen == null ? super.getInBlockState() : seen;
    }

    @Override public boolean isInWall() {
        SiteView view = otherGround(getBoundingBox());
        return view == null ? super.isInWall() : !isSleeping() && SiteSight.isInWall(this, view);
    }

    @Override public boolean updateFluidHeightAndDoFluidPushing(TagKey<Fluid> fluid, double push) {
        SiteView view = otherGround(getBoundingBox());
        if (view == null) return super.updateFluidHeightAndDoFluidPushing(fluid, push);
        BlockGetter seen = view.over(level());
        AABB body = getBoundingBox().deflate(1.0E-3);
        double deep = 0;
        for (BlockPos pos : BlockPos.betweenClosed(body)) {
            var state = seen.getFluidState(pos);
            if (state.is(fluid)) deep = Math.max(deep, pos.getY() + state.getHeight(seen, pos) - body.minY);
        }
        fluidHeight.put(fluid, deep);
        return deep > 0;
    }

    @Override public boolean hasLineOfSight(Entity other, ClipContext.Block block, ClipContext.Fluid fluid, double y) {
        SiteView view = other.level() == level() ? SiteSight.of(this) : null;
        if (view == null) return super.hasLineOfSight(other, block, fluid, y);
        Vec3 from = new Vec3(getX(), getEyeY(), getZ()), to = new Vec3(other.getX(), y, other.getZ());
        return from.distanceToSqr(to) <= FARTHEST_SIGHT * FARTHEST_SIGHT
                && view.over(level()).clip(new ClipContext(from, to, block, fluid, this)).getType() == HitResult.Type.MISS;
    }

    @Override public void aiStep() {
        asksForBed = false;
        super.aiStep();
    }

    @Override public void stopSleeping() {
        // The bed is only there for those who see its house.
        if (!asksForBed || !NeoForge.EVENT_BUS.post(new CanContinueSleepingEvent(this, false)).mayContinueSleeping()) super.stopSleeping();
    }

    // ---- look ----

    @Override public Disguise disguise() { return disguise; }

    /** The definition as the mod shows it, see StoryNpcEntity. */
    public abstract DisplayProjection displayProjection();

    @Override public void tick() {
        asksForBed = true;
        super.tick();
        asksForBed = false;
        updateLook();
        gestures.tick();
    }

    @Override public void swing(net.minecraft.world.InteractionHand hand, boolean tellItself) {
        super.swing(hand, tellItself);
        if (gestures != null && disguise.type() == EntityType.MANNEQUIN) gestures.strike();
    }

    /** Whether a client should see it on a seat of its own, because it sits on the spot. */
    public boolean sitsDown() { return gestures.sits() && !isPassenger() && isAlive() && disguise.type() == EntityType.MANNEQUIN; }

    private void updateLook() {
        DisplayProjection now = displayProjection();
        var npc = (com.storynpcs.entity.StoryNpcEntity) this;
        Component level = com.storynpcs.entity.LevelText.of(npc.getNpcLevel(), npc.getNpcRank());
        if (now == shown && isAggressive() == shownAngry && level.equals(shownLevel)) return;
        shownLevel = level;
        shown = now;
        shownAngry = isAggressive();
        Disguise before = disguise;
        disguise = now == null ? Looks.PLAIN : Looks.of(this, now);
        if (disguise.type() != before.type()) Viewers.showAnew(this);
        else if (!disguise.equals(before)) Viewers.refresh(this);
    }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity tracker) {
        updateLook();
        return Viewers.add(this, tracker);
    }

    @Override public void onRemoval(RemovalReason reason) {
        super.onRemoval(reason);
        Viewers.forget(this);
        onRemovedFromLevel();
    }

    /** NeoForge calls it for every way out of a world, also when only the chunk unloads. */
    public void onRemovedFromLevel() {}
}

package com.storynpcs.lite.entity;

import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.entity.SavedTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import org.bukkit.craftbukkit.entity.CraftCreature;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.event.CraftEventFactory;
import org.bukkit.craftbukkit.util.CraftLocation;
import org.bukkit.event.entity.EntityDeathEvent;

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

    // ---- look ----

    @Override public Disguise disguise() { return disguise; }

    /** The definition as the mod shows it, see StoryNpcEntity. */
    public abstract DisplayProjection displayProjection();

    @Override public void tick() {
        super.tick();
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

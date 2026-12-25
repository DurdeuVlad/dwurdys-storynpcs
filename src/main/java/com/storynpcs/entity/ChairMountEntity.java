package com.storynpcs.entity;

import com.storynpcs.domain.support.SupportEntityRules;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Transient seat entity (issue #148, target {@code EntityChairMount}): an
 * invisible, non-colliding mount point so players or NPCs can "sit" on a
 * clicked block.
 *
 * <p>Lifecycle is deliberately thin: the entity is {@code noSave} (transient —
 * chunk unload discards it) and self-discards once nothing has ridden it for
 * longer than {@link SupportEntityRules#CHAIR_SPAWN_GRACE_TICKS}. There is no
 * persistent state to leak across sessions.
 */
public class ChairMountEntity extends Entity {

    public ChairMountEntity(EntityType<?> entityType, Level level) {
        super(entityType, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setInvisible(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
    }

    @Override
    public boolean hurtServer(net.minecraft.server.level.ServerLevel level,
                              net.minecraft.world.damagesource.DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith(Entity other) {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()
                && SupportEntityRules.chairShouldDiscard(getPassengers().size(), this.tickCount)) {
            discard();
        }
    }
}

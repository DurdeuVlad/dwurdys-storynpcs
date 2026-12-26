package com.storynpcs.lite.entity;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;

/** A figure without a will. Not saved: what is left in a chunk would only be a mannequin. */
public abstract class PuppetBody extends LivingEntity implements Disguise.Wearer {

    protected PuppetBody(EntityType<? extends LivingEntity> type, Level level) {
        super(type, level);
        getBukkitEntity();
    }

    @Override public EntityType<?> getType() { return EntityType.MANNEQUIN; }

    @Override public Disguise disguise() { return Looks.PLAIN; }

    @Override public boolean shouldBeSaved() { return false; }

    @Override public CraftEntity getBukkitEntity() {
        CraftEntity side = getBukkitEntityRaw();
        return side != null ? side : BukkitSide.set(this, new CraftLivingEntity(level().getCraftServer(), this));
    }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity tracker) {
        return Viewers.add(this, tracker);
    }

    @Override public void onRemoval(RemovalReason reason) {
        super.onRemoval(reason);
        Viewers.forget(this);
    }
}

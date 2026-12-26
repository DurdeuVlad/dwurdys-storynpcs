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
    private CraftEntity bukkit;

    protected PuppetBody(EntityType<? extends LivingEntity> type, Level level) { super(type, level); }

    @Override public EntityType<?> getType() { return EntityType.MANNEQUIN; }

    @Override public Disguise disguise() { return Looks.PLAIN; }

    @Override public boolean shouldBeSaved() { return false; }

    @Override public CraftEntity getBukkitEntity() {
        if (bukkit == null) bukkit = new CraftLivingEntity(level().getCraftServer(), this);
        return bukkit;
    }

    @Override public CraftEntity getBukkitEntityRaw() { return bukkit; }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity tracker) {
        return Viewers.add(this, tracker);
    }

    @Override public void onRemoval(RemovalReason reason) {
        super.onRemoval(reason);
        Viewers.forget(this);
    }
}

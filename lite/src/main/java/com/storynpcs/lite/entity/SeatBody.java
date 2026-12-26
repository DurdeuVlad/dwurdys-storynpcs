package com.storynpcs.lite.entity;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.bukkit.craftbukkit.entity.CraftEntity;

/** A place to sit: for clients an item display without an item, which nobody sees. */
public abstract class SeatBody extends Entity implements Disguise.Wearer {
    private CraftEntity bukkit;

    protected SeatBody(EntityType<?> type, Level level) { super(type, level); }

    @Override public EntityType<?> getType() { return EntityType.ITEM_DISPLAY; }

    @Override public Disguise disguise() { return Looks.SEAT; }

    @Override public boolean shouldBeSaved() { return false; }

    @Override public CraftEntity getBukkitEntity() {
        if (bukkit == null) bukkit = new CraftEntity(level().getCraftServer(), this) {};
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

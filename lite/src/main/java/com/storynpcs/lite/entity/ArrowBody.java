package com.storynpcs.lite.entity;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.bukkit.craftbukkit.entity.CraftAbstractArrow;
import org.bukkit.craftbukkit.entity.CraftEntity;

/** What an NPC shoots: an arrow, or the item its author chose, flying like a snowball. */
public abstract class ArrowBody extends AbstractArrow implements Disguise.Wearer {
    private CraftEntity bukkit;
    private volatile Disguise disguise = Looks.ARROW;

    protected ArrowBody(EntityType<? extends AbstractArrow> type, Level level) { super(type, level); }

    public abstract ItemStack getAuthoredItem();

    @Override public EntityType<?> getType() { return EntityType.ARROW; }

    @Override public Disguise disguise() { return disguise; }

    /** Its author's numbers are not saved, so neither is it. */
    @Override public boolean shouldBeSaved() { return false; }

    @Override public CraftEntity getBukkitEntity() {
        if (bukkit == null) bukkit = new CraftAbstractArrow(level().getCraftServer(), this) {};
        return bukkit;
    }

    @Override public CraftEntity getBukkitEntityRaw() { return bukkit; }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity tracker) {
        disguise = Looks.thrown(getAuthoredItem());
        return Viewers.add(this, tracker);
    }

    @Override public void onRemoval(RemovalReason reason) {
        super.onRemoval(reason);
        Viewers.forget(this);
    }
}

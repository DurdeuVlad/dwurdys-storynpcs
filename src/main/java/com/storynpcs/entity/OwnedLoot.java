package com.storynpcs.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.UUID;

/**
 * An item on the ground that belongs to one player: nobody else can pick it up or sees it.
 * After its chunk was unloaded it is a usual item entity again, which the game still keeps for
 * its owner, but which others can see.
 */
public final class OwnedLoot extends ItemEntity {

    private final UUID owner;

    OwnedLoot(Level level, double x, double y, double z, ItemStack stack, UUID owner) {
        super(level, x, y, z, stack);
        this.owner = owner;
        setTarget(owner);
    }

    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return owner.equals(player.getUUID());
    }
}

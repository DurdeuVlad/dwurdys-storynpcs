package net.neoforged.neoforge.event.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public class EntityTeleportEvent extends EntityEvent {
    private final Vec3 target;

    public EntityTeleportEvent(Entity entity, Vec3 target) {
        super(entity);
        this.target = target;
    }

    public double getTargetX() { return target.x; }

    public double getTargetY() { return target.y; }

    public double getTargetZ() { return target.z; }

    public Vec3 getTarget() { return target; }

    public static class EnderPearl extends EntityTeleportEvent {
        private final ServerPlayer player;

        public EnderPearl(ServerPlayer player, Vec3 target) {
            super(player, target);
            this.player = player;
        }

        public ServerPlayer getPlayer() { return player; }
    }

    public static class ItemConsumption extends EntityTeleportEvent {
        public ItemConsumption(Entity entity, Vec3 target) { super(entity, target); }

        public LivingEntity getEntityLiving() { return (LivingEntity) getEntity(); }
    }

    public static class TeleportCommand extends EntityTeleportEvent {
        public TeleportCommand(Entity entity, Vec3 target) { super(entity, target); }
    }
}

package net.neoforged.neoforge.event.entity;

import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.Event;

public final class ProjectileImpactEvent extends Event {
    private final Projectile projectile;

    public ProjectileImpactEvent(Projectile projectile) { this.projectile = projectile; }

    public Projectile getProjectile() { return projectile; }
}

package com.storynpcs.lite.site;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.HashMap;
import java.util.Map;

/**
 * An arrow sticks in the walls that its archer sees, and flies through the others. Paper asks nobody about the way of
 * an arrow, so before each step it is looked what comes: a wall of a look stops the arrow here, and one of the world
 * that the archer does not see is flown through as if there were no blocks at all, for that step.
 */
public final class Arrows implements Listener {

    /** As long as Minecraft leaves an arrow in a wall. */
    private static final int STAYS_TICKS = 1200;

    /** How long an arrow has been in a wall of a look; -1 while it flies. */
    private final Map<AbstractArrow, Integer> flying = new HashMap<>();

    @EventHandler public void on(EntityAddToWorldEvent event) {
        if (((CraftEntity) event.getEntity()).getHandle() instanceof AbstractArrow arrow && !(arrow instanceof ThrownTrident)
                && SiteSight.of(arrow) != null) flying.put(arrow, -1);
    }

    @EventHandler public void on(ServerTickStartEvent event) {
        if (flying.isEmpty()) return;
        flying.entrySet().removeIf(one -> one.getKey().isRemoved());
        flying.replaceAll(Arrows::step);
    }

    private static int step(AbstractArrow arrow, int sticksFor) {
        if (sticksFor >= STAYS_TICKS) arrow.discard();
        if (sticksFor >= 0) return sticksFor + 1;
        Vec3 from = arrow.position(), way = arrow.getDeltaMovement(), to = from.add(way);
        SiteView view = arrow.onGround() ? null : SiteSight.near(arrow, arrow.getBoundingBox().expandTowards(way));
        if (view == null) {
            fly(arrow, false);
            return -1;
        }
        ClipContext line = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, arrow);
        var seen = view.over(arrow.level()).clip(line);
        var real = arrow.level().clip(line);
        boolean isStopped = seen.getType() != HitResult.Type.MISS, isStoppedInWorld = real.getType() != HitResult.Type.MISS;
        if (isStopped && (!isStoppedInWorld || !real.getBlockPos().equals(seen.getBlockPos()))) {
            arrow.setPos(seen.getLocation().subtract(way.normalize().scale(0.05)));
            arrow.setDeltaMovement(Vec3.ZERO);
            arrow.setNoGravity(true);
            arrow.setCritArrow(false);
            arrow.setNoPhysics(true);
            arrow.needsSync = true;
            return 0;
        }
        fly(arrow, !isStopped && (isStoppedInWorld || view.at(arrow.blockPosition()) != null));
        return -1;
    }

    /** Without blocks an arrow meets nobody either, so this is only for the steps that need it. */
    private static void fly(AbstractArrow arrow, boolean isFree) {
        if (arrow.isNoPhysics() != isFree) arrow.setNoPhysics(isFree);
    }
}

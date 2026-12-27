package net.neoforged.neoforge.event.entity.living;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

/** Never sent: only the camera of a scene listens to it, and that needs the mod in the player's game. */
public final class LivingChangeTargetEvent extends Event {
    public LivingEntity getNewAboutToBeSetTarget() { return null; }
}

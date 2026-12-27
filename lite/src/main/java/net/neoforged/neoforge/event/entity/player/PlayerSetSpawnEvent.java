package net.neoforged.neoforge.event.entity.player;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Nothing sends this: only dungeons ask for it, which Lite does not have. */
public final class PlayerSetSpawnEvent extends PlayerEvent {
    public PlayerSetSpawnEvent(Player player) { super(player); }

    public ResourceKey<Level> getSpawnLevel() { return getEntity().level().dimension(); }
}

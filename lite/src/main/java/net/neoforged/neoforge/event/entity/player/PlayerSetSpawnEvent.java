package net.neoforged.neoforge.event.entity.player;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** A player gets a new place to come back to after a death. */
public final class PlayerSetSpawnEvent extends PlayerEvent {
    private final ResourceKey<Level> level;

    public PlayerSetSpawnEvent(Player player, ResourceKey<Level> level) {
        super(player);
        this.level = level;
    }

    public ResourceKey<Level> getSpawnLevel() { return level; }
}

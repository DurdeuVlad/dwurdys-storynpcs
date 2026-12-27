package net.neoforged.neoforge.event.entity.player;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Nothing in Lite sends this yet, so what waits for it never happens. */
public final class ItemFishedEvent extends PlayerEvent {
    private final List<ItemStack> drops;

    public ItemFishedEvent(Player player, List<ItemStack> drops) {
        super(player);
        this.drops = drops;
    }

    public List<ItemStack> getDrops() { return drops; }
}

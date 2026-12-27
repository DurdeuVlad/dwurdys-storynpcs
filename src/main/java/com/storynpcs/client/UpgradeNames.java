package com.storynpcs.client;

import com.storynpcs.item.GearUpgrade;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Shows the level of an item in front of its name. Only as a text on the screen: in the name itself
 * it would end up in the field of an anvil.
 */
final class UpgradeNames {

    private UpgradeNames() {}

    static void onTooltip(ItemTooltipEvent event) {
        int level = GearUpgrade.of(event.getItemStack()).level();
        if (level == 0 || event.getToolTip().isEmpty()) return;
        event.getToolTip().set(0, Component.empty()
                .append(Component.literal("+" + level + " ").withStyle(ChatFormatting.GOLD))
                .append(event.getToolTip().getFirst()));
    }
}

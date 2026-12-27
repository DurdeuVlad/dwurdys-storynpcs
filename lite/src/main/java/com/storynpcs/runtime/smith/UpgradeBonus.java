package com.storynpcs.runtime.smith;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.IEventBus;

/** Replaces the mod's class of this name: Lite has no blacksmiths yet, see {@link com.storynpcs.item.GearUpgrade}. */
public final class UpgradeBonus {
    public void register(IEventBus bus) {}

    public UpgradeRules rules() { return UpgradeRules.NONE; }

    public void onSettingsChanged(MinecraftServer server) {}
}

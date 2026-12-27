package net.neoforged.fml.event.lifecycle;

import net.neoforged.bus.api.Event;

/** Once, while the plugin starts. */
public final class FMLCommonSetupEvent extends Event {
    public void enqueueWork(Runnable work) { work.run(); }
}

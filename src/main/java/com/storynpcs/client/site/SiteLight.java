package com.storynpcs.client.site;

import com.storynpcs.network.ClientboundSiteLightPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.TickEvent;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The light in and around the looks of places. A chunk brings its light along, and the game puts that in a queue
 * and takes it over later than the blocks. The light of a look has to wait for it, or it would be overwritten
 * with that of the world: a lit room would be dark, and an open field under a roof bright.
 */
public final class SiteLight {

    /** What waits, and in which world. Many chunks of one look arrive together and ask for the same places. */
    private record Waiting(ClientLevel level, Set<ClientboundSiteLightPayload> boxes) {}

    private static final AtomicReference<Waiting> WAITING = new AtomicReference<>();

    private SiteLight() {}

    public static void register(IEventBus bus) {
        bus.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) tick(Minecraft.getInstance().level);
        });
    }

    public static void receive(ClientboundSiteLightPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Waiting waiting = WAITING.get();
        if (waiting == null || waiting.level != level) WAITING.set(waiting = new Waiting(level, new LinkedHashSet<>()));
        waiting.boxes.add(payload);
    }

    private static void tick(ClientLevel level) {
        Waiting waiting = WAITING.get();
        if (waiting == null) return;
        if (waiting.level != level) {
            WAITING.set(null);
            return;
        }
        if (!level.isLightUpdateQueueEmpty()) return;
        WAITING.set(null);
        LevelLightEngine light = level.getLightEngine();
        for (ClientboundSiteLightPayload box : waiting.boxes) {
            for (BlockPos pos : BlockPos.betweenClosed(box.from(), box.to())) {
                if (level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) light.checkBlock(pos);
            }
        }
    }
}

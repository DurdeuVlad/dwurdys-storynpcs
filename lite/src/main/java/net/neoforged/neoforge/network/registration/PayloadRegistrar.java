package net.neoforged.neoforge.network.registration;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/** Keeps what the mod does with each message from a player, for the windows of the plugin to call. */
public final class PayloadRegistrar {
    private final Map<CustomPacketPayload.Type<?>, BiConsumer<Object, IPayloadContext>> byType = new HashMap<>();

    public PayloadRegistrar versioned(String version) { return this; }

    @SuppressWarnings("unchecked")
    public <T extends CustomPacketPayload> PayloadRegistrar playToServer(
            CustomPacketPayload.Type<T> type, Object codec, BiConsumer<T, IPayloadContext> handler) {
        byType.put(type, (BiConsumer<Object, IPayloadContext>) (BiConsumer<?, ?>) handler);
        return this;
    }

    /** What a client would draw. The plugin takes these from PacketDistributor instead. */
    public <T extends CustomPacketPayload> PayloadRegistrar playToClient(
            CustomPacketPayload.Type<T> type, Object codec, BiConsumer<T, IPayloadContext> handler) {
        return this;
    }

    public BiConsumer<Object, IPayloadContext> handler(CustomPacketPayload.Type<?> type) { return byType.get(type); }
}

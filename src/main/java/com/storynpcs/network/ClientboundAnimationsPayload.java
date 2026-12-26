package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Animations of the world, for every player: the client draws them by itself.
 *
 * @param first the client forgets what it knew before; the parts after it add to it
 */
public record ClientboundAnimationsPayload(boolean first, List<Entry> entries) implements CustomPacketPayload {

    public static final int MAX_ENTRIES = 1024;

    /** @param revision what an editor sends back, so that nobody overwrites the work of somebody else */
    public record Entry(String json, long revision) {}

    public ClientboundAnimationsPayload {
        entries = List.copyOf(entries);
    }

    public static final Type<ClientboundAnimationsPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "animations"));

    private static final StreamCodec<ByteBuf, Entry> ENTRY = StreamCodec.composite(
            MutationProtocolCodecs.JSON_CODEC, Entry::json,
            ByteBufCodecs.VAR_LONG, Entry::revision,
            Entry::new);

    public static final StreamCodec<ByteBuf, ClientboundAnimationsPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    ByteBufCodecs.BOOL, ClientboundAnimationsPayload::first,
                    ENTRY.apply(ByteBufCodecs.list(MAX_ENTRIES)), ClientboundAnimationsPayload::entries,
                    ClientboundAnimationsPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

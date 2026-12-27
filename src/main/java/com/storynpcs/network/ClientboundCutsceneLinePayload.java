package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: what an NPC says in the cutscene that the player watches. */
public record ClientboundCutsceneLinePayload(String name, String text) implements CustomPacketPayload {

    public static final Type<ClientboundCutsceneLinePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "cutscene_line"));

    public static final StreamCodec<FriendlyByteBuf, ClientboundCutsceneLinePayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeUtf(payload.name);
                buffer.writeUtf(payload.text);
            }, buffer -> new ClientboundCutsceneLinePayload(buffer.readUtf(), buffer.readUtf()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

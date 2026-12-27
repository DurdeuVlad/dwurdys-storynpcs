package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: what an NPC says in the cutscene that the player watches. */
public record ClientboundCutsceneLinePayload(String name, String text) implements CustomPacketPayload {

    public static final Type<ClientboundCutsceneLinePayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "cutscene_line"));

    public static final StreamCodec<ByteBuf, ClientboundCutsceneLinePayload> STREAM_CODEC =
            ByteBufCodecs.friendly((buffer, payload) -> {
                buffer.writeUtf(payload.name);
                buffer.writeUtf(payload.text);
            }, buffer -> new ClientboundCutsceneLinePayload(buffer.readUtf(), buffer.readUtf()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

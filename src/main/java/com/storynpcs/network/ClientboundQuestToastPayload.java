package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: a quest was started, completed or failed. */
public record ClientboundQuestToastPayload(Kind kind, Component title) implements CustomPacketPayload {

    public enum Kind { STARTED, COMPLETED, FAILED }

    public static final Type<ClientboundQuestToastPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "quest_toast"));

    public static final StreamCodec<ByteBuf, ClientboundQuestToastPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT.map(i -> Kind.values()[i], Kind::ordinal), ClientboundQuestToastPayload::kind,
                    ByteBufCodecs.COMPONENT, ClientboundQuestToastPayload::title,
                    ClientboundQuestToastPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

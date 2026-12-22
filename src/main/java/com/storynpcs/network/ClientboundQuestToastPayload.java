package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: a quest was started or completed. */
public record ClientboundQuestToastPayload(boolean completed, Component title) implements CustomPacketPayload {

    public static final Type<ClientboundQuestToastPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "quest_toast"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientboundQuestToastPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BOOL, ClientboundQuestToastPayload::completed,
                    ComponentSerialization.TRUSTED_STREAM_CODEC, ClientboundQuestToastPayload::title,
                    ClientboundQuestToastPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

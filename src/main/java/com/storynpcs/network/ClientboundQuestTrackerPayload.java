package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.runtime.quest.QuestHudState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Server → client: the quests the on-screen tracker shows. */
public record ClientboundQuestTrackerPayload(List<QuestHudState.Entry> entries) implements CustomPacketPayload {

    private static final int MAX_ENTRIES = 16;

    public static final Type<ClientboundQuestTrackerPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "quest_tracker"));

    private static final StreamCodec<RegistryFriendlyByteBuf, QuestHudState.Line> LINE = StreamCodec.composite(
            ComponentSerialization.TRUSTED_STREAM_CODEC, QuestHudState.Line::text,
            ByteBufCodecs.VAR_INT, QuestHudState.Line::current,
            ByteBufCodecs.VAR_INT, QuestHudState.Line::required,
            QuestHudState.Line::new);

    private static final StreamCodec<RegistryFriendlyByteBuf, QuestHudState.Entry> ENTRY = StreamCodec.composite(
            ComponentSerialization.TRUSTED_STREAM_CODEC, QuestHudState.Entry::title,
            LINE.apply(ByteBufCodecs.list(MAX_ENTRIES)), QuestHudState.Entry::lines,
            QuestHudState.Entry::new);

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientboundQuestTrackerPayload> STREAM_CODEC =
            ENTRY.apply(ByteBufCodecs.list(MAX_ENTRIES))
                    .map(ClientboundQuestTrackerPayload::new, ClientboundQuestTrackerPayload::entries);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

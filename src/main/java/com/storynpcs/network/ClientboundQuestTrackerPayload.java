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

/** Server → client: the quests the on-screen tracker shows, and the marks above NPCs. */
public record ClientboundQuestTrackerPayload(List<QuestHudState.Entry> entries, QuestHudState.Marks marks)
        implements CustomPacketPayload {

    private static final int MAX_ENTRIES = 16;
    public static final int MAX_MARKS = 512;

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
            ByteBufCodecs.VAR_LONG, QuestHudState.Entry::endsAt,
            QuestHudState.Entry::new);

    private static final StreamCodec<RegistryFriendlyByteBuf, List<String>> IDS =
            ByteBufCodecs.STRING_UTF8.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list(MAX_MARKS));

    private static final StreamCodec<RegistryFriendlyByteBuf, QuestHudState.Marks> MARKS = StreamCodec.composite(
            IDS, QuestHudState.Marks::closedQuests,
            IDS, QuestHudState.Marks::turnIns,
            QuestHudState.Marks::new);

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientboundQuestTrackerPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ENTRY.apply(ByteBufCodecs.list(MAX_ENTRIES)), ClientboundQuestTrackerPayload::entries,
                    MARKS, ClientboundQuestTrackerPayload::marks,
                    ClientboundQuestTrackerPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

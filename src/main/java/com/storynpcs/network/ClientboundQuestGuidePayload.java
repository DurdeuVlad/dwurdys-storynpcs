package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.runtime.quest.QuestHudState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: where the arrows of the quest tracker lead. */
public record ClientboundQuestGuidePayload(QuestHudState.Guide guide) implements CustomPacketPayload {

    private static final int MAX_ARROWS = 16;

    public static final Type<ClientboundQuestGuidePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "quest_guide"));

    private static final StreamCodec<ByteBuf, GuideSpot> SPOT = StreamCodec.composite(
            MutationProtocolCodecs.ID_CODEC, GuideSpot::dimension,
            ByteBufCodecs.DOUBLE, GuideSpot::x,
            ByteBufCodecs.DOUBLE, GuideSpot::y,
            ByteBufCodecs.DOUBLE, GuideSpot::z,
            ByteBufCodecs.DOUBLE, GuideSpot::radius,
            GuideSpot::new);

    private static final StreamCodec<ByteBuf, QuestHudState.Arrow> ARROW = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, QuestHudState.Arrow::entry,
            ByteBufCodecs.VAR_INT, QuestHudState.Arrow::line,
            SPOT, QuestHudState.Arrow::spot,
            QuestHudState.Arrow::new);

    public static final StreamCodec<ByteBuf, ClientboundQuestGuidePayload> STREAM_CODEC = StreamCodec.composite(
            ARROW.apply(ByteBufCodecs.list(MAX_ARROWS)), payload -> payload.guide().arrows(),
            ByteBufCodecs.BOOL, payload -> payload.guide().suggestion(),
            (arrows, suggestion) -> new ClientboundQuestGuidePayload(new QuestHudState.Guide(arrows, suggestion)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

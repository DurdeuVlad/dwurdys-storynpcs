package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.ranking.RankingBy;
import com.storynpcs.domain.ranking.RankingPeriod;
import com.storynpcs.domain.ranking.RankingSheet;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: opens the list of a ranking.
 *
 * @param title    what the author wrote; blank for the usual title
 * @param ownPlace 0 when the reader has no place yet
 * @param ahead    the next one above the reader; blank for nobody
 * @param missing  what the reader is behind that one
 * @param all      how many players have a place, also those who are not in the sheet
 */
public record ClientboundRankingPayload(String title, int titleColor, RankingSheet sheet, int ownPlace, String ownValue,
                                        String ahead, String missing, int all) implements CustomPacketPayload {

    public static final Type<ClientboundRankingPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "ranking"));

    public static final StreamCodec<FriendlyByteBuf, ClientboundRankingPayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeUtf(payload.title);
                buffer.writeInt(payload.titleColor);
                buffer.writeEnum(payload.sheet.by());
                buffer.writeUtf(payload.sheet.target());
                buffer.writeEnum(payload.sheet.period());
                buffer.writeCollection(payload.sheet.lines(), (to, line) -> {
                    to.writeVarInt(line.place());
                    to.writeUtf(line.name());
                    to.writeUtf(line.value());
                });
                buffer.writeVarInt(payload.ownPlace);
                buffer.writeUtf(payload.ownValue);
                buffer.writeUtf(payload.ahead);
                buffer.writeUtf(payload.missing);
                buffer.writeVarInt(payload.all);
            }, buffer -> new ClientboundRankingPayload(buffer.readUtf(), buffer.readInt(),
                    new RankingSheet(RankingSheet.State.READY, buffer.readEnum(RankingBy.class), buffer.readUtf(),
                            buffer.readEnum(RankingPeriod.class), buffer.readList(from -> new RankingSheet.Line(
                                    from.readVarInt(), from.readUtf(), from.readUtf()))),
                    buffer.readVarInt(), buffer.readUtf(), buffer.readUtf(), buffer.readUtf(), buffer.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

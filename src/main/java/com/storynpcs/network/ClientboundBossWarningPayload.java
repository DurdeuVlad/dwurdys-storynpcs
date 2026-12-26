package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.boss.BossShape;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Server to client: where an attack of a boss will land, and when. A new one takes the place of the
 * one before it of the same boss; one without marks takes them away.
 *
 * @param ticks until it lands
 * @param rock what falls on the marks; air for nothing
 */
public record ClientboundBossWarningPayload(int bossId, List<BossShape> marks, int ticks, int color, BlockState rock)
        implements CustomPacketPayload {

    private static final int MAX_MARKS = 64;

    public static final Type<ClientboundBossWarningPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "boss_warning"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientboundBossWarningPayload> STREAM_CODEC =
            StreamCodec.of(ClientboundBossWarningPayload::write, ClientboundBossWarningPayload::read);

    private static void write(RegistryFriendlyByteBuf buf, ClientboundBossWarningPayload payload) {
        buf.writeVarInt(payload.bossId);
        buf.writeVarInt(payload.ticks);
        buf.writeInt(payload.color);
        buf.writeVarInt(Block.getId(payload.rock));
        buf.writeVarInt(payload.marks.size());
        for (BossShape mark : payload.marks) {
            buf.writeEnum(mark.kind());
            buf.writeDouble(mark.x());
            buf.writeDouble(mark.y());
            buf.writeDouble(mark.z());
            buf.writeFloat(mark.yaw());
            buf.writeFloat(mark.size());
            buf.writeFloat(mark.spread());
        }
    }

    private static ClientboundBossWarningPayload read(RegistryFriendlyByteBuf buf) {
        int bossId = buf.readVarInt();
        int ticks = buf.readVarInt();
        int color = buf.readInt();
        BlockState rock = Block.stateById(buf.readVarInt());
        int count = Math.min(buf.readVarInt(), MAX_MARKS);
        List<BossShape> marks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            marks.add(new BossShape(buf.readEnum(BossShape.Kind.class), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat()));
        }
        return new ClientboundBossWarningPayload(bossId, marks, ticks, color, rock);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

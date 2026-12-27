package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.dungeon.DungeonView;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the window of a dungeon.
 *
 * @param opens whether it opens the window; otherwise it only brings an open one up to date
 */
public record ClientboundDungeonPayload(DungeonView view, boolean opens) implements CustomPacketPayload {

    public static final Type<ClientboundDungeonPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "dungeon"));

    public static final StreamCodec<ByteBuf, ClientboundDungeonPayload> STREAM_CODEC =
            StreamCodec.composite(DungeonView.STREAM_CODEC, ClientboundDungeonPayload::view,
                    ByteBufCodecs.BOOL, ClientboundDungeonPayload::opens, ClientboundDungeonPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

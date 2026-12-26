package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.permission.Right;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.stream.Stream;

/**
 * Server to client: open the StoryNPCs screen. It asks for each list by itself, and the server
 * looks at the rights of the player again then.
 *
 * @param sections the lists that the player may use
 */
public record ClientboundHubOpenPayload(List<WorldSection> sections) implements CustomPacketPayload {

    public static final Type<ClientboundHubOpenPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "hub_open"));

    public static final StreamCodec<ByteBuf, ClientboundHubOpenPayload> STREAM_CODEC =
            ServerboundWorldPayload.SECTION_CODEC.apply(ByteBufCodecs.list(WorldSection.values().length))
                    .map(ClientboundHubOpenPayload::new, ClientboundHubOpenPayload::sections);

    public static ClientboundHubOpenPayload of(ServerPlayer player) {
        return new ClientboundHubOpenPayload(
                Stream.of(WorldSection.values()).filter(section -> Right.of(section).has(player)).toList());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

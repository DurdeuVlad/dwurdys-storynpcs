package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.editor.world.WorldSection;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Opens one entry of the StoryNPCs screen in its form.
 *
 * @param id   empty for an entry that is still to be made, and then {@code json} is empty as well
 * @param name what the entry is called where the form does not hold a name, such as a player
 * @param catalogJson what the lists of the form offer
 * @param byItself opened by a command: over the game, not over the StoryNPCs screen
 */
public record ClientboundWorldEntryPayload(WorldSection section, String id, String name, String json, long revision,
                                           String catalogJson, boolean byItself) implements CustomPacketPayload {

    public static final Type<ClientboundWorldEntryPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "world_entry"));

    public static final StreamCodec<ByteBuf, ClientboundWorldEntryPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.of((buf, payload) -> {
                ServerboundWorldPayload.SECTION_CODEC.encode(buf, payload.section());
                MutationProtocolCodecs.ID_CODEC.encode(buf, payload.id());
                MutationProtocolCodecs.TEXT_CODEC.encode(buf, payload.name());
                MutationProtocolCodecs.JSON_CODEC.encode(buf, payload.json());
                ByteBufCodecs.VAR_LONG.encode(buf, payload.revision());
                MutationProtocolCodecs.JSON_CODEC.encode(buf, payload.catalogJson());
                buf.writeBoolean(payload.byItself());
            }, buf -> new ClientboundWorldEntryPayload(
                    ServerboundWorldPayload.SECTION_CODEC.decode(buf),
                    MutationProtocolCodecs.ID_CODEC.decode(buf),
                    MutationProtocolCodecs.TEXT_CODEC.decode(buf),
                    MutationProtocolCodecs.JSON_CODEC.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    MutationProtocolCodecs.JSON_CODEC.decode(buf),
                    buf.readBoolean())));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

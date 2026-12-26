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
 */
public record ClientboundWorldEntryPayload(WorldSection section, String id, String name, String json, long revision,
                                           String catalogJson) implements CustomPacketPayload {

    public static final Type<ClientboundWorldEntryPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "world_entry"));

    public static final StreamCodec<ByteBuf, ClientboundWorldEntryPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    ServerboundWorldPayload.SECTION_CODEC, ClientboundWorldEntryPayload::section,
                    MutationProtocolCodecs.ID_CODEC, ClientboundWorldEntryPayload::id,
                    MutationProtocolCodecs.TEXT_CODEC, ClientboundWorldEntryPayload::name,
                    MutationProtocolCodecs.JSON_CODEC, ClientboundWorldEntryPayload::json,
                    ByteBufCodecs.VAR_LONG, ClientboundWorldEntryPayload::revision,
                    MutationProtocolCodecs.JSON_CODEC, ClientboundWorldEntryPayload::catalogJson,
                    ClientboundWorldEntryPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

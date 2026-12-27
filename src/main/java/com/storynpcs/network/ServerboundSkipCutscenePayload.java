package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client → server: the player has seen enough of a cutscene.
 *
 * @param showsNone this game shows no cutscenes at all, because of its settings
 */
public record ServerboundSkipCutscenePayload(boolean showsNone) implements CustomPacketPayload {

    public static final Type<ServerboundSkipCutscenePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "skip_cutscene"));

    public static final StreamCodec<ByteBuf, ServerboundSkipCutscenePayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(ServerboundSkipCutscenePayload::new, ServerboundSkipCutscenePayload::showsNone);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

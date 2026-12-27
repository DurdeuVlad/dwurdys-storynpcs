package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client → server: the player has seen enough of a cutscene.
 *
 * @param showsNone this game shows no cutscenes at all, because of its settings
 */
public record ServerboundSkipCutscenePayload(boolean showsNone) implements CustomPacketPayload {

    public static final Type<ServerboundSkipCutscenePayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "skip_cutscene"));

    public static final StreamCodec<ByteBuf, ServerboundSkipCutscenePayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(ServerboundSkipCutscenePayload::new, ServerboundSkipCutscenePayload::showsNone);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

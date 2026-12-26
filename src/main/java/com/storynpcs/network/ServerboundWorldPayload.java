package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.editor.world.WorldSection;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Something an operator does on the StoryNPCs screen.
 *
 * @param id       the entry it is about; empty for a list or a new entry
 * @param text     the edited entry when saving, the number of an earlier version, the name of a new entry, or whom an NPC follows
 * @param revision what the server had when the entry was opened
 */
public record ServerboundWorldPayload(UUID requestId, Action action, WorldSection section, String id, String text,
                                      long revision) implements CustomPacketPayload {

    public enum Action { LIST, OPEN, CREATE, SAVE, DELETE, GO_THERE, BRING, FREEZE, RESET, FOLLOW, PLAY, STOP,
        /** The earlier versions of an entry; what one of them would change; putting it back in use. */
        VERSIONS, COMPARE, RESTORE }

    public ServerboundWorldPayload {
        id = id == null ? "" : id;
        text = text == null ? "" : text;
        revision = Math.max(0L, revision);
    }

    public static final Type<ServerboundWorldPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "world_action"));

    public static final StreamCodec<ByteBuf, Action> ACTION_CODEC =
            ByteBufCodecs.VAR_INT.map(at -> Action.values()[at], Action::ordinal);
    public static final StreamCodec<ByteBuf, WorldSection> SECTION_CODEC =
            ByteBufCodecs.VAR_INT.map(at -> WorldSection.values()[at], WorldSection::ordinal);

    public static final StreamCodec<ByteBuf, ServerboundWorldPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    MutationProtocolCodecs.UUID_CODEC, ServerboundWorldPayload::requestId,
                    ACTION_CODEC, ServerboundWorldPayload::action,
                    SECTION_CODEC, ServerboundWorldPayload::section,
                    MutationProtocolCodecs.ID_CODEC, ServerboundWorldPayload::id,
                    MutationProtocolCodecs.JSON_CODEC, ServerboundWorldPayload::text,
                    ByteBufCodecs.VAR_LONG, ServerboundWorldPayload::revision,
                    ServerboundWorldPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

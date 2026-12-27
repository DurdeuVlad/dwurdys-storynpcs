package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.runtime.party.PartyHudState.Member;
import com.storynpcs.runtime.party.PartyHudState.Reach;
import com.storynpcs.runtime.quest.QuestHudState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/** Server → client: the other members of the party, for the frames at the side of the screen. */
public record ClientboundPartyPayload(List<Member> members) implements CustomPacketPayload {

    public static final int MAX_MEMBERS = 40;

    public static final Type<ClientboundPartyPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "party"));

    private static final StreamCodec<ByteBuf, Member> MEMBER = StreamCodec.of(
            ClientboundPartyPayload::write, ClientboundPartyPayload::read);

    public static final StreamCodec<ByteBuf, ClientboundPartyPayload> STREAM_CODEC =
            MEMBER.apply(com.storynpcs.compat.net.ByteBufCodecs.list(MAX_MEMBERS))
                    .map(ClientboundPartyPayload::new, ClientboundPartyPayload::members);

    private static void write(ByteBuf raw, Member member) {
        var buf = new FriendlyByteBuf(raw);
        buf.writeUUID(member.id());
        buf.writeUtf(member.name());
        buf.writeBoolean(member.leader());
        buf.writeVarInt(member.level());
        buf.writeVarInt(member.health());
        buf.writeVarInt(member.maxHealth());
        buf.writeEnum(member.reach());
        buf.writeBoolean(member.step().isPresent());
        member.step().ifPresent(step -> {
            buf.writeComponent(step.text());
            buf.writeVarInt(step.current());
            buf.writeVarInt(step.required());
        });
    }

    private static Member read(ByteBuf raw) {
        var buf = new FriendlyByteBuf(raw);
        return new Member(buf.readUUID(), buf.readUtf(), buf.readBoolean(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readEnum(Reach.class),
                buf.readBoolean() ? Optional.of(new QuestHudState.Line(
                        buf.readComponent(), buf.readVarInt(), buf.readVarInt()))
                        : Optional.empty());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.runtime.party.PartyHudState.Member;
import com.storynpcs.runtime.party.PartyHudState.Reach;
import com.storynpcs.runtime.quest.QuestHudState;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/** Server → client: the other members of the party, for the frames at the side of the screen. */
public record ClientboundPartyPayload(List<Member> members) implements CustomPacketPayload {

    public static final int MAX_MEMBERS = 40;

    public static final Type<ClientboundPartyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "party"));

    private static final StreamCodec<RegistryFriendlyByteBuf, Member> MEMBER = StreamCodec.of(
            ClientboundPartyPayload::write, ClientboundPartyPayload::read);

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientboundPartyPayload> STREAM_CODEC =
            MEMBER.apply(net.minecraft.network.codec.ByteBufCodecs.list(MAX_MEMBERS))
                    .map(ClientboundPartyPayload::new, ClientboundPartyPayload::members);

    private static void write(RegistryFriendlyByteBuf buf, Member member) {
        UUIDUtil.STREAM_CODEC.encode(buf, member.id());
        buf.writeUtf(member.name());
        buf.writeBoolean(member.leader());
        buf.writeVarInt(member.level());
        buf.writeVarInt(member.health());
        buf.writeVarInt(member.maxHealth());
        buf.writeEnum(member.reach());
        buf.writeBoolean(member.step().isPresent());
        member.step().ifPresent(step -> {
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, step.text());
            buf.writeVarInt(step.current());
            buf.writeVarInt(step.required());
        });
    }

    private static Member read(RegistryFriendlyByteBuf buf) {
        return new Member(UUIDUtil.STREAM_CODEC.decode(buf), buf.readUtf(), buf.readBoolean(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readEnum(Reach.class),
                buf.readBoolean() ? Optional.of(new QuestHudState.Line(
                        ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt()))
                        : Optional.empty());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

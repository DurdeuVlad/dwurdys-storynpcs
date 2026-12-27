package com.storynpcs.network;

import com.storynpcs.service.CheckRoll;
import com.storynpcs.service.CheckTag;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;
import java.util.Optional;

import static com.storynpcs.domain.check.Dice.MAX_COUNT;
import static com.storynpcs.domain.check.SkillCheck.MAX_BONUSES;

/** How skill checks travel to the player. */
final class CheckCodecs {

    private static final int MAX_ANSWERS = 256;

    private static final StreamCodec<ByteBuf, Component> TEXT = ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC;

    private static final StreamCodec<ByteBuf, List<CheckTag.Part>> PARTS = StreamCodec.composite(
            TEXT, CheckTag.Part::name, ByteBufCodecs.VAR_INT, CheckTag.Part::amount, CheckTag.Part::new)
            .apply(ByteBufCodecs.list(MAX_BONUSES));

    private static final StreamCodec<ByteBuf, List<Integer>> FACES = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX_COUNT));

    private static final StreamCodec<ByteBuf, CheckTag> TAG = StreamCodec.of((buffer, tag) -> {
        TEXT.encode(buffer, tag.name());
        buffer.writeInt(tag.color());
        TEXT.encode(buffer, tag.about());
        buffer.writeByte(tag.state().ordinal());
        ByteBufCodecs.STRING_UTF8.encode(buffer, tag.dice());
        buffer.writeInt(tag.difficulty());
        buffer.writeInt(tag.bonus());
        buffer.writeInt(tag.chance());
        PARTS.encode(buffer, tag.parts());
        buffer.writeInt(tag.waitSeconds());
    }, buffer -> new CheckTag(TEXT.decode(buffer), buffer.readInt(), TEXT.decode(buffer),
            CheckTag.State.values()[buffer.readByte()], ByteBufCodecs.STRING_UTF8.decode(buffer), buffer.readInt(),
            buffer.readInt(), buffer.readInt(), PARTS.decode(buffer), buffer.readInt()));

    /** One for each answer; empty for an answer without a check. */
    static final StreamCodec<ByteBuf, List<Optional<CheckTag>>> TAGS =
            ByteBufCodecs.optional(TAG).apply(ByteBufCodecs.list(MAX_ANSWERS));

    static final StreamCodec<ByteBuf, CheckRoll> ROLL = StreamCodec.of((buffer, roll) -> {
        TEXT.encode(buffer, roll.name());
        buffer.writeInt(roll.color());
        buffer.writeInt(roll.sides());
        FACES.encode(buffer, roll.faces());
        buffer.writeInt(roll.bonus());
        PARTS.encode(buffer, roll.parts());
        buffer.writeInt(roll.difficulty());
        buffer.writeBoolean(roll.passed());
        buffer.writeBoolean(roll.decided());
    }, buffer -> new CheckRoll(TEXT.decode(buffer), buffer.readInt(), buffer.readInt(), FACES.decode(buffer),
            buffer.readInt(), PARTS.decode(buffer), buffer.readInt(), buffer.readBoolean(), buffer.readBoolean()));

    private CheckCodecs() {}
}

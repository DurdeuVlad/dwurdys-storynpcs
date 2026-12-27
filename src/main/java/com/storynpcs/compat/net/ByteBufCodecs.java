package com.storynpcs.compat.net;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/** The primitive packet codecs of Minecraft 1.20.5 and later that this mod uses. */
public final class ByteBufCodecs {

    public static final StreamCodec<ByteBuf, Boolean> BOOL =
            StreamCodec.of(ByteBuf::writeBoolean, ByteBuf::readBoolean);
    public static final StreamCodec<ByteBuf, Integer> VAR_INT = StreamCodec.of(
            (buf, value) -> new FriendlyByteBuf(buf).writeVarInt(value),
            buf -> new FriendlyByteBuf(buf).readVarInt());
    public static final StreamCodec<ByteBuf, Long> VAR_LONG = StreamCodec.of(
            (buf, value) -> new FriendlyByteBuf(buf).writeVarLong(value),
            buf -> new FriendlyByteBuf(buf).readVarLong());
    public static final StreamCodec<ByteBuf, Double> DOUBLE = StreamCodec.of(ByteBuf::writeDouble, ByteBuf::readDouble);
    public static final StreamCodec<ByteBuf, String> STRING_UTF8 = stringUtf8(FriendlyByteBuf.MAX_STRING_LENGTH);
    public static final StreamCodec<ByteBuf, Component> COMPONENT = StreamCodec.of(
            (buf, value) -> new FriendlyByteBuf(buf).writeComponent(value),
            buf -> new FriendlyByteBuf(buf).readComponent());

    public static final StreamCodec<ByteBuf, UUID> UUID = friendly(FriendlyByteBuf::writeUUID, FriendlyByteBuf::readUUID);
    public static final StreamCodec<ByteBuf, BlockPos> BLOCK_POS = StreamCodec.of(
            (buf, value) -> new FriendlyByteBuf(buf).writeBlockPos(value),
            buf -> new FriendlyByteBuf(buf).readBlockPos());
    /** A stack, which may be empty. */
    public static final StreamCodec<ByteBuf, ItemStack> ITEM_STACK = StreamCodec.of(
            (buf, value) -> new FriendlyByteBuf(buf).writeItem(value),
            buf -> new FriendlyByteBuf(buf).readItem());

    /** Written and read with the methods for whole values that the game's own buffer has. */
    public static <V> StreamCodec<ByteBuf, V> friendly(StreamCodec.Encoder<FriendlyByteBuf, V> encoder,
                                                       StreamCodec.Decoder<FriendlyByteBuf, V> decoder) {
        return StreamCodec.of((buf, value) -> encoder.encode(new FriendlyByteBuf(buf), value),
                buf -> decoder.decode(new FriendlyByteBuf(buf)));
    }

    public static StreamCodec<ByteBuf, byte[]> byteArray(int maxBytes) {
        return StreamCodec.of((buf, value) -> {
            if (value.length > maxBytes) {
                throw new EncoderException("ByteArray with size " + value.length + " is bigger than allowed " + maxBytes);
            }
            new FriendlyByteBuf(buf).writeByteArray(value);
        }, buf -> new FriendlyByteBuf(buf).readByteArray(maxBytes));
    }

    public static <V> Function<StreamCodec<ByteBuf, V>, StreamCodec<ByteBuf, List<V>>> list() {
        return list(Integer.MAX_VALUE);
    }

    public static StreamCodec<ByteBuf, String> stringUtf8(int maxChars) {
        return StreamCodec.of(
                (buf, value) -> new FriendlyByteBuf(buf).writeUtf(value, maxChars),
                buf -> new FriendlyByteBuf(buf).readUtf(maxChars));
    }

    public static <V> Function<StreamCodec<ByteBuf, V>, StreamCodec<ByteBuf, List<V>>> list(int maxSize) {
        return element -> StreamCodec.of((buf, values) -> {
            if (values.size() > maxSize) {
                throw new EncoderException(values.size() + " elements exceeded max size of: " + maxSize);
            }
            VAR_INT.encode(buf, values.size());
            for (V value : values) {
                element.encode(buf, value);
            }
        }, buf -> {
            int size = VAR_INT.decode(buf);
            if (size < 0 || size > maxSize) {
                throw new DecoderException(size + " elements exceeded max size of: " + maxSize);
            }
            List<V> values = new ArrayList<>(Math.min(size, 65_536));
            for (int i = 0; i < size; i++) {
                values.add(element.decode(buf));
            }
            return values;
        });
    }

    public static <V> StreamCodec<ByteBuf, Optional<V>> optional(StreamCodec<ByteBuf, V> codec) {
        return StreamCodec.of((buf, value) -> {
            buf.writeBoolean(value.isPresent());
            value.ifPresent(present -> codec.encode(buf, present));
        }, buf -> buf.readBoolean() ? Optional.of(codec.decode(buf)) : Optional.empty());
    }

    private ByteBufCodecs() {}
}

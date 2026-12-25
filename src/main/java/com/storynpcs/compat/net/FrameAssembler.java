package com.storynpcs.compat.net;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Cuts a packet into frames and joins them again. Minecraft 1.20.1 refuses a
 * custom packet above 32,767 bytes to the server and 1 MiB to the client, and
 * Forge does not split them; an NPC or a conversation easily passes the first
 * limit. Frames of one connection arrive in order, so no numbering is needed.
 */
public final class FrameAssembler {

    /** Below 32,767 with room for the channel id and the frame header. */
    public static final int MAX_FRAME_TO_SERVER = 30_000;
    public static final int MAX_FRAME_TO_CLIENT = 1_000_000;
    /** Largest packet any payload type allows, plus a little for its header. */
    public static final int MAX_MESSAGE = (4 << 20) + 1024;

    /** One piece of a packet; {@code last} completes it. */
    public record Frame(boolean last, byte[] data) {}

    public static List<Frame> split(ByteBuf message, int maxFrame) {
        int size = message.readableBytes();
        if (size > MAX_MESSAGE) {
            throw new IllegalArgumentException("StoryNPCs packet of " + size + " bytes is too large");
        }
        List<Frame> frames = new ArrayList<>(size / maxFrame + 1);
        do {
            byte[] data = new byte[Math.min(maxFrame, message.readableBytes())];
            message.readBytes(data);
            frames.add(new Frame(!message.isReadable(), data));
        } while (message.isReadable());
        return frames;
    }

    private ByteArrayOutputStream pending;

    /** The whole packet once its last frame is in, otherwise null. */
    public ByteBuf accept(Frame frame) {
        if (pending == null && frame.last()) {
            return Unpooled.wrappedBuffer(frame.data());
        }
        int size = (pending == null ? 0 : pending.size()) + frame.data().length;
        if (size > MAX_MESSAGE) {
            pending = null;
            throw new DecoderException("StoryNPCs packet is too large");
        }
        if (pending == null) {
            pending = new ByteArrayOutputStream(frame.data().length * 2);
        }
        pending.writeBytes(frame.data());
        if (!frame.last()) {
            return null;
        }
        byte[] whole = pending.toByteArray();
        pending = null;
        return Unpooled.wrappedBuffer(whole);
    }
}

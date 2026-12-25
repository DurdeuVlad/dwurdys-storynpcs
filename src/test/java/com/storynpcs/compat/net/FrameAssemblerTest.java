package com.storynpcs.compat.net;

import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A saved NPC can be larger than one 1.20.1 packet; it must arrive whole. */
class FrameAssemblerTest {

    @Test
    void anySizeArrivesUnchangedAndEveryFrameFitsThePacketLimit() {
        FrameAssembler assembler = new FrameAssembler();
        for (int size : new int[] {0, 1, 29_999, 30_000, 30_001, 60_000, 1_100_000}) {
            byte[] message = new byte[size];
            new Random(size).nextBytes(message);
            var frames = FrameAssembler.split(Unpooled.wrappedBuffer(message), FrameAssembler.MAX_FRAME_TO_SERVER);
            assertEquals(Math.max(1, (size + 29_999) / 30_000), frames.size());
            for (int i = 0; i < frames.size(); i++) {
                assertTrue(frames.get(i).data().length <= FrameAssembler.MAX_FRAME_TO_SERVER);
                var whole = assembler.accept(frames.get(i));
                if (i < frames.size() - 1) {
                    assertNull(whole);
                } else {
                    assertNotNull(whole);
                    assertArrayEquals(message, ByteBufUtil.getBytes(whole));
                }
            }
        }
    }

    @Test
    void aSenderThatNeverFinishesIsCutOff() {
        FrameAssembler assembler = new FrameAssembler();
        var frame = new FrameAssembler.Frame(false, new byte[1_000_000]);
        assertThrows(DecoderException.class, () -> {
            for (int i = 0; i < 10; i++) assembler.accept(frame);
        });
        assertThrows(IllegalArgumentException.class, () -> FrameAssembler.split(
                Unpooled.wrappedBuffer(new byte[FrameAssembler.MAX_MESSAGE + 1]), 1_000_000));
    }
}

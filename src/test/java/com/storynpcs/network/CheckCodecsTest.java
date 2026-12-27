package com.storynpcs.network;

import com.storynpcs.service.CheckRoll;
import com.storynpcs.service.CheckTag;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class CheckCodecsTest {

    private static final List<CheckTag.Part> PARTS = List.of(new CheckTag.Part(Component.translatable("some.skill"), 3),
            new CheckTag.Part(Component.literal("Wanted"), -2));

    @Test
    @DisplayName("What stands on the answers arrives as it was, for each answer")
    void tags() {
        for (CheckTag.State state : CheckTag.State.values()) {
            var tags = List.of(Optional.<CheckTag>empty(), Optional.of(new CheckTag(Component.literal("Charm"), 0x12AB34,
                    Component.literal("Words"), state, "2d6", CheckTag.HIDDEN, -4, 65, PARTS, 1200)));
            ByteBuf buffer = Unpooled.buffer();
            CheckCodecs.TAGS.encode(buffer, tags);
            assertThat(CheckCodecs.TAGS.decode(buffer)).isEqualTo(tags);
            assertThat(buffer.isReadable()).isFalse();
        }
    }

    @Test
    void roll() {
        var payload = new ClientboundCheckRollPayload(new CheckRoll(Component.literal("Charm"), 0xFFFFFF, 6, List.of(6, 1), 1, PARTS,
                12, false, true));
        ByteBuf buffer = Unpooled.buffer();
        ClientboundCheckRollPayload.STREAM_CODEC.encode(buffer, payload);
        assertThat(ClientboundCheckRollPayload.STREAM_CODEC.decode(buffer)).isEqualTo(payload);
        assertThat(buffer.isReadable()).isFalse();
        assertThat(payload.roll().total()).isEqualTo(8);
    }
}

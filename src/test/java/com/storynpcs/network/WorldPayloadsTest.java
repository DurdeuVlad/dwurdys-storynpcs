package com.storynpcs.network;

import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.history.TextChanges;
import com.storynpcs.network.ServerboundWorldPayload.Action;
import com.storynpcs.service.FileRestorer;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** What the StoryNPCs screen and the server send each other arrives unchanged. */
class WorldPayloadsTest {

    private static <T> void travels(StreamCodec<ByteBuf, T> codec, T payload) {
        ByteBuf wire = Unpooled.buffer();
        codec.encode(wire, payload);
        assertEquals(payload, codec.decode(wire));
        assertEquals(0, wire.readableBytes());
    }

    @Test
    @DisplayName("Every action on every kind of entry arrives")
    void actions() {
        for (Action action : Action.values()) {
            for (WorldSection section : WorldSection.values()) {
                travels(ServerboundWorldPayload.STREAM_CODEC, new ServerboundWorldPayload(
                        UUID.randomUUID(), action, section, "storynpcs:mill", "{\"name\":\"水車\"}", 7));
            }
        }
    }

    @Test
    @DisplayName("An opened entry arrives")
    void entry() {
        travels(ClientboundWorldEntryPayload.STREAM_CODEC, new ClientboundWorldEntryPayload(
                WorldSection.PLAYERS, UUID.randomUUID().toString(), "Dev", "{}", 3, "{\"entries\":{}}", true));
    }

    @Test
    @DisplayName("A comparison arrives, with a line that is far too long cut off")
    void comparison() {
        var lines = List.of(new TextChanges.Line(TextChanges.Kind.GOES, "name: 水車"),
                new TextChanges.Line(TextChanges.Kind.COMES, "x".repeat(100_000)),
                new TextChanges.Line(TextChanges.Kind.GAP, ""));
        for (FileRestorer.Difference difference : FileRestorer.Difference.values()) {
            travels(ClientboundComparisonPayload.STREAM_CODEC, new ClientboundComparisonPayload(
                    "npcs/village/mill/miller.yaml", 12, difference, lines, "y".repeat(5000)));
        }
    }
}

package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.history.TextChanges;
import com.storynpcs.service.FileRestorer;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * What restoring one version would change.
 *
 * @param problem why it cannot be restored; empty when it can
 */
public record ClientboundComparisonPayload(String file, int number, FileRestorer.Difference difference,
                                           List<TextChanges.Line> lines, String problem)
        implements CustomPacketPayload {

    /** Nobody reads a longer line in a window, and a painted map or script may have very long ones. */
    private static final int MAX_LINE = 400;
    private static final int MAX_PROBLEM = 1000;

    private static final StreamCodec<ByteBuf, TextChanges.Line> LINE_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(at -> TextChanges.Kind.values()[at], TextChanges.Kind::ordinal), TextChanges.Line::kind,
            ByteBufCodecs.stringUtf8(MAX_LINE), TextChanges.Line::text,
            TextChanges.Line::new);

    public ClientboundComparisonPayload {
        lines = lines.stream().map(line -> new TextChanges.Line(line.kind(), cut(line.text(), MAX_LINE))).toList();
        problem = problem == null ? "" : cut(problem, MAX_PROBLEM);
    }

    private static String cut(String text, int length) {
        return text.length() <= length ? text : text.substring(0, length - 3) + "...";
    }

    public static final Type<ClientboundComparisonPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "history_comparison"));

    public static final StreamCodec<ByteBuf, ClientboundComparisonPayload> STREAM_CODEC =
            MutationProtocolCodecs.editorPayload(StreamCodec.composite(
                    MutationProtocolCodecs.ID_CODEC, ClientboundComparisonPayload::file,
                    ByteBufCodecs.VAR_INT, ClientboundComparisonPayload::number,
                    ByteBufCodecs.VAR_INT.map(at -> FileRestorer.Difference.values()[at],
                            FileRestorer.Difference::ordinal), ClientboundComparisonPayload::difference,
                    LINE_CODEC.apply(ByteBufCodecs.list(TextChanges.MAX_LINES + 2)), ClientboundComparisonPayload::lines,
                    ByteBufCodecs.stringUtf8(MAX_PROBLEM), ClientboundComparisonPayload::problem,
                    ClientboundComparisonPayload::new));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

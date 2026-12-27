package com.storynpcs.network;

import io.netty.buffer.ByteBuf;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.region.RegionArea;
import net.minecraft.network.FriendlyByteBuf;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Server → client: the areas around an author who holds the region wand, to draw them. */
public record ClientboundRegionShapesPayload(List<Shape> shapes) implements CustomPacketPayload {

    public static final int MOST = 64;

    public record Shape(String name, int color, RegionArea area) {}

    public static final Type<ClientboundRegionShapesPayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "region_shapes"));

    public static final StreamCodec<ByteBuf, ClientboundRegionShapesPayload> STREAM_CODEC =
            StreamCodec.of((raw, payload) -> new FriendlyByteBuf(raw).writeCollection(payload.shapes, (out, shape) -> {
                out.writeUtf(shape.name);
                out.writeInt(shape.color);
                RegionArea area = shape.area;
                for (int corner : new int[] {area.x1(), area.y1(), area.z1(), area.x2(), area.y2(), area.z2()}) {
                    out.writeInt(corner);
                }
            }), raw -> new ClientboundRegionShapesPayload(new FriendlyByteBuf(raw).readList(in ->
                    new Shape(in.readUtf(), in.readInt(), new RegionArea(in.readInt(), in.readInt(), in.readInt(),
                            in.readInt(), in.readInt(), in.readInt())))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

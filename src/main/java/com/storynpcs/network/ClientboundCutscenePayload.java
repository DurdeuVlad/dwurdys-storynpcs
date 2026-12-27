package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.creator.scene.CameraShot;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client: see a scene through its camera from now on.
 *
 * @param shots   without any, the camera lets go at once
 * @param targets the entity that each shot follows; -1 for none
 * @param passed  ticks since the scene began
 * @param length  ticks from the beginning until the camera lets go
 */
public record ClientboundCutscenePayload(List<CameraShot> shots, List<Integer> targets, int passed, int length,
                                         boolean skippable, boolean bars, boolean fade) implements CustomPacketPayload {

    public static final Type<ClientboundCutscenePayload> TYPE =
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "cutscene"));

    public static final StreamCodec<ByteBuf, ClientboundCutscenePayload> STREAM_CODEC =
            ByteBufCodecs.friendly(ClientboundCutscenePayload::write, ClientboundCutscenePayload::read);

    public static ClientboundCutscenePayload stop() {
        return new ClientboundCutscenePayload(List.of(), List.of(), 0, 0, false, false, true);
    }

    private static void write(FriendlyByteBuf buffer, ClientboundCutscenePayload payload) {
        buffer.writeVarInt(payload.shots.size());
        for (int i = 0; i < payload.shots.size(); i++) {
            CameraShot shot = payload.shots.get(i);
            buffer.writeDouble(shot.atSeconds());
            buffer.writeDouble(shot.x());
            buffer.writeDouble(shot.y());
            buffer.writeDouble(shot.z());
            buffer.writeFloat(shot.yaw());
            buffer.writeFloat(shot.pitch());
            buffer.writeUtf(shot.lookAt());
            buffer.writeEnum(shot.move());
            buffer.writeUtf(shot.text(), CameraShot.MAX_TEXT);
            buffer.writeInt(payload.targets.get(i));
        }
        buffer.writeVarInt(payload.passed);
        buffer.writeVarInt(payload.length);
        buffer.writeBoolean(payload.skippable);
        buffer.writeBoolean(payload.bars);
        buffer.writeBoolean(payload.fade);
    }

    private static ClientboundCutscenePayload read(FriendlyByteBuf buffer) {
        int size = buffer.readVarInt();
        List<CameraShot> shots = new ArrayList<>();
        List<Integer> targets = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            shots.add(new CameraShot(buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
                    buffer.readFloat(), buffer.readFloat(), buffer.readUtf(), buffer.readEnum(CameraShot.Move.class),
                    buffer.readUtf(CameraShot.MAX_TEXT)));
            targets.add(buffer.readInt());
        }
        return new ClientboundCutscenePayload(shots, targets, buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(),
                buffer.readBoolean(), buffer.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

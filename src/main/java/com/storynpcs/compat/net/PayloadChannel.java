package com.storynpcs.compat.net;

import com.storynpcs.StoryNpcs;
import com.storynpcs.network.StoryNpcsNetwork;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.util.AttributeKey;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Carries this mod's packets over one Forge channel. Each packet travels as
 * its name and body, cut into frames by {@link FrameAssembler}. The tables
 * below are filled once while the mod loads and only read afterwards.
 */
public final class PayloadChannel {

    private record Entry<T extends CustomPacketPayload>(
            StreamCodec<? super ByteBuf, T> codec,
            BiConsumer<T, PayloadRegistrar.Context> handler,
            boolean toServer) {

        void encode(ByteBuf buf, CustomPacketPayload payload) {
            @SuppressWarnings("unchecked") T typed = (T) payload;
            codec.encode(buf, typed);
        }

        void handle(ByteBuf buf, PayloadRegistrar.Context context) {
            handler.accept(codec.decode(buf), context);
        }
    }

    private static final Map<ResourceLocation, Entry<?>> ENTRIES = new HashMap<>();
    private static final AttributeKey<FrameAssembler> ASSEMBLER =
            AttributeKey.valueOf(StoryNpcs.MOD_ID + ":frame_assembler");
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(StoryNpcs.MOD_ID, "main"), () -> StoryNpcsNetwork.VERSION,
            StoryNpcsNetwork.VERSION::equals, StoryNpcsNetwork.VERSION::equals);

    private PayloadChannel() {}

    /** Opens the channel; both sides must run the same {@link StoryNpcsNetwork#VERSION}. */
    public static void open(Consumer<PayloadRegistrar> packets) {
        CHANNEL.registerMessage(0, FrameAssembler.Frame.class,
                PayloadChannel::writeFrame, PayloadChannel::readFrame, PayloadChannel::onFrame);
        packets.accept(new PayloadRegistrar());
    }

    static <T extends CustomPacketPayload> void register(
            CustomPacketPayload.Type<T> type, StreamCodec<? super ByteBuf, T> codec,
            BiConsumer<T, PayloadRegistrar.Context> handler, boolean toServer) {
        if (ENTRIES.put(type.id(), new Entry<>(codec, handler, toServer)) != null) {
            throw new IllegalStateException("Packet registered twice: " + type.id());
        }
    }

    static boolean canReceive(ServerPlayer player) {
        return player.connection != null && CHANNEL.isRemotePresent(player.connection.connection);
    }

    static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        // Test players have no connection of their own.
        if (player.connection == null) return;
        Connection connection = player.connection.connection;
        send(payload, false, FrameAssembler.MAX_FRAME_TO_CLIENT,
                frame -> CHANNEL.sendTo(frame, connection, NetworkDirection.PLAY_TO_CLIENT));
    }

    static void sendToServer(CustomPacketPayload payload) {
        send(payload, true, FrameAssembler.MAX_FRAME_TO_SERVER, frame -> CHANNEL.sendToServer(frame));
    }

    private static void send(CustomPacketPayload payload, boolean toServer, int maxFrame,
                             Consumer<FrameAssembler.Frame> out) {
        ResourceLocation id = payload.type().id();
        Entry<?> entry = ENTRIES.get(id);
        if (entry == null || entry.toServer() != toServer) {
            throw new IllegalStateException("Packet " + id + " cannot be sent this way");
        }
        ByteBuf buf = Unpooled.buffer();
        try {
            new FriendlyByteBuf(buf).writeResourceLocation(id);
            entry.encode(buf, payload);
            FrameAssembler.split(buf, maxFrame).forEach(out);
        } finally {
            buf.release();
        }
    }

    private static void writeFrame(FrameAssembler.Frame frame, FriendlyByteBuf buf) {
        buf.writeBoolean(frame.last());
        buf.writeBytes(frame.data());
    }

    private static FrameAssembler.Frame readFrame(FriendlyByteBuf buf) {
        boolean last = buf.readBoolean();
        byte[] data = new byte[buf.readableBytes()];
        buf.readBytes(data);
        return new FrameAssembler.Frame(last, data);
    }

    /** Runs on the network thread, where the frames of a connection stay in order. */
    private static void onFrame(FrameAssembler.Frame frame, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
        var slot = context.getNetworkManager().channel().attr(ASSEMBLER);
        FrameAssembler assembler = slot.get();
        if (assembler == null) {
            assembler = new FrameAssembler();
            slot.set(assembler);
        }
        ByteBuf message = assembler.accept(frame);
        if (message == null) return;
        ResourceLocation id = new FriendlyByteBuf(message).readResourceLocation();
        Entry<?> entry = ENTRIES.get(id);
        boolean toServer = context.getDirection() == NetworkDirection.PLAY_TO_SERVER;
        if (entry == null || entry.toServer() != toServer) {
            throw new DecoderException("Unexpected StoryNPCs packet " + id);
        }
        entry.handle(message, new PayloadRegistrar.Context() {
            @Override
            public Player player() {
                return toServer ? context.getSender() : ClientPlayer.get();
            }

            @Override
            public void enqueueWork(Runnable work) {
                context.enqueueWork(() -> {
                    try {
                        work.run();
                    } catch (RuntimeException e) {
                        // Forge keeps it to itself, and only the missing effect would be seen.
                        StoryNpcs.LOGGER.error("The packet {} could not be handled", id, e);
                        throw e;
                    }
                });
            }
        });
    }

    /** Loaded only in the game of a player. */
    private static final class ClientPlayer {
        static Player get() { return net.minecraft.client.Minecraft.getInstance().player; }
    }
}

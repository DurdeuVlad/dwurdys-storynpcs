package com.storynpcs.lite.skin;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.papermc.paper.network.ChannelInitializeListenerHolder;
import net.kyori.adventure.key.Key;

import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

/**
 * Hands out the skins on the port of the game itself, because many hosts give a server no other.
 * What a connection starts with tells a download from a player.
 */
final class PackHost {
    private static final Key NAME = Key.key("storynpcs", "skins");
    private static final int LONGEST_REQUEST = 8192;

    private PackHost() {}

    static void open(Supplier<SkinPack> pack) {
        ChannelInitializeListenerHolder.addListener(NAME, channel -> greet(channel, pack));
    }

    static void close() { ChannelInitializeListenerHolder.removeListener(NAME); }

    static String path(SkinPack pack) { return "/storynpcs/" + pack.sha1() + ".zip"; }

    private static void greet(Channel channel, Supplier<SkinPack> pack) {
        channel.pipeline().addFirst("storynpcs-skins", new Door(pack));
    }

    /** Looks at the first bytes and steps aside for a player. */
    private static final class Door extends ChannelInboundHandlerAdapter {
        private static final byte[] DOWNLOAD = "GET ".getBytes(StandardCharsets.US_ASCII);

        private final Supplier<SkinPack> pack;
        private ByteBuf read;

        Door(Supplier<SkinPack> pack) { this.pack = pack; }

        @Override public void channelRead(ChannelHandlerContext context, Object message) {
            if (!(message instanceof ByteBuf bytes)) {
                context.fireChannelRead(message);
                return;
            }
            read = read == null ? bytes : Unpooled.wrappedBuffer(read, bytes);
            for (int i = 0; i < Math.min(DOWNLOAD.length, read.readableBytes()); i++) {
                if (read.getByte(read.readerIndex() + i) != DOWNLOAD[i]) {
                    ByteBuf all = read;
                    read = null;
                    context.pipeline().remove(this);
                    context.fireChannelRead(all);
                    return;
                }
            }
            if (read.readableBytes() < DOWNLOAD.length) return;
            if (read.readableBytes() > LONGEST_REQUEST) {
                context.close();
                return;
            }
            String request = read.toString(StandardCharsets.US_ASCII);
            if (request.contains("\r\n\r\n")) answer(context, request.split(" ", 3)[1]);
        }

        private void answer(ChannelHandlerContext context, String wanted) {
            SkinPack skins = pack.get();
            boolean known = skins != null && wanted.equals(path(skins));
            byte[] content = known ? skins.zip() : new byte[0];
            String head = "HTTP/1.1 " + (known ? "200 OK" : "404 Not Found") + "\r\nContent-Type: application/zip"
                    + "\r\nContent-Length: " + content.length + "\r\nConnection: close\r\n\r\n";
            context.writeAndFlush(Unpooled.wrappedBuffer(head.getBytes(StandardCharsets.US_ASCII), content))
                    .addListener(ChannelFutureListener.CLOSE);
        }

        @Override public void handlerRemoved(ChannelHandlerContext context) {
            if (read != null) read.release();
            read = null;
        }
    }
}

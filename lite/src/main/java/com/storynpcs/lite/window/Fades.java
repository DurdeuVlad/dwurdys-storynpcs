package com.storynpcs.lite.window;

import com.storynpcs.network.ClientboundFadePayload;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Color;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

/** Lets everything go black and clear up again, for one player each. */
final class Fades {
    private static final Color BLACK = Color.fromARGB(0xFF000000);
    private static final Color CLEAR = Color.fromARGB(0);
    /** So large and so close that it covers every view, however wide. */
    private static final float SIZE = 8;
    private static final float AWAY = 0.12F;

    private static final class Shown {
        final Pane pane;
        final ClientboundFadePayload fade;
        final int since;

        Shown(Pane pane, ClientboundFadePayload fade, int since) {
            this.pane = pane;
            this.fade = fade;
            this.since = since;
        }
    }

    private final Map<UUID, Shown> shown = new HashMap<>();

    /** @param on what the player looks out of: themselves, or the camera of a scene */
    void start(ServerPlayer player, ClientboundFadePayload fade, int on, Vec3 at, int... alsoRide) {
        Shown before = shown.remove(player.getUUID());
        Pane pane = Pane.rectangle(player, fade.toBlack() > 0 ? CLEAR : BLACK, SIZE, SIZE, 0, 0, AWAY);
        List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>(pane.appear(at));
        packets.add(Riders.of(on, IntStream.concat(IntStream.of(alsoRide), IntStream.of(pane.id())).toArray()));
        if (before != null) packets.add(new ClientboundRemoveEntitiesPacket(before.pane.id()));
        player.connection.send(new ClientboundBundlePacket(packets));
        shown.put(player.getUUID(), new Shown(pane, fade, player.level().getServer().getTickCount()));
    }

    /** The number of what is before the eyes of a player now, for those who send again what rides there. */
    int[] now(ServerPlayer player) {
        Shown now = shown.get(player.getUUID());
        return now == null ? new int[0] : new int[] {now.pane.id()};
    }

    void tick(ServerPlayer player) {
        Shown now = shown.get(player.getUUID());
        if (now == null) return;
        int passed = player.level().getServer().getTickCount() - now.since;
        ClientboundFadePayload fade = now.fade;
        // A tick after it came, because a client begins to change only what it has drawn already.
        if (passed == 1 && fade.toBlack() > 0) player.connection.send(now.pane.turn(BLACK, Math.max(1, fade.toBlack() - 1)));
        if (passed == Math.max(2, fade.toBlack() + fade.black())) player.connection.send(now.pane.turn(CLEAR, fade.clearing()));
        if (passed >= fade.toBlack() + fade.black() + fade.clearing() + 2) take(player);
    }

    void take(ServerPlayer player) {
        Shown now = shown.remove(player.getUUID());
        if (now != null) player.connection.send(new ClientboundRemoveEntitiesPacket(now.pane.id()));
    }

    void forget(ServerPlayer player) { shown.remove(player.getUUID()); }
}

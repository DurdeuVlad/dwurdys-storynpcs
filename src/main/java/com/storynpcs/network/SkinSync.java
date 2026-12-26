package com.storynpcs.network;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.skin.SkinStore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Brings the painted skins of a world to its players. A client asks for a skin
 * when it first sees somebody wear it. Whoever has asked gets the new picture
 * as soon as the skin changes. Server thread only.
 */
public final class SkinSync {

    /** A world with more skins in view than this is not a world but somebody asking for random names. */
    private static final int MAX_PER_PLAYER = 10_000;

    private final SkinStore store;
    private final Map<UUID, Set<NamespacedId>> asked = new HashMap<>();

    public SkinSync(SkinStore store) { this.store = store; }

    public SkinStore store() { return store; }

    void requested(ServerPlayer player, String name) {
        NamespacedId id = NamespacedId.parse(name).orElse(null);
        if (id == null) return;
        Set<NamespacedId> has = asked.computeIfAbsent(player.getUUID(), key -> new HashSet<>());
        // Every skin is sent once and then kept up to date, so asking again would only cost traffic.
        if (has.size() < MAX_PER_PLAYER && has.add(id)) PacketDistributor.sendToPlayer(player, packet(id));
    }

    /** A skin was saved: everybody who wears it in somebody's view changes clothes. */
    void changed(MinecraftServer server, NamespacedId id) {
        if (server == null) return;
        ClientboundSkinPayload packet = null;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!asked.getOrDefault(player.getUUID(), Set.of()).contains(id)) continue;
            if (packet == null) packet = packet(id);
            PacketDistributor.sendToPlayer(player, packet);
        }
    }

    /** Looks for pictures that were changed by hand. */
    public void refresh(MinecraftServer server) {
        for (NamespacedId id : store.refresh()) changed(server, id);
    }

    public void forget(UUID player) { asked.remove(player); }

    private ClientboundSkinPayload packet(NamespacedId id) {
        return new ClientboundSkinPayload(id.toString(), store.read(id).orElse(new byte[0]));
    }
}

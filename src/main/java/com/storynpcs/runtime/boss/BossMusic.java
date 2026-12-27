package com.storynpcs.runtime.boss;

import com.storynpcs.network.ClientboundFightMusicPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/** The music of a boss fight or a world event, for everybody in the arena, also those who only watch. */
public final class BossMusic {

    private final boolean event;
    private String playing = "";
    private final Set<ServerPlayer> listeners = new HashSet<>();

    /** @param event whether it belongs to an event; the music of a boss goes before it */
    public BossMusic(boolean event) { this.event = event; }

    /** @param sound a sound of the game or of a resource pack; blank or {@code none} for silence */
    public void play(@Nullable String sound) {
        String next = sound == null || sound.equals("none") ? "" : sound;
        if (next.equals(playing)) return;
        playing = next;
        for (ServerPlayer listener : listeners) send(listener, playing);
        if (playing.isEmpty()) listeners.clear();
    }

    public void tick(ServerLevel level, Predicate<ServerPlayer> isThere) {
        if (playing.isEmpty()) return;
        for (ServerPlayer player : level.players()) {
            if (isThere.test(player) && listeners.add(player)) send(player, playing);
        }
        listeners.removeIf(player -> {
            // Whoever died is a new player object afterwards.
            if (!player.isRemoved() && player.level() == level && isThere.test(player)) return false;
            ServerPlayer now = level.getServer().getPlayerList().getPlayer(player.getUUID());
            if (now != null) send(now, "");
            return true;
        });
    }

    public void stop() { play(""); }

    private void send(ServerPlayer player, String sound) {
        if (player.connection != null && player.connection.hasChannel(ClientboundFightMusicPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new ClientboundFightMusicPayload(sound, event));
        }
    }
}

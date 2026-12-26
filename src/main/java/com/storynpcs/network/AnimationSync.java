package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.NpcAnimationSerde;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the animations of the world known to every client, which draws them by
 * itself: an NPC then only has to say which one it plays.
 */
public final class AnimationSync {

    /** Well inside the 1 MiB that a payload to a client may have. */
    private static final int MAX_CHARS = 400_000;

    private final StoryNpcs mod;
    private long sentChanges;

    public AnimationSync(StoryNpcs mod) { this.mod = mod; }

    /** Whichever way an animation was changed, all players have it one tick later. */
    public void tick(MinecraftServer server) {
        long changes = mod.getRegistry().getAnimationChanges();
        if (changes == sentChanges) return;
        sentChanges = changes;
        List<ClientboundAnimationsPayload> parts = parts();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) send(player, parts);
    }

    public void sendTo(ServerPlayer player) { send(player, parts()); }

    private static void send(ServerPlayer player, List<ClientboundAnimationsPayload> parts) {
        // Stand-ins that other mods put in the player list have no client to tell.
        if (!player.connection.hasChannel(ClientboundAnimationsPayload.TYPE)) return;
        for (ClientboundAnimationsPayload part : parts) PacketDistributor.sendToPlayer(player, part);
    }

    private List<ClientboundAnimationsPayload> parts() {
        List<ClientboundAnimationsPayload> parts = new ArrayList<>();
        List<ClientboundAnimationsPayload.Entry> part = new ArrayList<>();
        int chars = 0;
        for (NpcAnimation animation : mod.getRegistry().getAllAnimations()) {
            String json = NpcAnimationSerde.toJson(animation);
            if (!part.isEmpty() && (chars + json.length() > MAX_CHARS
                    || part.size() == ClientboundAnimationsPayload.MAX_ENTRIES)) {
                parts.add(new ClientboundAnimationsPayload(parts.isEmpty(), part));
                part = new ArrayList<>();
                chars = 0;
            }
            part.add(new ClientboundAnimationsPayload.Entry(json,
                    mod.getApplicationService().currentRevision("animation", animation.getId())));
            chars += json.length();
        }
        // Also when there are none: the client may still have some that were deleted.
        if (!part.isEmpty() || parts.isEmpty()) parts.add(new ClientboundAnimationsPayload(parts.isEmpty(), part));
        return parts;
    }
}

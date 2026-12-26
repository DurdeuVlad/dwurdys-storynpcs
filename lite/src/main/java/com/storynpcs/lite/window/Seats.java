package com.storynpcs.lite.window;

import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.lite.entity.Viewers;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Lets NPCs sit down. A client bends the legs of a human only on something they ride, so it gets
 * an item display without an item below them, which nobody sees and the server knows nothing of.
 */
final class Seats {
    private record Seat(int id, Vec3 at, long body) {}

    private final Map<Integer, Seat> seats = new HashMap<>();

    void clear() { seats.clear(); }

    void tick(ServerPlayer player, Map<Integer, StoryNpcEntity> near) {
        for (Iterator<Map.Entry<Integer, Seat>> all = seats.entrySet().iterator(); all.hasNext(); ) {
            var old = all.next();
            StoryNpcEntity npc = near.get(old.getKey());
            Seat seat = old.getValue();
            if (npc != null && npc.sitsDown() && Viewers.body(npc) == seat.body() && npc.position().equals(seat.at())) continue;
            player.connection.send(new ClientboundRemoveEntitiesPacket(seat.id()));
            // The client leaves somebody who gets up beside the seat.
            if (npc != null) player.connection.send(ClientboundEntityPositionSyncPacket.of(npc));
            all.remove();
        }
        for (StoryNpcEntity npc : near.values()) {
            if (seats.containsKey(npc.getId()) || !npc.sitsDown()) continue;
            int id = Entity.nextEntityId();
            player.connection.send(new ClientboundAddEntityPacket(id, UUID.randomUUID(), npc.getX(), npc.getY(), npc.getZ(),
                    0, npc.getYRot(), EntityType.ITEM_DISPLAY, 0, Vec3.ZERO, 0));
            player.connection.send(Riders.of(id, npc.getId()));
            seats.put(npc.getId(), new Seat(id, npc.position(), Viewers.body(npc)));
        }
    }
}

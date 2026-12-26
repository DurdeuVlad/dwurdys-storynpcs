package com.storynpcs.lite.entity;

import com.storynpcs.entity.StoryNpcEntity;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Lets every client see the mod's entities in their {@link Disguise}. */
public final class Viewers {
    private static final String HANDLER = "storynpcs-lite";
    private static final Map<Integer, Disguise.Wearer> SEEN = new ConcurrentHashMap<>();

    private Viewers() {}

    static <E extends Entity & Disguise.Wearer> Packet<ClientGamePacketListener> add(E entity, ServerEntity tracker) {
        SEEN.put(entity.getId(), entity);
        var at = entity.trackingPosition();
        return new ClientboundAddEntityPacket(entity.getId(), entity.getUUID(), at.x(), at.y(), at.z(),
                tracker.getLastSentXRot(), tracker.getLastSentYRot(), entity.disguise().type(), 0,
                tracker.getLastSentMovement(), tracker.getLastSentYHeadRot());
    }

    /** The NPCs a player has in sight. */
    public static List<StoryNpcEntity> near(ServerPlayer player) {
        List<StoryNpcEntity> near = new ArrayList<>();
        for (Disguise.Wearer wearer : SEEN.values()) {
            if (!(wearer instanceof StoryNpcEntity npc) || npc.level() != player.level()) continue;
            var tracked = tracked(npc);
            if (tracked != null && tracked.seenBy.contains(player.connection)) near.add(npc);
        }
        return near;
    }

    /** Another number each time its body is sent anew, because what rode on the old one is off then. */
    public static long body(StoryNpcEntity npc) { return npc.disguise().type().hashCode(); }

    static void forget(Entity entity) { SEEN.remove(entity.getId(), entity); }

    private static ChunkMap.TrackedEntity tracked(Entity entity) {
        return entity.level() instanceof ServerLevel level
                ? level.getChunkSource().chunkMap.entityMap.get(entity.getId()) : null;
    }

    /** Takes it away from everybody who sees it and shows it again, for another kind of body. */
    static void showAnew(Entity entity) {
        var tracked = tracked(entity);
        if (tracked == null) return;
        for (ServerPlayerConnection viewer : List.copyOf(tracked.seenBy)) {
            tracked.removePlayer(viewer.getPlayer());
            tracked.updatePlayer(viewer.getPlayer());
        }
    }

    /** Sends everybody who sees it how it looks now. */
    static <E extends Entity & Disguise.Wearer> void refresh(E entity) {
        var tracked = tracked(entity);
        if (tracked == null) return;
        var changed = entity.getEntityData().getNonDefaultValues();
        var data = new ClientboundSetEntityDataPacket(entity.getId(),
                with(entity.disguise(), changed == null ? List.of() : changed));
        for (ServerPlayerConnection viewer : tracked.seenBy) {
            viewer.send(data);
            if (entity.disguise().scale() > 0) viewer.send(scale(entity.getId(), entity.disguise()));
        }
    }

    /** Asks again who may see an entity: Paper itself only asks when somebody comes near. */
    public static void recheck(Entity entity) {
        var tracked = tracked(entity);
        if (tracked == null) return;
        for (ServerPlayer player : ((ServerLevel) entity.level()).players()) tracked.updatePlayer(player);
    }

    // ---- on the way out ----

    public static void watch(ServerPlayer player) {
        Channel channel = player.connection.connection.channel;
        channel.eventLoop().execute(() -> {
            if (channel.isActive() && channel.pipeline().get(HANDLER) == null
                    && channel.pipeline().get("packet_handler") != null) {
                channel.pipeline().addBefore("packet_handler", HANDLER, new Rewriter());
            }
        });
    }

    public static void unwatch(ServerPlayer player) {
        Channel channel = player.connection.connection.channel;
        channel.eventLoop().execute(() -> {
            if (channel.pipeline().get(HANDLER) != null) channel.pipeline().remove(HANDLER);
        });
    }

    private static final class Rewriter extends ChannelOutboundHandlerAdapter {
        @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
            Object sent = message;
            if (message instanceof BundlePacket<?> bundle) {
                List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
                boolean changed = false;
                for (var packet : bundle.subPackets()) changed |= rewrite(packet, packets);
                if (changed) sent = new ClientboundBundlePacket(packets);
            } else if (message instanceof ClientboundAddEntityPacket || message instanceof ClientboundSetEntityDataPacket
                    || message instanceof ClientboundUpdateAttributesPacket) {
                List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
                if (rewrite((Packet<?>) message, packets)) {
                    sent = packets.size() == 1 ? packets.get(0) : new ClientboundBundlePacket(packets);
                }
            }
            super.write(context, sent, promise);
        }
    }

    /** Adds what goes out in place of a packet; true when that is something else. */
    @SuppressWarnings("unchecked")
    private static boolean rewrite(Packet<?> packet, List<Packet<? super ClientGamePacketListener>> out) {
        Disguise worn = switch (packet) {
            case ClientboundAddEntityPacket add -> worn(add.getId());
            case ClientboundSetEntityDataPacket data -> worn(data.id());
            case ClientboundUpdateAttributesPacket attributes -> worn(attributes.getEntityId());
            default -> null;
        };
        if (worn == null) {
            out.add((Packet<? super ClientGamePacketListener>) packet);
            return false;
        }
        switch (packet) {
            case ClientboundAddEntityPacket add -> {
                out.add(add);
                if (!worn.data().isEmpty()) out.add(new ClientboundSetEntityDataPacket(add.getId(), worn.data()));
                if (worn.scale() > 0) out.add(scale(add.getId(), worn));
            }
            case ClientboundSetEntityDataPacket data -> out.add(
                    new ClientboundSetEntityDataPacket(data.id(), with(worn, data.packedItems())));
            case ClientboundUpdateAttributesPacket attributes -> {
                out.add(attributes);
                if (worn.scale() > 0) out.add(scale(attributes.getEntityId(), worn));
            }
            default -> throw new IllegalStateException();
        }
        return true;
    }

    private static Disguise worn(int id) {
        Disguise.Wearer wearer = SEEN.get(id);
        return wearer == null ? null : wearer.disguise();
    }

    private static List<net.minecraft.network.syncher.SynchedEntityData.DataValue<?>> with(
            Disguise worn, List<net.minecraft.network.syncher.SynchedEntityData.DataValue<?>> data) {
        List<net.minecraft.network.syncher.SynchedEntityData.DataValue<?>> result = new ArrayList<>(worn.data());
        for (var value : data) if (worn.keeps(value.id())) result.add(value);
        return result;
    }

    private static ClientboundUpdateAttributesPacket scale(int id, Disguise worn) {
        var scale = new AttributeInstance(Attributes.SCALE, changed -> {});
        scale.setBaseValue(worn.scale());
        return new ClientboundUpdateAttributesPacket(id, List.of(scale));
    }
}

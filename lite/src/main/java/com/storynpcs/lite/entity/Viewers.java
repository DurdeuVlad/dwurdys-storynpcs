package com.storynpcs.lite.entity;

import com.mojang.datafixers.util.Pair;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.site.SitePackets;
import com.storynpcs.runtime.site.SiteSight;
import com.storynpcs.runtime.site.SiteView;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/** Lets every client see the mod's entities in their {@link Disguise}. */
public final class Viewers {
    private static final String HANDLER = "storynpcs-lite";
    private static final Map<Integer, Disguise.Wearer> SEEN = new ConcurrentHashMap<>();

    /** On their way to somebody who sees another block there, and right all the same. */
    private static final Set<Packet<?>> PAST = Collections.newSetFromMap(Collections.synchronizedMap(new IdentityHashMap<>()));

    private Viewers() {}

    /** Sends what belongs to a look, which would be held back or changed if it came from the world. */
    public static void sendPast(ServerPlayer player, Packet<?> packet) {
        if (!player.connection.connection.channel.isActive()) return;
        PAST.add(packet);
        player.connection.connection.send(packet);
    }

    /** The same for packets that a client takes over in one go. */
    public static void sendPast(ServerPlayer player, List<Packet<? super ClientGamePacketListener>> packets) {
        if (packets.isEmpty() || !player.connection.connection.channel.isActive()) return;
        PAST.addAll(packets);
        player.connection.connection.send(new ClientboundBundlePacket(packets));
    }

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

    public static boolean sees(ServerPlayer player, Entity entity) {
        var tracked = tracked(entity);
        return tracked != null && tracked.seenBy.contains(player.connection);
    }

    /** The name plate above an NPC, line by line. Clients hide it while something rides on the NPC. */
    public static List<Component> plate(StoryNpcEntity npc) { return Looks.plate(npc); }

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

    static void send(Entity entity, Packet<ClientGamePacketListener> packet) {
        var tracked = tracked(entity);
        if (tracked != null) for (ServerPlayerConnection viewer : tracked.seenBy) viewer.send(packet);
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

    /** Sends one player how all NPCs in sight look, because that client can show something else now. */
    public static void refreshFor(ServerPlayer player) {
        for (StoryNpcEntity npc : near(player)) {
            player.connection.send(new ClientboundSetEntityDataPacket(npc.getId(), npc.disguise().data()));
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
                channel.pipeline().addBefore("packet_handler", HANDLER, new Rewriter(player.getUUID()));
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
        private final UUID player;
        private final Map<Integer, Shown> shown = new HashMap<>();

        Rewriter(UUID player) { this.player = player; }

        @Override public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
            List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
            Object sent = message;
            if (message instanceof BundlePacket<?> bundle) {
                boolean changed = false;
                for (var packet : bundle.subPackets()) changed |= rewrite(packet, packets);
                if (changed) sent = new ClientboundBundlePacket(packets);
            } else if (message instanceof Packet<?> packet && rewrite(packet, packets)) {
                sent = packets.size() == 1 ? packets.get(0) : new ClientboundBundlePacket(packets);
            }
            super.write(context, sent, promise);
        }

        /** Adds what goes out in place of a packet; true when that is something else. */
        @SuppressWarnings("unchecked")
        private boolean rewrite(Packet<?> packet, List<Packet<? super ClientGamePacketListener>> out) {
            switch (packet) {
                case ClientboundAddEntityPacket add when worn(add.getId()) instanceof Disguise worn -> {
                    var now = shown.compute(add.getId(), (id, before) -> new Shown());
                    out.add(add);
                    if (!worn.data().isEmpty()) now.tell(add.getId(), forClient(worn.data(), player), out);
                    if (worn.scale() > 0) out.add(scale(add.getId(), worn));
                    return true;
                }
                case ClientboundSetEntityDataPacket data when worn(data.id()) instanceof Disguise worn -> {
                    shown.computeIfAbsent(data.id(), id -> new Shown())
                            .tell(data.id(), forClient(with(worn, data.packedItems()), player), out);
                    return true;
                }
                case ClientboundUpdateAttributesPacket attributes when worn(attributes.getEntityId()) instanceof Disguise worn -> {
                    out.add(attributes);
                    if (worn.scale() > 0) out.add(scale(attributes.getEntityId(), worn));
                    return true;
                }
                case ClientboundSetEquipmentPacket equipment when shown.get(equipment.getEntity()) instanceof Shown now ->
                        equipment.getSlots().forEach(slot -> now.wears(slot.getFirst(), slot.getSecond()));
                case ClientboundRemoveEntitiesPacket gone -> gone.getEntityIds().forEach((int id) -> shown.remove(id));
                case ClientboundRespawnPacket elsewhere -> shown.clear();
                default -> {
                    SiteView view = SiteSight.ofPlayer(player);
                    if (PAST.remove(packet) || view == null) break;
                    Packet<?> seen = SitePackets.seenBy(view, packet);
                    if (seen != null) out.add((Packet<? super ClientGamePacketListener>) seen);
                    if (packet instanceof ClientboundSectionBlocksUpdatePacket many) putBack(view, many, out);
                    return seen != packet || out.size() > 1;
                }
            }
            out.add((Packet<? super ClientGamePacketListener>) packet);
            return false;
        }
    }

    /** Many blocks of the world changed at once: those which the player sees otherwise become again what they were. */
    private static void putBack(SiteView view, ClientboundSectionBlocksUpdatePacket changed, List<Packet<? super ClientGamePacketListener>> out) {
        changed.runUpdates((pos, state) -> {
            BlockState seen = view.at(pos);
            if (seen != null && seen != state) out.add(new ClientboundBlockUpdatePacket(pos.immutable(), seen));
        });
    }

    /**
     * What one client knows of one NPC. For players with a game before 1.21.9 ViaBackwards builds an NPC anew
     * whenever its skin arrives, and then translates the items it wears a second time: the player sees other
     * items, or is thrown out of the server. So a skin only goes out when it is another one, with empty hands.
     */
    private static final class Shown {
        private final Map<EquipmentSlot, ItemStack> worn = new EnumMap<>(EquipmentSlot.class);
        private Object skin;

        void wears(EquipmentSlot slot, ItemStack item) {
            if (item.isEmpty()) worn.remove(slot);
            else worn.put(slot, item);
        }

        void tell(int id, List<DataValue<?>> data, List<Packet<? super ClientGamePacketListener>> out) {
            Object now = data.stream().filter(Looks::isSkin).<Object>map(DataValue::value).findFirst().orElse(null);
            if (now == null || now.equals(skin)) {
                out.add(new ClientboundSetEntityDataPacket(id, data.stream().filter(value -> !Looks.isSkin(value)).toList()));
                return;
            }
            skin = now;
            if (!worn.isEmpty()) out.add(equipment(id, item -> ItemStack.EMPTY));
            out.add(new ClientboundSetEntityDataPacket(id, data));
            if (!worn.isEmpty()) out.add(equipment(id, item -> item));
        }

        private ClientboundSetEquipmentPacket equipment(int id, UnaryOperator<ItemStack> as) {
            return new ClientboundSetEquipmentPacket(id, worn.entrySet().stream()
                    .map(slot -> Pair.of(slot.getKey(), as.apply(slot.getValue()))).toList());
        }
    }

    private static List<DataValue<?>> forClient(List<DataValue<?>> data, UUID player) {
        List<DataValue<?>> shown = new ArrayList<>(data.size());
        for (var value : data) shown.add(Looks.forClient(value, player));
        return shown;
    }

    private static Disguise worn(int id) {
        Disguise.Wearer wearer = SEEN.get(id);
        return wearer == null ? null : wearer.disguise();
    }

    private static List<DataValue<?>> with(
            Disguise worn, List<DataValue<?>> data) {
        List<DataValue<?>> result = new ArrayList<>(worn.data());
        for (var value : data) if (worn.keeps(value.id())) result.add(value);
        return result;
    }

    private static ClientboundUpdateAttributesPacket scale(int id, Disguise worn) {
        var scale = new AttributeInstance(Attributes.SCALE, changed -> {});
        scale.setBaseValue(worn.scale());
        return new ClientboundUpdateAttributesPacket(id, List.of(scale));
    }
}

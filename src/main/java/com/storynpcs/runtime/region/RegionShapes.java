package com.storynpcs.runtime.region;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.item.RegionWandItem;
import com.storynpcs.network.ClientboundRegionShapesPayload;
import com.storynpcs.network.ClientboundRegionShapesPayload.Shape;
import com.storynpcs.permission.Right;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Shows authors where regions are while they hold the wand for them. */
public final class RegionShapes {

    private static final int PERIOD_TICKS = 10;
    private static final double NEAR = 192;

    private final StoryNpcs mod;
    private final Map<UUID, List<Shape>> sent = new HashMap<>();

    public RegionShapes(StoryNpcs mod) {
        this.mod = mod;
    }

    public void onServerTick(MinecraftServer server) {
        if (server.getTickCount() % PERIOD_TICKS != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (RegionWandItem.held(player).isEmpty() || !Right.REGIONS.has(player)) {
                sent.remove(player.getUUID());
                continue;
            }
            List<Shape> near = near(player);
            if (near.equals(sent.put(player.getUUID(), near))) continue;
            var payload = new ClientboundRegionShapesPayload(near);
            if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
        }
    }

    /** Also those that are turned off: their author wants to find them. */
    private List<Shape> near(ServerPlayer player) {
        String dimension = player.level().dimension().identifier().toString();
        List<Shape> near = new ArrayList<>();
        for (Region region : mod.getRegistry().getAllRegions()) {
            if (region.isWholeDimension() || !region.getDimension().toString().equals(dimension)) continue;
            for (RegionArea area : region.getAreas()) {
                if (near.size() < ClientboundRegionShapesPayload.MOST && distance(player, area) <= NEAR) {
                    near.add(new Shape(region.getName(), region.getColor(), area));
                }
            }
        }
        return near;
    }

    private static double distance(ServerPlayer player, RegionArea area) {
        return Math.max(Math.max(area.x1() - player.getX(), player.getX() - area.x2()),
                Math.max(area.z1() - player.getZ(), player.getZ() - area.z2()));
    }

    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) { sent.remove(event.getEntity().getUUID()); }

    public void clear() { sent.clear(); }
}

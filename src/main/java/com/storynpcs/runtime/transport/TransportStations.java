package com.storynpcs.runtime.transport;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.transporter.TransporterRole;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Players open the place of a transporter by getting there; from then on they can travel back to it. */
public final class TransportStations {

    private TransportStations() {}

    /** Called about once a second for each NPC. */
    public static void foundByPlayersNear(StoryNpcEntity npc) {
        TransporterRole role = roleWithStation(npc);
        if (role == null || role.getDiscovery() != TransporterRole.Discovery.NEARBY
                || !(npc.level() instanceof ServerLevel level)) {
            return;
        }
        long near = ServerSettings.TRAVEL_NOTICE_BLOCKS.get();
        for (ServerPlayer player : level.players()) {
            if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(npc) <= near * near
                    && npc.isAvailableTo(player)) {
                foundBy(player, npc);
            }
        }
    }

    public static void foundBy(ServerPlayer player, StoryNpcEntity npc) {
        TransporterRole role = roleWithStation(npc);
        var mod = StoryNpcsAccess.mod(npc);
        if (role == null || mod == null || mod.getApplicationService() == null
                || !mod.getApplicationService().findTransportLocation(player.getUUID(), role.getStationId())) {
            return;
        }
        mod.getRegistry().getTransportLocation(role.getStationId()).ifPresent(place -> player.sendSystemMessage(
                Component.translatableWithFallback("message.storynpcs.transport_found",
                        "You can now travel to %s", place.getName()), true));
    }

    private static TransporterRole roleWithStation(StoryNpcEntity npc) {
        return npc.getDefinition().map(NpcDefinition::getTransporter)
                .filter(role -> role.getStationId() != null).orElse(null);
    }
}

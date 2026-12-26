package com.storynpcs.runtime.party;

import com.storynpcs.StoryNpcs;
import com.storynpcs.network.ClientboundPartyPayload;
import com.storynpcs.runtime.party.PartyHudState.Member;
import com.storynpcs.runtime.party.PartyHudState.Reach;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Tells every player how the others in their party are doing, twice a second and only when it changed. */
public final class PartyFrames {

    private static final int PERIOD_TICKS = 10;

    private final StoryNpcs mod;
    private final Map<UUID, List<Member>> shown = new HashMap<>();

    public PartyFrames(StoryNpcs mod) {
        this.mod = mod;
    }

    public void onServerTick(MinecraftServer server) {
        int tick = server.getTickCount();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if ((tick + player.getId()) % PERIOD_TICKS != 0 || player.connection == null
                    || player instanceof FakePlayer) continue;
            List<Member> now = membersFor(player);
            if (now.equals(shown.getOrDefault(player.getUUID(), List.of()))) continue;
            shown.put(player.getUUID(), now);
            var payload = new ClientboundPartyPayload(now);
            if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        shown.remove(event.getEntity().getUUID());
    }

    public void clear() {
        shown.clear();
    }

    /** The other members online, in an order that stays the same. */
    public List<Member> membersFor(ServerPlayer player) {
        var party = mod.getParties().of(player).orElse(null);
        if (party == null) return List.of();
        return mod.getParties().othersOnline(player).stream()
                .sorted(Comparator.comparing(member -> member.getGameProfile().getName()))
                .limit(ClientboundPartyPayload.MAX_MEMBERS)
                .map(member -> new Member(member.getUUID(), member.getGameProfile().getName(),
                        member.getUUID().equals(party.leader()),
                        mod.getPlayerLevels().shownTo(member),
                        Mth.ceil(member.getHealth()), Mth.ceil(member.getMaxHealth()), reach(player, member),
                        Optional.ofNullable(mod.getQuestWorldTracker().sharedStep(player, member))))
                .toList();
    }

    private Reach reach(ServerPlayer player, ServerPlayer member) {
        if (!member.isAlive()) return Reach.DEAD;
        return member.level() == player.level() && !member.isSpectator()
                && mod.getParties().isNear(member.position(), player.position()) ? Reach.NEAR : Reach.FAR;
    }
}

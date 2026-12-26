package com.storynpcs.runtime.party;

import com.storynpcs.StoryNpcs;
import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.domain.quest.TeamProgressionStore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Who plays together. A party of FTB Teams counts before one made in StoryNPCs. Server thread only.
 */
public final class Parties {

    /** @param leader null for a party of FTB Teams, which manages its own ranks */
    public record Party(UUID id, UUID leader, Set<UUID> members, boolean external) {}

    private final StoryNpcs mod;
    private final FtbTeams ftbTeams = new FtbTeams();

    public Parties(StoryNpcs mod) {
        this.mod = mod;
    }

    /** The party of a player; empty for a player who is alone. */
    public Optional<Party> of(ServerPlayer player) {
        if (!enabled()) return Optional.empty();
        var external = ftbTeams.partyOf(player);
        if (external.isPresent()) {
            return external.map(p -> new Party(p.id(), null, p.members(), true));
        }
        var roster = roster(player.getUUID()).orElse(null);
        if (roster == null) return Optional.empty();
        Set<UUID> members = new LinkedHashSet<>(roster.members());
        // Members who joined a party of FTB Teams since then play with that one.
        members.removeIf(id -> {
            ServerPlayer member = player.server.getPlayerList().getPlayer(id);
            return member != null && ftbTeams.partyOf(member).isPresent();
        });
        return members.size() < 2 ? Optional.empty()
                : Optional.of(new Party(roster.teamId(), roster.ownerUuid(), Set.copyOf(members), false));
    }

    /** The team record that a player is written into, also when nobody else is in it. */
    Optional<TeamProgressionStore.Roster> roster(UUID player) {
        var store = mod.getTeamProgressionStore();
        var progressions = mod.getProgressionRepository();
        if (store == null || progressions == null || progressions.isUnavailable(player)) return Optional.empty();
        try {
            UUID team = progressions.getOrCreate(player).getTeamId();
            return team == null ? Optional.empty()
                    : store.roster(team).filter(roster -> roster.members().contains(player));
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty(); // the stores report damaged files themselves
        }
    }

    /** The other members online, wherever they are. */
    public List<ServerPlayer> othersOnline(ServerPlayer player) {
        return of(player).map(party -> party.members().stream()
                .filter(id -> !id.equals(player.getUUID()))
                .map(player.server.getPlayerList()::getPlayer)
                .filter(java.util.Objects::nonNull)
                .toList()).orElse(List.of());
    }

    /** The other members who are near enough to share something that this player did at a place. */
    public List<ServerPlayer> near(ServerPlayer player, Level level, Vec3 place) {
        return othersOnline(player).stream()
                .filter(member -> member.level() == level && !member.isSpectator())
                .filter(member -> isNear(member.position(), place)
                        || player.level() == level && isNear(member.position(), player.position()))
                .toList();
    }

    public boolean isNear(Vec3 a, Vec3 b) {
        double range = range();
        return a.distanceToSqr(b) <= range * range;
    }

    boolean enabled() {
        return mod.getRuntimeTunables().longValue(RuntimeTunables.PARTY_ENABLED) != 0;
    }

    double range() {
        return mod.getRuntimeTunables().longValue(RuntimeTunables.PARTY_RANGE);
    }

    int maxMembers() {
        return (int) mod.getRuntimeTunables().longValue(RuntimeTunables.PARTY_MAX_MEMBERS);
    }
}

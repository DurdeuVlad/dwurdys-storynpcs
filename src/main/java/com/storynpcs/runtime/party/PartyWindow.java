package com.storynpcs.runtime.party;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.panel.PlayerPanels.PartyRow;
import com.storynpcs.domain.panel.PlayerPanels.PartyRowKind;
import com.storynpcs.domain.panel.PlayerPanels.PartyView;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What the party window lists: who invites you, your party, and who stands near enough to be invited. */
public final class PartyWindow {

    private static final int MAX_NEARBY = 50;

    private final StoryNpcs mod;

    public PartyWindow(StoryNpcs mod) {
        this.mod = mod;
    }

    public PartyView viewFor(ServerPlayer viewer, UUID focus) {
        var parties = mod.getParties();
        var party = parties.of(viewer).orElse(null);
        Set<UUID> listed = new HashSet<>();
        List<PartyRow> rows = new ArrayList<>();
        if (party == null) {
            for (UUID from : mod.getPartyActions().invitationsFor(viewer)) {
                if (listed.add(from)) rows.add(row(viewer, from, PartyRowKind.INVITES_YOU, false));
            }
        } else {
            listed.addAll(party.members());
            rows.add(row(viewer, viewer.getUUID(), PartyRowKind.SELF, viewer.getUUID().equals(party.leader())));
            party.members().stream().filter(id -> !id.equals(viewer.getUUID()))
                    .map(id -> row(viewer, id, PartyRowKind.MEMBER, id.equals(party.leader())))
                    .sorted(Comparator.comparing(PartyRow::online).reversed().thenComparing(PartyRow::name))
                    .forEach(rows::add);
        }
        Set<UUID> invited = parties.roster(viewer.getUUID()).map(roster -> roster.invited()).orElse(Set.of());
        viewer.level().players().stream()
                .filter(other -> !(other instanceof FakePlayer) && other != viewer && !listed.contains(other.getUUID()))
                .filter(other -> other.getUUID().equals(focus) || canBeSeen(viewer, other))
                .sorted(Comparator.comparingDouble(viewer::distanceToSqr))
                .limit(MAX_NEARBY)
                .forEach(other -> rows.add(row(viewer, other.getUUID(),
                        invited.contains(other.getUUID()) ? PartyRowKind.INVITED : PartyRowKind.NEARBY, false)));
        boolean external = party != null && party.external();
        boolean leaderAway = party != null && party.leader() != null
                && viewer.level().getServer().getPlayerList().getPlayer(party.leader()) == null;
        return new PartyView(rows, party == null || !external
                && (leaderAway || viewer.getUUID().equals(party.leader())),
                external, (int) parties.range(), focus == null ? "" : focus.toString());
    }

    /** Does not give away admins who watch unseen. */
    private boolean canBeSeen(ServerPlayer viewer, ServerPlayer other) {
        return !other.isSpectator() && !other.isInvisible()
                && mod.getParties().isNear(viewer.position(), other.position());
    }

    private static PartyRow row(ServerPlayer viewer, UUID id, PartyRowKind kind, boolean leader) {
        return new PartyRow(kind, id.toString(), PartyActions.nameOf(viewer, id).getString(), leader,
                viewer.level().getServer().getPlayerList().getPlayer(id) != null);
    }
}

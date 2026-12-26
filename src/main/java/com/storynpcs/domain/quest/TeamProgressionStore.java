package com.storynpcs.domain.quest;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.persistence.IndexedRecordStore;

/**
 * Durable team-progression store (P5-5): one record per team keyed by
 * teamId, written atomically through {@link IndexedRecordStore}. Team
 * membership, ownership, and shared quest states survive crashes and member
 * reconnects — the store is the source of truth; membership is never held
 * only in memory.
 */
public final class TeamProgressionStore {

    /** Who is in a team. Asked for every second, so it is kept in memory. */
    public record Roster(UUID teamId, UUID ownerUuid, Set<UUID> members, Set<UUID> invited) {
        static Roster of(TeamProgression team) {
            return new Roster(team.getTeamId(), team.getOwnerUuid(), team.getMemberUuids(), team.getInvited());
        }
    }

    private final IndexedRecordStore store;
    private final Map<UUID, Roster> rosters = new ConcurrentHashMap<>();

    public TeamProgressionStore(Path directory, ObjectMapper mapper) {
        this.store = new IndexedRecordStore(directory, mapper);
    }

    public void open() throws IOException {
        store.open();
    }

    /** Persist a team record. Idempotent on teamId — rewrite replaces. */
    public void save(TeamProgression team) throws IOException {
        store.write(team.getTeamId().toString(), team);
        rosters.put(team.getTeamId(), Roster.of(team));
    }

    public Optional<TeamProgression> get(UUID teamId) throws IOException {
        return store.read(teamId.toString(), TeamProgression.class);
    }

    /** Delete a team record — used when the last member leaves. */
    public void delete(UUID teamId) throws IOException {
        rosters.remove(teamId);
        store.delete(teamId.toString());
    }

    /** The members of a team as last saved; empty when there is no such team. */
    public Optional<Roster> roster(UUID teamId) throws IOException {
        Roster known = rosters.get(teamId);
        if (known == null) {
            known = get(teamId).map(Roster::of).orElse(null);
            if (known != null) rosters.put(teamId, known);
        }
        return Optional.ofNullable(known);
    }

    /** The single team a player belongs to, if any. */
    public Optional<TeamProgression> findTeamFor(UUID memberUuid) throws IOException {
        for (String id : store.listIds()) {
            Optional<TeamProgression> team = store.read(id, TeamProgression.class);
            if (team.isPresent() && team.get().isMember(memberUuid)) {
                return team;
            }
        }
        return Optional.empty();
    }

    public List<TeamProgression> listAll() throws IOException {
        List<TeamProgression> result = new ArrayList<>();
        for (String id : store.listIds()) {
            store.read(id, TeamProgression.class).ifPresent(result::add);
        }
        return List.copyOf(result);
    }
}

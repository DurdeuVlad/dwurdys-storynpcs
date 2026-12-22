package com.storynpcs.runtime.session;

import com.storynpcs.domain.common.NamespacedId;

import java.util.Map;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-server transient player/tool state. It is deliberately instance-owned;
 * selections and packet throttles must not leak across servers or test runs.
 */
public final class RuntimeSessionRegistry {
    private final Map<UUID, NamespacedId> selectedPathNpc = new ConcurrentHashMap<>();
    private final Map<UUID, NamespacedId> cloneTemplates = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> selectedPassengers = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastDialogueChoiceMillis = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastRoleActionMillis = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastToolActionMillis = new ConcurrentHashMap<>();
    private final Map<UUID, RoleSession> roleSessions = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> panelNpcs = new ConcurrentHashMap<>();
    private final Map<UUID, EntitySession> entitySessions = new ConcurrentHashMap<>();
    private final Map<UUID, LinkedHashMap<UUID, Boolean>> acceptedRequests = new ConcurrentHashMap<>();
    private final Map<UUID, PendingToolConfirmation> pendingToolConfirmations = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> selectedTeleportEntities = new ConcurrentHashMap<>();

    /**
     * Armed destructive-tool operation (P8-2): the first click stores a
     * bounded confirmation; only a matching second click inside the TTL
     * executes — a stray click can never silently destroy a target.
     */
    public record PendingToolConfirmation(String tool, int targetEntityId, long expiryMillis) {}

    public void armToolConfirmation(UUID playerId, String tool, int targetEntityId, long ttlMillis) {
        if (playerId != null && tool != null) {
            pendingToolConfirmations.put(playerId,
                    new PendingToolConfirmation(tool, targetEntityId, System.currentTimeMillis() + ttlMillis));
        }
    }

    /**
     * Returns the pending confirmation when it matches the tool and target and
     * has not expired — the pending entry is always consumed (match or not),
     * so a stale confirmation can never fire on a later different target.
     */
    public PendingToolConfirmation consumeToolConfirmation(UUID playerId, String tool,
                                                         int targetEntityId, long nowMillis) {
        if (playerId == null) {
            return null;
        }
        var pending = pendingToolConfirmations.remove(playerId);
        if (pending == null || !pending.tool().equals(tool)
                || pending.targetEntityId() != targetEntityId || pending.expiryMillis() < nowMillis) {
            return null;
        }
        return pending;
    }

    public void clearToolConfirmation(UUID playerId) {
        if (playerId != null) {
            pendingToolConfirmations.remove(playerId);
        }
    }

    /**
     * Pos-targeted pending operation (P8-3 world-tool activate): first call
     * returns a preview, the matching second call inside the TTL commits.
     */
    public record PendingPosConfirmation(String tool, long targetPos, long expiryMillis) {}

    private final Map<UUID, PendingPosConfirmation> pendingPosConfirmations = new ConcurrentHashMap<>();

    public void armPosConfirmation(UUID playerId, String tool, long targetPos, long ttlMillis) {
        if (playerId != null && tool != null) {
            pendingPosConfirmations.put(playerId,
                    new PendingPosConfirmation(tool, targetPos, System.currentTimeMillis() + ttlMillis));
        }
    }

    /** Same consume-once, fail-closed semantics as {@link #consumeToolConfirmation}. */
    public PendingPosConfirmation consumePosConfirmation(UUID playerId, String tool,
                                                       long targetPos, long nowMillis) {
        if (playerId == null) {
            return null;
        }
        var pending = pendingPosConfirmations.remove(playerId);
        if (pending == null || !pending.tool().equals(tool)
                || pending.targetPos() != targetPos || pending.expiryMillis() < nowMillis) {
            return null;
        }
        return pending;
    }

    /** Bounded scene-activation ledger (P8-3): per-server, evicted on stop/unload. */
    private final Map<String, Long> sceneActivations = new ConcurrentHashMap<>();
    public static final int MAX_SCENE_ACTIVATIONS = 64;

    /** Returns false when the bounded activation ledger is full. */
    public boolean registerSceneActivation(String toolId, long pos) {
        if (toolId == null || sceneActivations.size() >= MAX_SCENE_ACTIVATIONS) {
            return false;
        }
        sceneActivations.put(toolId + "|" + pos, pos);
        return true;
    }

    public boolean unregisterSceneActivation(String toolId, long pos) {
        return toolId != null && sceneActivations.remove(toolId + "|" + pos) != null;
    }

    public int sceneActivationCount() {
        return sceneActivations.size();
    }

    public void selectTeleportEntity(UUID playerId, int entityId) {
        if (playerId != null) {
            selectedTeleportEntities.put(playerId, entityId);
        }
    }

    public Integer selectedTeleportEntity(UUID playerId) {
        return playerId == null ? null : selectedTeleportEntities.get(playerId);
    }

    public void clearSelectedTeleportEntity(UUID playerId) {
        if (playerId != null) {
            selectedTeleportEntities.remove(playerId);
        }
    }

    public record RoleSession(String kind, NamespacedId npcId, UUID sessionId) {}

    /** Tool session bound to a live entity id (NBT book, future entity tools). */
    public record EntitySession(String kind, int entityId, UUID sessionId) {}

    public enum RequestAdmission {
        NEW,
        DUPLICATE,
        INVALID
    }

    public void selectPathNpc(UUID playerId, NamespacedId npcId) {
        if (playerId != null && npcId != null) {
            selectedPathNpc.put(playerId, npcId);
        }
    }

    public NamespacedId selectedPathNpc(UUID playerId) {
        return playerId == null ? null : selectedPathNpc.get(playerId);
    }

    public void selectCloneTemplate(UUID playerId, NamespacedId npcId) {
        if (playerId != null && npcId != null) {
            cloneTemplates.put(playerId, npcId);
        }
    }

    public NamespacedId cloneTemplate(UUID playerId) {
        return playerId == null ? null : cloneTemplates.get(playerId);
    }

    public void selectPassenger(UUID playerId, int entityId) {
        if (playerId != null) {
            selectedPassengers.put(playerId, entityId);
        }
    }

    public Integer selectedPassenger(UUID playerId) {
        return playerId == null ? null : selectedPassengers.get(playerId);
    }

    public void clearSelectedPassenger(UUID playerId) {
        if (playerId != null) {
            selectedPassengers.remove(playerId);
        }
    }

    public boolean throttleDialogueChoice(UUID playerId, long nowMillis, long minimumIntervalMillis) {
        return throttle(lastDialogueChoiceMillis, playerId, nowMillis, minimumIntervalMillis);
    }

    public boolean throttleRoleAction(UUID playerId, long nowMillis, long minimumIntervalMillis) {
        return throttle(lastRoleActionMillis, playerId, nowMillis, minimumIntervalMillis);
    }

    public boolean throttleToolAction(UUID playerId, long nowMillis, long minimumIntervalMillis) {
        return throttle(lastToolActionMillis, playerId, nowMillis, minimumIntervalMillis);
    }

    /** Returns a stable server-issued token for the currently open role screen. */
    public UUID openRoleSession(UUID playerId, String kind, NamespacedId npcId) {
        if (playerId == null || kind == null || npcId == null) return null;
        RoleSession current = roleSessions.get(playerId);
        if (current != null && current.kind().equals(kind) && current.npcId().equals(npcId)) {
            return current.sessionId();
        }
        UUID sessionId = UUID.randomUUID();
        roleSessions.put(playerId, new RoleSession(kind, npcId, sessionId));
        panelNpcs.remove(playerId);
        return sessionId;
    }

    public boolean isRoleSession(UUID playerId, String kind, NamespacedId npcId, UUID sessionId) {
        if (playerId == null || kind == null || npcId == null || sessionId == null) return false;
        RoleSession current = roleSessions.get(playerId);
        return current != null && current.sessionId().equals(sessionId)
                && current.kind().equals(kind) && current.npcId().equals(npcId);
    }

    /** Returns a stable server-issued token for the currently open entity-targeted tool session. */
    public UUID openEntitySession(UUID playerId, String kind, int entityId) {
        if (playerId == null || kind == null) return null;
        EntitySession current = entitySessions.get(playerId);
        if (current != null && current.kind().equals(kind) && current.entityId() == entityId) {
            return current.sessionId();
        }
        UUID sessionId = UUID.randomUUID();
        entitySessions.put(playerId, new EntitySession(kind, entityId, sessionId));
        return sessionId;
    }

    public boolean isEntitySession(UUID playerId, String kind, int entityId, UUID sessionId) {
        if (playerId == null || kind == null || sessionId == null) return false;
        EntitySession current = entitySessions.get(playerId);
        return current != null && current.sessionId().equals(sessionId)
                && current.kind().equals(kind) && current.entityId() == entityId;
    }

    /** Invalidates the live entity session for the player (screen closed / tool dismissed). */
    public void closeEntitySession(UUID playerId, String kind, UUID sessionId) {
        if (playerId == null || kind == null || sessionId == null) return;
        entitySessions.computeIfPresent(playerId,
                (id, current) -> current.kind().equals(kind) && current.sessionId().equals(sessionId)
                        ? null : current);
    }

    /**
     * Player panels (#150) are not NPC-bound, so they key the role-session map
     * under a sentinel id with a {@code panel:<name>} kind — the same
     * single-active-session semantics apply (opening another panel or role
     * screen rotates the token, failing the old one closed).
     */
    private static final NamespacedId PANEL_SENTINEL =
            NamespacedId.of("storynpcs", "player_panel");

    /** Returns a stable server-issued token for the currently open panel. */
    public UUID openPanelSession(UUID playerId, String panel) {
        return openRoleSession(playerId, "panel:" + panel, PANEL_SENTINEL);
    }

    /** Opens a panel on behalf of a live NPC (its entity id) or none. */
    public UUID openPanelSession(UUID playerId, String panel, UUID npcEntityId) {
        UUID sessionId = openPanelSession(playerId, panel);
        if (sessionId != null) {
            if (npcEntityId == null) panelNpcs.remove(playerId);
            else panelNpcs.put(playerId, npcEntityId);
        }
        return sessionId;
    }

    /** The NPC entity the player's current panel was opened at, or null. */
    public UUID panelNpc(UUID playerId) {
        return playerId == null ? null : panelNpcs.get(playerId);
    }

    public boolean isPanelSession(UUID playerId, String panel, UUID sessionId) {
        return isRoleSession(playerId, "panel:" + panel, PANEL_SENTINEL, sessionId);
    }

    /**
     * Invalidates the live panel session only when it still matches the
     * token — a late close cannot kill a newer screen's session.
     */
    public void closePanelSession(UUID playerId, String panel, UUID sessionId) {
        if (playerId == null || panel == null || sessionId == null) return;
        String kind = "panel:" + panel;
        roleSessions.computeIfPresent(playerId,
                (id, current) -> current.kind().equals(kind)
                        && current.sessionId().equals(sessionId)
                        && current.npcId().equals(PANEL_SENTINEL) ? null : current);
    }

    /** Returns false for a duplicate request id within the player's bounded replay window. */
    public boolean acceptRequest(UUID playerId, UUID requestId) {
        return admitRequest(playerId, requestId) == RequestAdmission.NEW;
    }

    /** Records a request while preserving duplicate classification for durable adapters. */
    public RequestAdmission admitRequest(UUID playerId, UUID requestId) {
        if (playerId == null || requestId == null) return RequestAdmission.INVALID;
        LinkedHashMap<UUID, Boolean> requests = acceptedRequests.computeIfAbsent(
                playerId, ignored -> new LinkedHashMap<>(64, 0.75f, true));
        synchronized (requests) {
            if (requests.containsKey(requestId)) return RequestAdmission.DUPLICATE;
            requests.put(requestId, Boolean.TRUE);
            while (requests.size() > 64) {
                requests.remove(requests.keySet().iterator().next());
            }
            return RequestAdmission.NEW;
        }
    }

    public void clearPlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        selectedPathNpc.remove(playerId);
        cloneTemplates.remove(playerId);
        selectedPassengers.remove(playerId);
        lastDialogueChoiceMillis.remove(playerId);
        lastRoleActionMillis.remove(playerId);
        lastToolActionMillis.remove(playerId);
        roleSessions.remove(playerId);
        panelNpcs.remove(playerId);
        entitySessions.remove(playerId);
        acceptedRequests.remove(playerId);
        pendingToolConfirmations.remove(playerId);
        pendingPosConfirmations.remove(playerId);
        selectedTeleportEntities.remove(playerId);
    }

    public void clearAll() {
        selectedPathNpc.clear();
        cloneTemplates.clear();
        selectedPassengers.clear();
        lastDialogueChoiceMillis.clear();
        lastRoleActionMillis.clear();
        lastToolActionMillis.clear();
        roleSessions.clear();
        panelNpcs.clear();
        entitySessions.clear();
        acceptedRequests.clear();
        pendingToolConfirmations.clear();
        pendingPosConfirmations.clear();
        selectedTeleportEntities.clear();
        sceneActivations.clear();
    }

    private static boolean throttle(Map<UUID, Long> timestamps, UUID playerId, long nowMillis, long minimumIntervalMillis) {
        if (playerId == null || minimumIntervalMillis < 0) {
            return false;
        }
        Long last = timestamps.get(playerId);
        if (last != null && nowMillis - last < minimumIntervalMillis) {
            return true;
        }
        timestamps.put(playerId, nowMillis);
        return false;
    }
}

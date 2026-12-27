package com.storynpcs.entity;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcStats;
import com.storynpcs.domain.npc.TacticalStance;
import com.storynpcs.service.DialogueView;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class StoryNpcState {

    private String definitionId;
    private String parsedFrom;
    private NamespacedId parsedId;
    /** Durable logical actor identity; entity UUIDs are only runtime projections. */
    private String actorId;

    /** VULN-55: Per-entity tactical stance override — takes precedence over the shared NpcDefinition.ai.tacticalStance. */
    private TacticalStance tacticalStanceOverride = null;

    /** What a scene changed about this NPC, or {@code null}. */
    private com.storynpcs.domain.npc.NpcPart part;

    public com.storynpcs.domain.npc.NpcPart getPart() { return part; }
    public void setPart(com.storynpcs.domain.npc.NpcPart part) { this.part = part; }

    /** The part of its day that it is in, see {@link com.storynpcs.runtime.routine.NpcRoutine}; or {@code null}. */
    private com.storynpcs.domain.routine.RoutineStep step;
    private boolean there;
    private NpcDefinition living;
    private NpcDefinition livingFrom;

    /** @param there whether it has arrived at the place of the step */
    public void setRoutine(com.storynpcs.domain.routine.RoutineStep step, boolean there) {
        if (this.step == step && this.there == there) return;
        this.step = step;
        this.there = there;
        living = livingFrom = null;
    }

    private NpcDefinition living(NpcDefinition npc) {
        if (living == null || livingFrom != npc) {
            living = step.playedBy(npc, there);
            livingFrom = npc;
        }
        return living;
    }

    /** How the current phase of a boss fight makes it look, or {@code null}. Not saved: a restart ends the fight. */
    private com.storynpcs.domain.boss.BossLook look;
    private NpcDefinition dressed;
    private NpcDefinition dressedFrom;

    public com.storynpcs.domain.boss.BossLook getLook() { return look; }
    public void setLook(com.storynpcs.domain.boss.BossLook look) {
        this.look = look;
        dressed = dressedFrom = null;
    }

    public StoryNpcState() {
        this.definitionId = "";
        this.actorId = "";
    }

    public StoryNpcState(String definitionId) {
        this.definitionId = definitionId != null ? definitionId : "";
        this.actorId = this.definitionId;
    }

    public String getDefinitionId() {
        return definitionId;
    }

    public void setDefinitionId(String definitionId) {
        this.definitionId = definitionId != null ? definitionId : "";
    }

    public String getActorId() {
        return actorId;
    }

    public void setActorId(String actorId) {
        this.actorId = actorId != null ? actorId : "";
    }

    /** Returns the per-entity stance override, or null if no override has been set. */
    public TacticalStance getTacticalStanceOverride() {
        return tacticalStanceOverride;
    }

    /** Sets a per-entity tactical stance override. Pass null to clear and fall back to the definition's stance. */
    public void setTacticalStanceOverride(TacticalStance tacticalStanceOverride) {
        this.tacticalStanceOverride = tacticalStanceOverride;
    }

    /**
     * Returns the effective tactical stance for this entity.
     * Prefers the per-entity override over the shared definition stance (VULN-55 fix).
     */
    public TacticalStance getEffectiveTacticalStance(DefinitionRegistry registry) {
        if (tacticalStanceOverride != null) {
            return tacticalStanceOverride;
        }
        return resolveDefinition(registry)
                .map(com.storynpcs.domain.npc.NpcDefinition::getAi)
                .filter(ai -> ai != null)
                .map(ai -> ai.getTacticalStance())
                .orElse(null);
    }

    public Optional<NpcDefinition> resolveDefinition(DefinitionRegistry registry) {
        Optional<NpcDefinition> npc = resolvePlainDefinition(registry);
        return look == null ? npc : npc.map(this::dressed);
    }

    /** The definition without the look of a boss phase, so that its fight is the same object all along. */
    public Optional<NpcDefinition> resolvePlainDefinition(DefinitionRegistry registry) {
        Optional<NpcDefinition> npc = resolveWrittenDefinition(registry);
        if (step != null) npc = npc.map(this::living);
        return part == null ? npc : npc.map(part::playedBy);
    }

    /** The definition as its file says, whatever the NPC does right now. */
    public Optional<NpcDefinition> resolveWrittenDefinition(DefinitionRegistry registry) {
        NamespacedId id = registry == null ? null : parsedDefinitionId();
        return id == null ? Optional.empty() : registry.getNpc(id);
    }

    private NpcDefinition dressed(NpcDefinition npc) {
        if (dressed == null || dressedFrom != npc) {
            dressed = look.wornBy(npc);
            dressedFrom = npc;
        }
        return dressed;
    }

    /** Looked up several times per tick, so the id is only parsed when it changes. */
    private NamespacedId parsedDefinitionId() {
        if (!java.util.Objects.equals(parsedFrom, definitionId)) {
            NamespacedId parsed = null;
            try {
                if (definitionId != null && !definitionId.isBlank()) {
                    parsed = NamespacedId.of(definitionId);
                }
            } catch (IllegalArgumentException invalid) {
                // An unreadable id behaves like a missing definition.
            }
            parsedId = parsed;
            parsedFrom = definitionId;
        }
        return parsedId;
    }

    public Optional<String> getDisplayName(DefinitionRegistry registry) {
        return resolveDefinition(registry)
                .map(NpcDefinition::getDisplay)
                .map(d -> d.getName());
    }

    public Optional<NpcStats> getStats(DefinitionRegistry registry) {
        return resolveDefinition(registry)
                .map(NpcDefinition::getStats);
    }

    public Optional<NamespacedId> getDialogueId(DefinitionRegistry registry) {
        return resolveDefinition(registry)
                .map(NpcDefinition::getDialogueId);
    }

    public Optional<NamespacedId> getFactionId(DefinitionRegistry registry) {
        return resolveDefinition(registry)
                .map(NpcDefinition::getFactionId);
    }

    public boolean canInteract(DefinitionRegistry registry) {
        return resolveDefinition(registry).map(npc -> !npc.getDialogues().isEmpty()).orElse(false);
    }

    public Optional<DialogueView> interact(UUID playerUuid, StoryNpcsApplicationService service, DefinitionRegistry registry) {
        return interact(playerUuid, service, registry, null, null, 0.0, 0.0, 0.0);
    }

    public Optional<DialogueView> interact(UUID playerUuid, StoryNpcsApplicationService service, DefinitionRegistry registry,
                                           UUID npcUuid, String dimensionId, double x, double y, double z) {
        if (playerUuid == null || service == null || registry == null) {
            return Optional.empty();
        }
        List<NamespacedId> dialogues = resolveDefinition(registry).map(NpcDefinition::getDialogues).orElse(List.of());
        try {
            for (NamespacedId dialogue : dialogues) {
                if (service.isDialogueAvailable(playerUuid, dialogue)) {
                    return Optional.ofNullable(service.startDialogue(
                            playerUuid, dialogue, npcUuid, dimensionId, x, y, z));
                }
            }
            // Refused here too, so that listeners hear of it as before.
            if (!dialogues.isEmpty()) {
                service.startDialogue(playerUuid, dialogues.get(0), npcUuid, dimensionId, x, y, z);
            }
        } catch (Exception e) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}

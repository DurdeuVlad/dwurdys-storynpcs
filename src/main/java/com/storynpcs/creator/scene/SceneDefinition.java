package com.storynpcs.creator.scene;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;

import java.util.List;

/**
 * A bounded scene (P8-5): entity count, duration, and effect budgets with
 * explicit cancellation recovery — a scene can never run unbounded.
 */
public class SceneDefinition {

    public static final int SCHEMA_VERSION = 1;

    @JsonProperty
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private NamespacedId id;

    /** What authors call it; players never see it. */
    @JsonProperty
    private String name = "";

    @JsonProperty
    private List<NamespacedId> participantTemplateIds = new java.util.ArrayList<>();

    /** Max entities the scene may control at once. */
    @JsonProperty
    private int maxEntities = 16;

    /** Max scene duration; the session is cancelled (with recovery) past it. */
    @JsonProperty
    private int maxDurationTicks = 6_000;

    /** Ordered stage markers — text/positions the scene plays through. */
    @JsonProperty
    private List<SceneStage> stages = new java.util.ArrayList<>();

    /** What NPCs do and when, in any order. Unlike stages, they do not wait for each other. */
    @JsonProperty
    private List<SceneStep> steps = new java.util.ArrayList<>();

    /** Lets players see the scene through a camera. */
    @JsonProperty
    @com.fasterxml.jackson.annotation.JsonInclude(value = com.fasterxml.jackson.annotation.JsonInclude.Include.CUSTOM, valueFilter = NoCamera.class)
    private SceneCamera camera = new SceneCamera();

    /** Keeps a scene without a camera as short in its file as it was before there were cameras. */
    static final class NoCamera {
        @Override
        public boolean equals(Object value) { return value == null || value instanceof SceneCamera camera && !camera.isUsed(); }

        @Override
        public int hashCode() { return 0; }
    }

    public static final int MAX_STEPS = 512;

    /** Recovery behavior when the scene is cancelled mid-play. */
    @JsonProperty
    private CancelRecovery cancelRecovery = CancelRecovery.RESTORE_POSITIONS;

    public enum CancelRecovery {
        RESTORE_POSITIONS, RESPAWN_PRISTINE, LEAVE_IN_PLACE;

        /** Authored values are case/underscore-insensitive (`restore_positions`). */
        @com.fasterxml.jackson.annotation.JsonCreator
        public static CancelRecovery fromString(String value) {
            if (value == null) {
                return null;
            }
            return CancelRecovery.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        }
    }

    public record SceneStage(
            @JsonProperty String name,
            @JsonProperty int durationTicks,
            @JsonProperty String cueText) {
        public SceneStage {
            if (durationTicks < 0) {
                throw new IllegalArgumentException("stage duration must be >= 0");
            }
        }
    }

    public SceneDefinition() {}

    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }

    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name == null ? "" : name; }

    public List<NamespacedId> getParticipantTemplateIds() { return List.copyOf(participantTemplateIds); }
    public void setParticipantTemplateIds(List<NamespacedId> ids) {
        this.participantTemplateIds = ids == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(ids);
    }

    public int getMaxEntities() { return maxEntities; }
    public void setMaxEntities(int maxEntities) {
        if (maxEntities < 1 || maxEntities > 64) {
            throw new IllegalArgumentException("maxEntities must be in [1,64]");
        }
        this.maxEntities = maxEntities;
    }

    public int getMaxDurationTicks() { return maxDurationTicks; }
    public void setMaxDurationTicks(int maxDurationTicks) {
        if (maxDurationTicks < 20 || maxDurationTicks > 1_200_000) {
            throw new IllegalArgumentException("maxDurationTicks must be in [20,1200000]");
        }
        this.maxDurationTicks = maxDurationTicks;
    }

    public List<SceneStage> getStages() { return List.copyOf(stages); }
    public void setStages(List<SceneStage> stages) {
        this.stages = stages == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(stages);
    }

    public List<SceneStep> getSteps() { return List.copyOf(steps); }
    public void setSteps(List<SceneStep> steps) {
        this.steps = steps == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(steps);
    }

    /** Whether its steps only say something, so that nobody has to see them at the same moment as the others. */
    @JsonIgnore
    public boolean isOnlyTalk() {
        return participantTemplateIds.isEmpty() && steps.stream().allMatch(step -> step.action() == SceneStep.Action.SAY);
    }

    /** Never null; see {@link SceneCamera#isUsed()}. */
    public SceneCamera getCamera() { return camera; }
    public void setCamera(SceneCamera camera) { this.camera = camera == null ? new SceneCamera() : camera; }

    public CancelRecovery getCancelRecovery() { return cancelRecovery; }
    public void setCancelRecovery(CancelRecovery cancelRecovery) {
        this.cancelRecovery = cancelRecovery == null ? CancelRecovery.RESTORE_POSITIONS : cancelRecovery;
    }

    /** Load-time diagnostics: participant count must fit the entity budget. */
    public com.storynpcs.domain.common.ValidationResult validate() {
        var result = new com.storynpcs.domain.common.ValidationResult();
        if (participantTemplateIds.size() > maxEntities) {
            result.addError("SCENE_OVER_BUDGET",
                    participantTemplateIds.size() + " participants exceed maxEntities " + maxEntities);
        }
        if (stages.isEmpty() && steps.isEmpty() && !camera.isUsed()) {
            result.addWarning("SCENE_EMPTY", "scene has no stages and no steps");
        }
        camera.validate(result);
        if (steps.size() > MAX_STEPS) {
            result.addError("SCENE_OVER_BUDGET", steps.size() + " steps exceed " + MAX_STEPS);
        }
        for (int i = 0; i < steps.size(); i++) {
            SceneStep step = steps.get(i);
            String problem = step == null ? "is empty" : step.problem();
            if (problem == null && step.tick() >= maxDurationTicks) {
                problem = "comes after the end of the scene, maxDurationTicks " + maxDurationTicks;
            }
            if (problem != null) result.addError("SCENE_BAD_STEP", "step " + (i + 1) + " " + problem);
        }
        return result;
    }
}

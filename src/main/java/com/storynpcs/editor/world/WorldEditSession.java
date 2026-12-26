package com.storynpcs.editor.world;

import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.form.EditorCatalog;

import java.util.UUID;

/** One entry of the StoryNPCs screen being edited, and what the server has of it. */
public final class WorldEditSession {

    /** One save on its way to the server; the id is empty for a new entry. */
    public record Submission(String id, String json, long expectedRevision, UUID requestId) {}

    private final WorldSection section;
    private final WorldForm form;
    private final PayloadBoundRequestId requestIds = new PayloadBoundRequestId();
    private String id;
    private long revision;
    private String savedJson;
    private String submittedJson;

    public WorldEditSession(WorldSection section, String id, String json, long revision, EditorCatalog catalog,
                            WorldForm.Whereabouts here) {
        this.section = section;
        this.form = section.open(json, catalog, here);
        this.id = id;
        this.revision = Math.max(0L, revision);
        this.savedJson = id.isEmpty() ? "" : form.toJson();
    }

    public WorldSection section() { return section; }
    public WorldForm form() { return form; }
    public String id() { return id; }
    /** Whether the server does not have it yet. */
    public boolean isNew() { return id.isEmpty(); }
    public boolean isDirty() { return !form.toJson().equals(savedJson); }
    public boolean isSaving() { return submittedJson != null; }

    /** Takes the entry as it is now for saving; the caller sends it. */
    public Submission submit() {
        String json = form.submission(savedJson);
        submittedJson = form.toJson();
        return new Submission(id, json, revision, requestIds.forPayload(json));
    }

    /**
     * @param id the id that the server gave a new entry
     * @return false when the answer belongs to an earlier or unknown save
     */
    public boolean onResult(UUID requestId, boolean success, String id, long revision) {
        if (!requestIds.matchesCurrent(requestId)) return false;
        requestIds.acknowledge(requestId);
        this.revision = Math.max(0L, revision);
        if (success) {
            savedJson = submittedJson;
            this.id = id;
        }
        submittedJson = null;
        return true;
    }
}

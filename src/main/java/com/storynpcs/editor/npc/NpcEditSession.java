package com.storynpcs.editor.npc;

import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.form.EditorCatalog;

import java.util.UUID;

/**
 * One NPC being edited, across the editor and the screens it opens: the
 * definition, the revision the server last confirmed, and what was last saved.
 * Because every screen shares it, going back and forth loses nothing and the
 * editor always knows whether there is something left to save.
 */
public final class NpcEditSession {

    /** One save on its way to the server. */
    public record Submission(String npcId, String json, long expectedRevision, UUID requestId) {}

    private final NpcDefinition npc;
    private final NpcForm form;
    private final PayloadBoundRequestId requestIds = new PayloadBoundRequestId();
    private long revision;
    private String savedJson;
    private String submittedJson;
    private FormSection section = FormSection.LOOK;

    /** Edits an NPC as the server has it. */
    public NpcEditSession(NpcDefinition npc, long revision, EditorCatalog catalog) {
        this.npc = npc;
        this.form = new NpcForm(npc, catalog);
        this.revision = Math.max(0L, revision);
        this.savedJson = NpcDefinitionSerde.toJson(npc);
    }

    /** Edits an NPC that a starter just filled in: all of it is still to be saved. */
    public static NpcEditSession started(NpcDefinition npc, long revision, EditorCatalog catalog) {
        NpcEditSession session = new NpcEditSession(npc, revision, catalog);
        session.savedJson = "";
        return session;
    }

    public NpcDefinition npc() { return npc; }
    public NpcForm form() { return form; }
    public long revision() { return revision; }

    public FormSection section() { return section; }
    public void openAt(FormSection section) { this.section = section; }

    /** Whether the definition differs from what the server has. */
    public boolean isDirty() { return !NpcDefinitionSerde.toJson(npc).equals(savedJson); }

    public boolean isSaving() { return submittedJson != null; }

    /** Takes the definition as it is now for saving; the caller sends it. */
    public Submission submit() {
        form.tidy();
        submittedJson = NpcDefinitionSerde.toJson(npc);
        return new Submission(npc.getId() == null ? "" : npc.getId().toString(), submittedJson, revision,
                requestIds.forPayload(submittedJson));
    }

    /** @return false when the answer belongs to an earlier or unknown save */
    public boolean onResult(UUID requestId, boolean success, long revision) {
        if (!requestIds.matchesCurrent(requestId)) return false;
        requestIds.acknowledge(requestId);
        // The server echoes the current revision on rejection too, so the next try can succeed.
        this.revision = Math.max(0L, revision);
        if (success) savedJson = submittedJson;
        submittedJson = null;
        return true;
    }
}

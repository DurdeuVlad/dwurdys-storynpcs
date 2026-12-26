package com.storynpcs.editor.npc;

import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.skin.SkinCanvas;

import java.util.UUID;

/**
 * One NPC being edited, across the editor and the screens it opens: the
 * definition, the revision the server last confirmed, and what was last saved.
 * Because every screen shares it, going back and forth loses nothing and the
 * editor always knows whether there is something left to save.
 */
public final class NpcEditSession {

    /** One save on its way to the server. */
    public record Submission(String npcId, String json, long expectedRevision, UUID requestId, byte[] skin) {}

    private final NpcDefinition npc;
    private final NpcForm form;
    private final PayloadBoundRequestId requestIds = new PayloadBoundRequestId();
    private long revision;
    private String savedJson;
    private String submittedJson;
    private FormSection section = FormSection.LOOK;
    private SkinCanvas skin;
    /** Versions of the painting that the server has, and that is on its way there. */
    private int savedSkin;
    private int submittedSkin;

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
    public boolean isDirty() {
        return !NpcDefinitionSerde.toJson(npc).equals(savedJson) || isPaintingUnsaved();
    }

    // ---- painting ----

    /** The painting of this NPC that is open; null until its skin was painted in this session. */
    public SkinCanvas skin() { return skin; }

    /** Whether the NPC wears the painting of this session, not something chosen afterwards. */
    public boolean wearsPainting() { return skin != null && npc.getDisplay().wearsPainted(npc.getId()); }

    /**
     * Starts painting on a picture of what the NPC wears. Nothing is changed until {@link #painted}.
     *
     * @param saved the server has this picture as the skin of this NPC
     */
    public void openPainting(SkinCanvas canvas, boolean saved) {
        skin = canvas;
        savedSkin = saved ? canvas.version() : -1;
    }

    /** The painting changed: from now on the NPC wears it. */
    public void painted() {
        if (npc.getId() != null) npc.getDisplay().setSkinPainted(npc.getId().toString());
    }

    private boolean isPaintingUnsaved() { return wearsPainting() && skin.version() != savedSkin; }

    public boolean isSaving() { return submittedJson != null; }

    /** Takes the definition as it is now for saving; the caller sends it. */
    public Submission submit() {
        form.tidy();
        submittedJson = NpcDefinitionSerde.toJson(npc);
        byte[] picture = isPaintingUnsaved() ? skin.toPng() : new byte[0];
        submittedSkin = skin == null ? 0 : skin.version();
        return new Submission(npc.getId() == null ? "" : npc.getId().toString(), submittedJson, revision,
                requestIds.forPayload(submittedJson + UUID.nameUUIDFromBytes(picture)), picture);
    }

    /** @return false when the answer belongs to an earlier or unknown save */
    public boolean onResult(UUID requestId, boolean success, long revision) {
        if (!requestIds.matchesCurrent(requestId)) return false;
        requestIds.acknowledge(requestId);
        // The server echoes the current revision on rejection too, so the next try can succeed.
        this.revision = Math.max(0L, revision);
        if (success) {
            savedJson = submittedJson;
            if (wearsPainting()) savedSkin = submittedSkin;
        }
        submittedJson = null;
        return true;
    }
}

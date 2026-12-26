package com.storynpcs.editor.block;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;

import java.util.List;
import java.util.UUID;

/** The editor of a placed block without its screen: its rows, and what the server has of it. */
public final class BlockForm extends FormInput {

    /** A row that cannot be saved yet. */
    public record Problem(FormField field, FormText text) {}

    /** Settings on their way to the server. */
    public record Submission(String json, UUID requestId) {}

    private final BlockKind kind;
    private final BlockSettings settings;
    private final EditorCatalog catalog;
    private final PayloadBoundRequestId requestIds = new PayloadBoundRequestId();
    private String savedJson;
    private String submittedJson;
    private String status;

    /** @param status what the block is doing, as the text for it */
    public BlockForm(BlockKind kind, String json, String status, EditorCatalog catalog) {
        this.kind = kind;
        this.settings = kind.read(json);
        this.savedJson = json;
        this.status = status;
        this.catalog = catalog == null ? EditorCatalog.EMPTY : catalog;
    }

    public BlockKind kind() { return kind; }
    public BlockSettings settings() { return settings; }
    public EditorCatalog catalog() { return catalog; }

    /** What this kind of block is for. */
    public FormText about() { return FormText.of("block." + kind.path() + ".about"); }

    /** What the block is doing now, or null when there is nothing to tell. */
    public FormText status() { return status.isEmpty() ? null : FormText.of("block.status." + status); }

    public List<FormField> fields(boolean all) {
        List<FormField> rows = new BlockRows(this).build();
        return all ? rows : rows.stream().filter(row -> !row.isAdvanced()).toList();
    }

    public List<Problem> problems() {
        return fields(true).stream().filter(field -> problemOf(field) != null)
                .map(field -> new Problem(field, problemOf(field))).toList();
    }

    public boolean isDirty() { return !BlockKind.write(settings).equals(savedJson); }

    public boolean isSaving() { return submittedJson != null; }

    /** @param action sent along; the same settings with another action are another request */
    public Submission submit(String action) {
        submittedJson = BlockKind.write(settings);
        return new Submission(submittedJson, requestIds.forPayload(action + submittedJson));
    }

    /** @return false when the answer belongs to an earlier or unknown request */
    public boolean onResult(UUID requestId, boolean success, String status) {
        if (!requestIds.matchesCurrent(requestId)) return false;
        requestIds.acknowledge(requestId);
        if (success) savedJson = submittedJson;
        submittedJson = null;
        this.status = status;
        return true;
    }
}

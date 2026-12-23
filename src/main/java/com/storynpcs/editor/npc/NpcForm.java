package com.storynpcs.editor.npc;

import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcStats;
import com.storynpcs.domain.npc.NpcVoice;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The NPC editor without its screen: which rows each section has for this NPC,
 * what they hold, and what still keeps the NPC from being saved. Usable input
 * goes straight into the definition, so the preview and the sub-screens always
 * see the current state; unusable input is kept as typed, with the reason.
 */
public final class NpcForm {

    /** A row that cannot be saved yet. */
    public record Problem(FormSection section, FormField field, FormText text) {}

    private final NpcDefinition npc;
    private final EditorCatalog catalog;
    private final Map<String, String> drafts = new HashMap<>();
    private final Map<String, FormText> errors = new HashMap<>();
    /** Lines as rows, so a line that is empty for a moment does not vanish while someone types. */
    private final Map<NpcVoice.Moment, List<String>> lines = new EnumMap<>(NpcVoice.Moment.class);

    public NpcForm(NpcDefinition npc, EditorCatalog catalog) {
        this.npc = npc;
        this.catalog = catalog == null ? EditorCatalog.EMPTY : catalog;
        if (npc.getDisplay() == null) npc.setDisplay(new NpcDisplay());
        if (npc.getStats() == null) npc.setStats(new NpcStats());
        if (npc.getAi() == null) npc.setAi(new NpcAi());
        if (npc.getInventory() == null) npc.setInventory(new NpcInventory());
        for (NpcVoice.Moment moment : NpcVoice.Moment.values()) {
            lines.put(moment, new ArrayList<>(npc.getVoice() == null
                    ? List.of() : npc.getVoice().linesFor(moment)));
        }
    }

    public NpcDefinition npc() { return npc; }
    public EditorCatalog catalog() { return catalog; }

    /** The rows of a section, for the NPC as it is now. */
    public List<FormField> fields(FormSection section, boolean all) {
        List<FormField> rows = new FormRows(this).build(section);
        return all ? rows : rows.stream().filter(row -> !row.isAdvanced()).toList();
    }

    /** What the row shows: the definition's value, or the text that could not be used yet. */
    public String value(FormField field) {
        String draft = drafts.get(field.id());
        return draft != null ? draft : field.read();
    }

    /** The reason the row's text is not usable, or null. */
    public FormText error(FormField field) { return errors.get(field.id()); }

    /** @return whether the value is usable and now part of the definition */
    public boolean set(FormField field, String value) {
        String text = value == null ? "" : value;
        try {
            field.write(text);
        } catch (FormField.FormException refused) {
            return refuse(field, text, refused.text());
        } catch (IllegalArgumentException | IllegalStateException refused) {
            return refuse(field, text, FormText.literal(refused.getMessage()));
        }
        drafts.remove(field.id());
        errors.remove(field.id());
        return true;
    }

    private boolean refuse(FormField field, String text, FormText reason) {
        drafts.put(field.id(), text);
        errors.put(field.id(), reason);
        return false;
    }

    /** Steps a CHOICE row to its next option, or flips a TOGGLE. */
    public void step(FormField field, int direction) {
        String now = value(field);
        if (field.kind() == FormField.Kind.TOGGLE) {
            set(field, String.valueOf(!Boolean.parseBoolean(now)));
            return;
        }
        int at = 0;
        for (int i = 0; i < field.options().size(); i++) {
            if (field.options().get(i).value().equals(now)) at = i;
        }
        if (!field.options().isEmpty()) {
            set(field, field.options().get(Math.floorMod(at + direction, field.options().size())).value());
        }
    }

    /** Everything that keeps the NPC from being saved, in the order of the sections. */
    public List<Problem> problems() {
        List<Problem> found = new ArrayList<>();
        for (FormSection section : FormSection.values()) {
            for (FormField field : fields(section, true)) {
                FormText error = errors.get(field.id());
                if (error == null && field.isRequired() && value(field).isBlank()) {
                    error = FormText.of("error.required");
                }
                if (error != null) found.add(new Problem(section, field, error));
            }
        }
        return found;
    }

    /** Drops what an author switched on but left empty, so the file stays short. */
    public void tidy() {
        if (npc.getVoice() != null && npc.getVoice().isSilent()) npc.setVoice(null);
        if (npc.getAvailability() != null && npc.getAvailability().getConditions().isEmpty()) {
            npc.setAvailability(null);
        }
    }

    // ---- for the rows ----

    List<String> lines(NpcVoice.Moment moment) { return lines.get(moment); }

    NpcVoice voice() {
        if (npc.getVoice() == null) npc.setVoice(new NpcVoice());
        return npc.getVoice();
    }

    void commitLines(NpcVoice.Moment moment) {
        List<String> said = lines.get(moment);
        if (npc.getVoice() == null && said.stream().allMatch(String::isBlank)) return;
        voice().setLinesFor(moment, said);
    }

    List<DialogueCondition> conditions() {
        return npc.getAvailability() == null ? List.of() : npc.getAvailability().getConditions();
    }

    /** Rows of a list move up when one goes, so what was typed into the old ones no longer fits. */
    void forget(String idPrefix) {
        drafts.keySet().removeIf(id -> id.startsWith(idPrefix));
        errors.keySet().removeIf(id -> id.startsWith(idPrefix));
    }
}

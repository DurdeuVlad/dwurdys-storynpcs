package com.storynpcs.editor.npc;

import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcStats;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.world.WorldForm;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The NPC editor without its screen: which rows each section has for this NPC,
 * what they hold, and what still keeps the NPC from being saved. Usable input
 * goes straight into the definition, so the preview and the sub-screens always
 * see the current state; unusable input is kept as typed, with the reason.
 */
public final class NpcForm extends FormInput {

    /** A row that cannot be saved yet. */
    public record Problem(FormSection section, FormField field, FormText text) {}

    private final NpcDefinition npc;
    private EditorCatalog catalog;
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

    /** A conversation was made or renamed from this editor. */
    public void knowDialogue(String id, String title) {
        catalog = catalog.with(FormField.Source.DIALOGUE, new EditorCatalog.Entry(id, title));
    }

    /** The rows of a section, for the NPC as it is now. */
    public List<FormField> fields(FormSection section, boolean all) {
        List<FormField> rows = new FormRows(this).build(section);
        return all ? rows : rows.stream().filter(row -> !row.isAdvanced()).toList();
    }

    /** Everything that keeps the NPC from being saved, in the order of the sections. */
    public List<Problem> problems() {
        List<Problem> found = new ArrayList<>();
        for (FormSection section : FormSection.values()) {
            for (FormField field : fields(section, true)) {
                FormText error = problemOf(field);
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

    /** Null where nobody stands anywhere, such as in a test. */
    private WorldForm.Whereabouts here;

    public void setHere(WorldForm.Whereabouts here) { this.here = here; }

    WorldForm.Whereabouts here() { return here; }

    // ---- for the rows ----

    /** The part of the day that is open on its page, the object itself. */
    private Object openInDay;

    boolean isOpenInDay(Object step) { return openInDay == step; }

    void toggleInDay(Object step) { openInDay = openInDay == step ? null : step; }

    /** The phases and attacks that are open on the boss page, each the object itself: numbers change when one goes. */
    private final java.util.Set<Object> openInBoss = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    boolean isOpenInBoss(Object phaseOrAttack) { return openInBoss.contains(phaseOrAttack); }

    void openInBoss(Object phaseOrAttack) { closeOthersThan(phaseOrAttack); }

    void toggleInBoss(Object phaseOrAttack) {
        if (!openInBoss.remove(phaseOrAttack)) closeOthersThan(phaseOrAttack);
    }

    /** One attack at a time, and one phase: otherwise the page gets endless. */
    private void closeOthersThan(Object opened) {
        openInBoss.removeIf(open -> open.getClass() == opened.getClass());
        openInBoss.add(opened);
    }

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
}

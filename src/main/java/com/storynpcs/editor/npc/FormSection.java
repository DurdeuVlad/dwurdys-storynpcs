package com.storynpcs.editor.npc;

import com.storynpcs.editor.form.FormText;
import java.util.Locale;

/** The entries of the NPC editor's sidebar, in order. */
public enum FormSection {
    LOOK, TALK, FIGHT, BOSS, MOVEMENT, DAY, ROLE, ITEMS, AVAILABILITY, RULES;

    public FormText label() {
        return FormText.of("section." + name().toLowerCase(Locale.ROOT));
    }
}

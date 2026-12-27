package com.storynpcs.editor.form;

import java.util.HashMap;
import java.util.Map;

/**
 * What an author typed into a form. Usable input goes straight into the
 * definition; unusable input is kept as typed, with the reason.
 */
public abstract class FormInput {

    private final Map<String, String> drafts = new HashMap<>();
    private final Map<String, FormText> errors = new HashMap<>();
    private String focus;

    /** What the world has to choose from. */
    public abstract EditorCatalog catalog();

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
            write(field, text);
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

    protected void write(FormField field, String text) { field.write(text); }

    /** Runs what a button of the form does to the definition. */
    public void run(Runnable change) { change.run(); }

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

    /** Asks for the cursor in a row's text box, such as one that a button just added. */
    protected void focusOn(String fieldId) { focus = fieldId; }

    /** The row that wants the cursor, once; null when there is none. */
    public String takeFocus() {
        String wanted = focus;
        focus = null;
        return wanted;
    }

    /** What keeps this row from being saved, or null. */
    protected FormText problemOf(FormField field) {
        FormText error = errors.get(field.id());
        return error == null && field.isRequired() && value(field).isBlank() ? FormText.of("error.required") : error;
    }

    /** Rows of a list move up when one goes, so what was typed into the old ones no longer fits. */
    public void forget(String idPrefix) {
        drafts.keySet().removeIf(id -> id.startsWith(idPrefix));
        errors.keySet().removeIf(id -> id.startsWith(idPrefix));
    }
}

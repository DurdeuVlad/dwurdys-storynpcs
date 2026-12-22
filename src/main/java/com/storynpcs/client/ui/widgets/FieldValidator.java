package com.storynpcs.client.ui.widgets;

import static com.storynpcs.client.ui.UiText.tr;

/**
 * Pure validation contract for {@link FormRow} (issue #199): returns null (or
 * throws nothing) when the value is acceptable, otherwise a short error
 * string rendered inline under the field.
 */
@FunctionalInterface
public interface FieldValidator {

    /** @return null when valid, an error message otherwise. */
    String validate(String value);

    /** Composes validators; the first failure wins. */
    static FieldValidator all(FieldValidator... validators) {
        return value -> {
            for (FieldValidator v : validators) {
                String error = v.validate(value);
                if (error != null) {
                    return error;
                }
            }
            return null;
        };
    }

    static FieldValidator required(String label) {
        return value -> value == null || value.isBlank() ? tr("gui.storynpcs.field_validator.is_required", label) : null;
    }

    static FieldValidator maxLength(int max) {
        return value -> value != null && value.length() > max
                ? tr("gui.storynpcs.field_validator.must_be_at_most_characters", max) : null;
    }

    /** Namespaced-id shape ([a-z0-9_.-]+:[a-z0-9_/.-]+) — the repo's id convention. */
    static FieldValidator namespacedId() {
        return value -> value == null || value.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")
                ? null : tr("gui.storynpcs.field_validator.expected_namespace_id_e_g_storynpcs");
    }

    /**
     * What {@code NamespacedId.of} accepts: a bare path (defaults the
     * namespace) or namespace:path. Use for fields whose commit path goes
     * through that parser — stricter checks would flag values the model
     * accepts.
     */
    static FieldValidator namespacedOrBare() {
        return value -> value == null || value.matches("([a-z0-9_.-]+:)?[a-z0-9_/.-]+")
                ? null : tr("gui.storynpcs.field_validator.expected_id_e_g_emerald_or");
    }
}

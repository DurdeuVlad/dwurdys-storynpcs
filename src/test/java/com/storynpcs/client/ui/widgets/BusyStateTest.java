package com.storynpcs.client.ui.widgets;

import com.storynpcs.client.ui.UiText;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** #199: pending flag lifecycle + timeout escape hatch. */
class BusyStateTest {

    @Test
    @DisplayName("begin marks pending until end() or timeout")
    void lifecycle() {
        BusyState b = new BusyState();
        assertFalse(b.isPending(0));

        b.begin(1000, 5000);
        assertTrue(b.isPending(5999));
        assertFalse(b.isPending(6000), "timeout must release a dropped reply");

        b.begin(1000, 5000);
        b.end();
        assertFalse(b.isPending(1001), "server reply clears pending");
    }

    @Test
    @DisplayName("FieldValidator composition and built-ins")
    void validators() {
        FieldValidator v = FieldValidator.all(
                FieldValidator.required("Name"),
                FieldValidator.maxLength(3),
                FieldValidator.namespacedId());
        assertEquals(UiText.tr("gui.storynpcs.field_validator.is_required", "Name"), v.validate("  "));
        assertEquals(UiText.tr("gui.storynpcs.field_validator.must_be_at_most_characters", 3), v.validate("a:bcd"));
        assertEquals(UiText.tr("gui.storynpcs.field_validator.expected_namespace_id_e_g_storynpcs"), v.validate("abc"));
        assertNull(v.validate("a:b"));
        assertNull(FieldValidator.namespacedId().validate(null));
    }
}

package com.storynpcs.domain.role;

import java.util.Locale;
import java.util.Optional;

/**
 * The player-facing services an NPC can offer. Used by the plain right-click
 * and by the {@code OPEN_ROLE} dialogue action, so "Show me your wares" in a
 * conversation opens the same screen a silent shopkeeper opens on interact.
 */
public enum NpcRoleKind {
    /** First configured service in declaration order. */
    AUTO,
    TRADER,
    BANKER,
    TRANSPORTER,
    COMPANION,
    ITEM_GIVER,
    POSTMAN,
    TRAINER,
    BLACKSMITH,
    AUCTIONEER;

    /** Blank parses as {@link #AUTO}; an unknown name is empty. */
    public static Optional<NpcRoleKind> parse(String raw) {
        if (raw == null || raw.isBlank()) return Optional.of(AUTO);
        try {
            return Optional.of(valueOf(raw.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
    }
}

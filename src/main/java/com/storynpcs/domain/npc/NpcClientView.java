package com.storynpcs.domain.npc;

import java.util.Optional;

/**
 * The part of an NPC definition a client needs to draw the NPC: id, display (skin, model,
 * name, title, tint, parts) and marks. The server syncs it per entity because clients have no
 * definition registry of their own. Everything else (dialogue, stats, AI, inventory, scripts)
 * stays at its default and never leaves the server.
 */
public final class NpcClientView {

    /** Synced entity strings are capped at 32767 chars; stay safely below. */
    public static final int MAX_JSON_LENGTH = 32000;

    private NpcClientView() {}

    /** Render view JSON for {@code definition}, or "" when it cannot be produced within the cap. */
    public static String toJson(NpcDefinition definition) {
        if (definition == null) return "";
        NpcDefinition view = new NpcDefinition();
        view.setId(definition.getId());
        view.setDisplay(definition.getDisplay());
        view.setMarks(definition.getEffectiveMarks());
        try {
            String json = NpcDefinitionSerde.toJson(view);
            return json.length() < MAX_JSON_LENGTH ? json : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    public static Optional<NpcDefinition> fromJson(String json) {
        if (json == null || json.isEmpty()) return Optional.empty();
        return NpcDefinitionSerde.fromJson(json);
    }
}

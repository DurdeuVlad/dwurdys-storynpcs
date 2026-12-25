package com.storynpcs.migration.cnpc;

import com.storynpcs.migration.FieldMappingRegistry.Action;
import com.storynpcs.migration.FieldMappingRegistry.FieldMapping;

import java.util.ArrayList;
import java.util.List;

/**
 * What became of the settings of one NPC, dialog or quest. A lost setting is
 * written the way a player would say it, because the import command shows it.
 */
final class CnpcNotes {

    private static final String EVIDENCE = "cnpc-import";

    private final List<FieldMapping> all = new ArrayList<>();

    /** Brought over. */
    void kept(String key, String target) {
        all.add(new FieldMapping("cnpc:" + key, Action.MIGRATED, "became " + target, EVIDENCE));
    }

    /** Not brought over, and somebody may miss it. */
    void lost(String key, String what) {
        FieldMapping entry = new FieldMapping("cnpc:" + key, Action.UNSUPPORTED, what, EVIDENCE);
        if (!all.contains(entry)) all.add(entry);
    }

    /** Not brought over because nothing is lost by it. */
    void ignored(String key, String why) {
        all.add(new FieldMapping("cnpc:" + key, Action.IGNORED, why, EVIDENCE));
    }

    List<FieldMapping> list() {
        return List.copyOf(all);
    }
}

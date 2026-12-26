package com.storynpcs.migration.cnpc;

import com.storynpcs.migration.FieldMappingRegistry.Action;
import com.storynpcs.migration.FieldMappingRegistry.FieldMapping;
import com.storynpcs.migration.ImportReport;
import com.storynpcs.migration.ImportReport.StepResult;
import com.storynpcs.migration.ImportReport.StepResult.Outcome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * What an import from CustomNPCs means for the player: how much came over, and
 * for each NPC, conversation or quest what did not.
 */
public record CnpcImportSummary(ImportReport report, List<Loss> playerLosses) {

    public CnpcImportSummary(ImportReport report) {
        this(report, List.of());
    }

    /** What one definition lost. */
    public record Loss(String name, List<String> what) {
        public String line() {
            return name + ": " + String.join("; ", what);
        }
    }

    private static final Map<String, String[]> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put("npc", new String[] {"NPC", "NPCs"});
        KINDS.put("dialogue", new String[] {"conversation", "conversations"});
        KINDS.put("quest", new String[] {"quest", "quests"});
        KINDS.put("script", new String[] {"script", "scripts"});
        KINDS.put("scene", new String[] {"scene", "scenes"});
        KINDS.put("transport", new String[] {"place to travel to", "places to travel to"});
        KINDS.put("recipe", new String[] {"recipe", "recipes"});
        KINDS.put("faction", new String[] {"faction", "factions"});
    }

    /** "3 NPCs, 1 quest", for the definitions with this outcome; "nothing" when there are none. */
    public String count(Outcome outcome) {
        List<String> parts = new ArrayList<>();
        KINDS.forEach((family, name) -> {
            long count = report.steps().stream()
                    .filter(step -> step.outcome() == outcome && family.equals(step.family())).count();
            if (count > 0) parts.add(count + " " + name[count == 1 ? 0 : 1]);
        });
        return parts.isEmpty() ? "nothing" : String.join(", ", parts);
    }

    public boolean any(Outcome outcome) {
        return report.count(outcome) > 0;
    }

    /** From how many definitions on a shared loss is told once instead of at each of them. */
    private static final int SHARED_BY = 3;
    private static final int NAMES_SHOWN = 3;

    /**
     * Files and definitions that did not come over at all, first; then what
     * many share; then single settings.
     */
    public List<Loss> losses() {
        List<Loss> losses = new ArrayList<>();
        for (StepResult step : report.steps()) {
            if (step.outcome() == Outcome.QUARANTINED || step.outcome() == Outcome.FAILED) {
                losses.add(new Loss(step.sourceName(), List.of("not brought over: " + step.detail())));
            }
        }
        Map<String, List<String>> whatOf = new LinkedHashMap<>();
        Map<String, List<String>> whoLost = new LinkedHashMap<>();
        for (StepResult step : report.steps()) {
            if (step.outcome() != Outcome.APPLIED && step.outcome() != Outcome.WOULD_APPLY) continue;
            String name = shortName(step.sourceName());
            ofAction(step, Action.UNSUPPORTED).map(field -> field.note()).distinct().forEach(note -> {
                        whatOf.computeIfAbsent(name, key -> new ArrayList<>()).add(note);
                        whoLost.computeIfAbsent(note, key -> new ArrayList<>()).add(name);
                    });
        }
        whoLost.forEach((note, names) -> {
            if (names.size() < SHARED_BY) return;
            losses.add(new Loss(several(names), List.of(note)));
            names.forEach(name -> whatOf.get(name).remove(note));
        });
        whatOf.forEach((name, what) -> {
            if (!what.isEmpty()) losses.add(new Loss(name, what));
        });
        losses.addAll(playerLosses);
        return losses;
    }

    /** "Mara, Smith, Raider", or "Mara, Smith, Raider and 40 more". */
    private static String several(List<String> names) {
        if (names.size() <= NAMES_SHOWN + 1) return String.join(", ", names);
        return String.join(", ", names.subList(0, NAMES_SHOWN)) + " and " + (names.size() - NAMES_SHOWN) + " more";
    }

    private static String shortName(String sourceName) {
        return sourceName.replaceFirst(" \\([^()]*\\)$", "");
    }

    /** Everything, for the file next to the world. */
    public String fullText() {
        StringBuilder text = new StringBuilder("StoryNPCs: import from CustomNPCs\n");
        text.append("From: ").append(report.source().origin()).append('\n');
        text.append(report.dryRun() ? "This was only a look; nothing was changed.\n\n" : "\n");
        for (Outcome outcome : Outcome.values()) {
            if (!any(outcome)) continue;
            text.append(switch (outcome) {
                case WOULD_APPLY -> "Can be brought over: ";
                case APPLIED -> "Brought over: ";
                case SKIPPED -> "Already here and left as they are: ";
                case QUARANTINED -> "Could not be used: ";
                case FAILED -> "Failed: ";
                case ROLLED_BACK -> "Taken back after a failure: ";
            }).append(outcome == Outcome.QUARANTINED ? report.count(outcome) + " files or definitions" : count(outcome))
                    .append('\n');
        }
        if (!report.failureReason().isBlank()) text.append("Failure: ").append(report.failureReason()).append('\n');
        if (!playerLosses.isEmpty()) {
            text.append("\nPlayers\n");
            playerLosses.forEach(loss -> text.append("  not brought over: ").append(loss.line()).append('\n'));
        }
        for (StepResult step : report.steps()) {
            text.append('\n').append(step.sourceName());
            if (step.resolvedId() != null) text.append(" -> ").append(step.resolvedId());
            text.append('\n');
            if (step.outcome() == Outcome.QUARANTINED || step.outcome() == Outcome.FAILED) {
                text.append("  NOT BROUGHT OVER: ").append(step.detail()).append('\n');
                continue;
            }
            if (step.outcome() == Outcome.SKIPPED) {
                text.append("  left as it is: ").append(step.detail()).append('\n');
                continue;
            }
            for (Action action : List.of(Action.UNSUPPORTED, Action.MIGRATED)) {
                ofAction(step, action).forEach(field -> text
                        .append(action == Action.UNSUPPORTED ? "  not brought over: " : "  brought over: ")
                        .append(field.note()).append("  [").append(key(field)).append("]\n"));
            }
            // Dozens per NPC, all of them minor: one line for each reason.
            Map<String, List<String>> ignored = new LinkedHashMap<>();
            ofAction(step, Action.IGNORED).forEach(field ->
                    ignored.computeIfAbsent(field.note(), why -> new ArrayList<>()).add(key(field)));
            ignored.forEach((why, keys) -> text.append("  left out, ").append(why).append(": ")
                    .append(String.join(", ", keys)).append('\n'));
        }
        return text.toString();
    }

    private static Stream<FieldMapping> ofAction(StepResult step, Action action) {
        return step.fieldMappings().stream()
                .filter(field -> field.action() == action && field.fieldPath().startsWith("cnpc:"));
    }

    private static String key(FieldMapping field) {
        return field.fieldPath().substring("cnpc:".length());
    }
}

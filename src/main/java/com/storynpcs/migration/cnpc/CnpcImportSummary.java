package com.storynpcs.migration.cnpc;

import com.storynpcs.migration.FieldMappingRegistry.Action;
import com.storynpcs.migration.ImportReport;
import com.storynpcs.migration.ImportReport.StepResult;
import com.storynpcs.migration.ImportReport.StepResult.Outcome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What an import from CustomNPCs means for the player: how much came over, and
 * for each NPC, conversation or quest what did not.
 */
public record CnpcImportSummary(ImportReport report) {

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

    /** Files and definitions that did not come over at all, first; then single settings. */
    public List<Loss> losses() {
        List<Loss> losses = new ArrayList<>();
        for (StepResult step : report.steps()) {
            if (step.outcome() == Outcome.QUARANTINED || step.outcome() == Outcome.FAILED) {
                losses.add(new Loss(step.sourceName(), List.of("not brought over: " + step.detail())));
            }
        }
        for (StepResult step : report.steps()) {
            if (step.outcome() != Outcome.APPLIED && step.outcome() != Outcome.WOULD_APPLY) continue;
            List<String> what = step.fieldMappings().stream()
                    .filter(field -> field.action() == Action.UNSUPPORTED && field.fieldPath().startsWith("cnpc:"))
                    .map(field -> field.note()).distinct().toList();
            if (!what.isEmpty()) losses.add(new Loss(shortName(step.sourceName()), what));
        }
        return losses;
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
            for (Action action : List.of(Action.UNSUPPORTED, Action.MIGRATED, Action.IGNORED)) {
                step.fieldMappings().stream()
                        .filter(field -> field.action() == action && field.fieldPath().startsWith("cnpc:"))
                        .forEach(field -> text.append(switch (action) {
                            case UNSUPPORTED -> "  not brought over: ";
                            case MIGRATED -> "  brought over: ";
                            default -> "  left out, no loss: ";
                        }).append(field.note()).append("  [").append(field.fieldPath().substring(5)).append("]\n"));
            }
        }
        return text.toString();
    }
}

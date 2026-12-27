package com.storynpcs.yaml;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.integration.OutsideKind;

import java.util.List;

/** Checks steps and rewards, wherever they are written. The owner begins each message, such as "Quest 'a:b'". */
final class QuestPartChecks {

    private QuestPartChecks() {}

    static void step(String owner, QuestObjective step, DefinitionRegistry registry, ValidationResult result) {
        if (step.getId() == null || step.getId().isBlank()) {
            result.addError("QUEST_OBJ_ID_MISSING", owner + " objective is missing id");
        }
        String where = owner + " objective '" + step.getId() + "'";
        String target = step.getTarget();
        boolean hasTarget = target != null && !target.isBlank();
        if (!hasTarget) result.addError("QUEST_OBJ_TARGET_MISSING", where + " is missing target");
        if (step.getRequiredCount() <= 0 || step.getRequiredCount() > QuestProgressState.MAX_OBJECTIVE_COUNT) {
            result.addError("QUEST_OBJ_COUNT_INVALID", String.format(
                    "%s requiredCount must be between 1 and %d (found %d)", where,
                    QuestProgressState.MAX_OBJECTIVE_COUNT, step.getRequiredCount()));
        }
        if (step.getType() == null) return;
        if (hasTarget) target(where, step, result);
        if (step.getType() == QuestObjective.Type.CUSTOM && !step.getCustomType().isBlank()) {
            DialogueGraphValidator.checkKind(result, where, "QUEST_OBJ_KIND_UNKNOWN", step.getCustomType(),
                    OutsideKind.Use.STEP);
        }
        if (!QuestTargets.isGuide(step.getGuide())) {
            result.addWarning("QUEST_GUIDE_UNKNOWN", String.format("%s guide '%s' is no place an arrow can lead to."
                    + " Use a transport location id, x,y,z, place: with the name of a quest"
                    + " location block, npc: with an NPC id, or none", where, step.getGuide()));
        }
        region(where, step, registry, result);
    }

    private static void target(String where, QuestObjective step, ValidationResult result) {
        String target = step.getTarget();
        switch (step.getType()) {
            case VISIT_LOCATION -> {
                if (QuestTargets.parsePlace(target).isEmpty()) {
                    result.addWarning("QUEST_VISIT_NOT_TRACKED", String.format(
                            "%s target '%s' is a description, so only a dialogue, script, or command can complete it."
                                    + " Use a transport location id, x,y,z, biome:, structure:, dimension:, or place:"
                                    + " with the name of a quest location block to track it", where, target));
                }
            }
            case CRAFT_ITEM, FISH_ITEM -> {
                if (!QuestTargets.isThing(target)) {
                    result.addError("QUEST_OBJ_ITEM_INVALID", String.format(
                            "%s target '%s' must be an item id, a tag such as #minecraft:fishes, or * for any item",
                            where, target));
                }
            }
            case USE_BLOCK -> {
                if (!QuestTargets.isBlock(target)) {
                    result.addError("QUEST_OBJ_BLOCK_INVALID", String.format(
                            "%s target '%s' must be a block id, a tag such as #minecraft:beds, x,y,z of one block,"
                                    + " or * for any block", where, target));
                }
            }
            default -> { }
        }
    }

    private static void region(String where, QuestObjective step, DefinitionRegistry registry, ValidationResult result) {
        if (step.getRegion().isBlank()) return;
        if (!step.getType().canBeInRegion()) {
            result.addWarning("QUEST_OBJ_REGION_UNUSED", String.format(
                    "%s has a region, which steps of the type %s do not look at", where, step.getType()));
            return;
        }
        boolean known;
        try {
            known = registry.getRegion(NamespacedId.of(step.getRegion())).isPresent();
        } catch (IllegalArgumentException malformed) {
            known = false;
        }
        if (!known) {
            result.addWarning("QUEST_OBJ_REGION_NOT_FOUND", String.format(
                    "%s names the unknown region '%s', so it counts anywhere", where, step.getRegion()));
        }
    }

    static void rewards(String owner, List<QuestReward> rewards, DefinitionRegistry registry, ValidationResult result) {
        if (rewards == null) return;
        for (QuestReward reward : rewards) reward(owner, reward, registry, result);
        if (rewards.stream().filter(QuestReward::isPick).count() == 1) {
            result.addWarning("QUEST_REWARD_PICK_SINGLE", owner
                    + " has only one reward to pick, so players simply get it. Mark at least two with pick");
        }
    }

    private static void reward(String owner, QuestReward reward, DefinitionRegistry registry, ValidationResult result) {
        if (reward.getChance() < 1 || reward.getChance() > QuestReward.ALWAYS) {
            result.addError("QUEST_REWARD_CHANCE_INVALID", String.format(
                    "%s reward '%s' chance must be between 1 and 100 (found %d)", owner, reward.getTarget(),
                    reward.getChance()));
        }
        if (reward.getType() != QuestReward.Type.EXPERIENCE
                && (reward.getTarget() == null || reward.getTarget().isBlank())) {
            result.addError("QUEST_REWARD_TARGET_MISSING", owner + " reward is missing target");
        } else if (reward.getType() == QuestReward.Type.CUSTOM) {
            DialogueGraphValidator.checkKind(result, owner + " reward", "QUEST_REWARD_KIND_UNKNOWN",
                    reward.getCustomType(), OutsideKind.Use.REWARD);
            if (reward.getAmount() <= 0) {
                result.addError("QUEST_REWARD_AMOUNT_INVALID", String.format("%s reward '%s' needs an amount above 0",
                        owner, reward.getCustomType()));
            }
        } else if (reward.getType() == QuestReward.Type.TITLE) {
            NamespacedId title = NamespacedId.parse(reward.getTarget()).orElse(null);
            if (title == null) {
                result.addError("QUEST_REWARD_INVALID_ID", String.format("%s reward has invalid target id '%s'",
                        owner, reward.getTarget()));
            } else if (registry.getTitle(title).isEmpty()) {
                result.addWarning("QUEST_REWARD_TITLE_NOT_FOUND", String.format("%s reward names unknown title '%s'",
                        owner, title));
            }
        } else if (reward.getType() == QuestReward.Type.FACTION_POINTS) {
            try {
                NamespacedId factionId = NamespacedId.of(reward.getTarget());
                if (registry.getFaction(factionId).isEmpty()) {
                    result.addError("QUEST_REWARD_FACTION_NOT_FOUND", String.format(
                            "%s reward targets unknown faction '%s'", owner, factionId));
                }
            } catch (IllegalArgumentException malformed) {
                result.addError("QUEST_REWARD_INVALID_ID", String.format("%s reward has invalid target id '%s'",
                        owner, reward.getTarget()));
            }
        }
    }
}

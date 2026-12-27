package com.storynpcs.yaml;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.Quest;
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
        if (step.getType().hasEnemies()) encounter(where, step, registry, result);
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
        if (step.getType() == QuestObjective.Type.FINISH_DUNGEON) {
            com.storynpcs.domain.dungeon.DungeonAim.parse(step.getTarget())
                    .filter(aim -> aim.dungeon() != null && registry.getDungeon(aim.dungeon()).isEmpty())
                    .ifPresent(aim -> result.addWarning("QUEST_DUNGEON_NOT_FOUND",
                            String.format("%s asks for the unknown dungeon '%s'", where, aim.dungeon())));
        }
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
            case CRAFT_ITEM, FISH_ITEM, UPGRADE_ITEM -> {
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
            case FINISH_DUNGEON -> {
                if (com.storynpcs.domain.dungeon.DungeonAim.parse(target).isEmpty()) {
                    result.addError("QUEST_OBJ_DUNGEON_INVALID", String.format(
                            "%s target '%s' must be a dungeon id, one with #difficulty behind it, or * for any dungeon",
                            where, target));
                }
            }
            default -> { }
        }
    }

    private static void encounter(String where, QuestObjective step, DefinitionRegistry registry, ValidationResult result) {
        String target = step.getTarget() == null ? "" : step.getTarget().trim();
        if (step.getType() == QuestObjective.Type.ESCORT_NPC) {
            if (!target.isEmpty() && !isNpc(target, registry)) {
                result.addWarning("QUEST_ESCORT_NPC_NOT_FOUND", String.format(
                        "%s escorts the unknown NPC '%s', so it never begins", where, target));
            }
            if (QuestTargets.parsePlace(step.getDestination()).isEmpty()) {
                result.addError("QUEST_ESCORT_DESTINATION_INVALID", String.format(
                        "%s destination '%s' must be a transport location id, x,y,z, region:, biome:, structure:,"
                                + " dimension:, or place: with the name of a quest location block",
                        where, step.getDestination()));
            }
        } else {
            if (!target.isEmpty() && !isNpc(target, registry) && !QuestTargets.isSpot(target)) {
                result.addError("QUEST_DEFEND_TARGET_INVALID", String.format(
                        "%s target '%s' must be an NPC id, a transport location id, x,y,z, region:, or place: with"
                                + " the name of a quest location block", where, target));
            }
            if (step.getEnemies().isEmpty()) {
                result.addWarning("QUEST_DEFEND_NO_ENEMIES", where
                        + " has no enemies, so every wave is won at once. List NPC or mob ids under enemies");
            }
        }
        for (String enemy : step.getEnemies()) {
            if (!isId(enemy)) {
                result.addError("QUEST_ENEMY_INVALID", String.format(
                        "%s enemy '%s' must be the id of an NPC or a mob", where, enemy));
            }
        }
        if (step.getEnemyCount() < 1 || step.getEnemyCount() > QuestObjective.MAX_ENEMIES
                || step.getAmbushes() < 1 || step.getAmbushes() > QuestObjective.MAX_AMBUSHES) {
            result.addError("QUEST_ENEMY_COUNT_INVALID", String.format(
                    "%s needs an enemyCount from 1 to %d and ambushes from 1 to %d (found %d and %d)", where,
                    QuestObjective.MAX_ENEMIES, QuestObjective.MAX_AMBUSHES, step.getEnemyCount(), step.getAmbushes()));
        }
    }

    private static boolean isId(String id) {
        try {
            NamespacedId.of(id);
            return true;
        } catch (RuntimeException malformed) {
            return false;
        }
    }

    private static boolean isNpc(String id, DefinitionRegistry registry) {
        return isId(id) && registry.getNpc(NamespacedId.of(id)).isPresent();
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

    static void timeLimit(String owner, int seconds, ValidationResult result) {
        if (seconds < 0 || seconds > Quest.MAX_TIME_LIMIT_SECONDS) {
            result.addError("QUEST_TIME_LIMIT_INVALID", String.format(
                    "%s timeLimitSeconds must be between 0 (no limit) and %d (found %d)", owner,
                    Quest.MAX_TIME_LIMIT_SECONDS, seconds));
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

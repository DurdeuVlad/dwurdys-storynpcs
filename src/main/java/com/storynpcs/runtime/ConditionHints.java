package com.storynpcs.runtime;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.integration.OutsideKind.Use;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.runtime.quest.QuestText;
import net.minecraft.network.chat.Component;

import java.util.Optional;

/** Tells a player what to do about a condition that they do not meet. */
public final class ConditionHints {

    private static final String KEY = "message.storynpcs.trainer.";

    private ConditionHints() {}

    /** Empty when that is not easily said. */
    public static Optional<Component> of(StoryNpcs mod, DialogueCondition condition) {
        String operator = condition.getOperator() == null ? "" : condition.getOperator().trim();
        String target = condition.getTarget().trim();
        return Optional.ofNullable(switch (condition.getType()) {
            case CUSTOM -> operator.equals(">=") || operator.equals("==") || operator.isEmpty()
                    ? OutsideMod.kind(condition.getCustomType(), Use.STEP)
                            .map(kind -> Component.translatable(kind.stepText(), mod.getIntegrations().name(kind, target)
                                    .orElseGet(() -> Component.literal(target)), condition.getValue()))
                            .orElse(null)
                    : null;
            case PLAYER_LEVEL -> operator.equals(">=")
                    ? PlayerText.of(KEY + "needs_level", condition.getValue()) : null;
            case LEVEL -> operator.equals(">=")
                    ? PlayerText.of(KEY + "needs_player_level", condition.getValue()) : null;
            case REGION_FOUND -> operator.equals("!=") ? null
                    : NamespacedId.parse(target).flatMap(mod.getRegistry()::getRegion)
                            .map(region -> PlayerText.of(KEY + "needs_region", region.getName())).orElse(null);
            case TITLE -> operator.equals("!=") ? null
                    : NamespacedId.parse(target).flatMap(mod.getRegistry()::getTitle)
                            .map(title -> PlayerText.of(KEY + "needs_title", title.getName())).orElse(null);
            case CHECK -> operator.equals(">=")
                    ? NamespacedId.parse(target).flatMap(mod.getRegistry()::getCheck)
                            .map(check -> PlayerText.of(KEY + "needs_check", check.getName(), condition.getValue())).orElse(null)
                    : null;
            case GEAR_LEVEL -> !operator.equals(">=") ? null : target.equals(QuestTargets.ANY)
                    ? PlayerText.of(KEY + "needs_gear", condition.getValue())
                    : PlayerText.of(KEY + "needs_gear_of", QuestText.item(target), condition.getValue());
            case DUNGEON -> operator.equals(">=")
                    ? PlayerText.of(KEY + "needs_dungeon", QuestText.dungeon(target, mod.getRegistry()), condition.getValue())
                    : null;
            case NPC_DEFEATS, BOSS_DROPS -> operator.equals(">=")
                    ? NamespacedId.parse(target).flatMap(mod.getRegistry()::getNpc)
                            .map(npc -> PlayerText.of(KEY + (condition.getType() == DialogueCondition.Type.NPC_DEFEATS
                                    ? "needs_defeats" : "needs_drops"), npc.getDisplay().getName(), condition.getValue()))
                            .orElse(null)
                    : null;
            case QUEST_STATUS -> "COMPLETED".equalsIgnoreCase(condition.getValue()) && !operator.equals("!=")
                    ? NamespacedId.parse(target).flatMap(mod.getRegistry()::getQuest)
                            .map(quest -> PlayerText.of(KEY + "needs_quest", QuestText.title(quest))).orElse(null)
                    : null;
            case HAS_ITEM -> PlayerText.of(KEY + "needs_item", condition.getValue(), QuestText.item(target));
            default -> null;
        });
    }
}

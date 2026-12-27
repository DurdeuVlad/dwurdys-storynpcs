package com.storynpcs.runtime.quest;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.integration.Integrations;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.integration.OutsideNames;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Player-facing wording for quests: "Defeat Zombie", never "obj_1: 3". */
public final class QuestText {

    private static final String KEY = "quest.storynpcs.";

    private QuestText() {}

    public static Component title(Quest quest) {
        String title = quest.getTitle();
        return Component.literal(title == null || title.isBlank() ? pretty(quest.getId().toString()) : title);
    }

    /** The authored description when there is one, otherwise a generated sentence. */
    public static MutableComponent objective(QuestObjective objective, DefinitionRegistry registry,
                                             OutsideNames names) {
        if (objective.getDescription() != null && !objective.getDescription().isBlank()) {
            return Component.literal(objective.getDescription());
        }
        String target = objective.getTarget() == null ? "" : objective.getTarget().trim();
        return switch (objective.getType()) {
            case KILL_ENTITY -> Component.translatable(KEY + "kill", killTarget(target, registry));
            case COLLECT_ITEM -> Component.translatable(
                    KEY + (objective.isConsume() ? "bring" : "collect"), item(target));
            case VISIT_LOCATION -> Component.translatable(KEY + "visit", place(target, registry));
            case TALK_TO_NPC -> Component.translatable(KEY + "talk", npc(target, registry));
            case CUSTOM -> OutsideMod.kind(objective.getCustomType(), OutsideKind.Use.STEP)
                    .map(kind -> Component.translatable(kind.stepText(), name(kind, target, names),
                            objective.getRequiredCount()))
                    .orElseGet(() -> Component.literal(pretty(target)));
        };
    }

    /** Rewards worth telling the player about; commands stay silent, and so does what no mod is there to give. */
    public static List<Component> rewards(Quest quest, DefinitionRegistry registry, Integrations mods) {
        return quest.getRewards() == null ? List.of() : rewards(quest.getRewards(), registry, mods);
    }

    public static List<Component> rewards(List<QuestReward> rewards, DefinitionRegistry registry, Integrations mods) {
        List<Component> out = new ArrayList<>();
        for (QuestReward reward : rewards) {
            if (reward == null || reward.getType() == null) continue;
            if (reward.getType() == QuestReward.Type.COMMAND) continue;
            if (reward.getType() == QuestReward.Type.CUSTOM && OutsideMod.kind(reward.getCustomType(),
                    OutsideKind.Use.REWARD).filter(mods::works).isEmpty()) continue;
            out.add(reward(reward, registry, mods));
        }
        return out;
    }

    public static Component reward(QuestReward reward, DefinitionRegistry registry, OutsideNames names) {
        return switch (reward.getType()) {
            case EXPERIENCE -> Component.translatable(KEY + "reward.experience", reward.getAmount());
            case ITEM -> Component.translatable(KEY + "reward.item", reward.getAmount(), item(reward.getTarget()));
            case FACTION_POINTS -> Component.translatable(KEY + "reward.faction",
                    faction(reward.getTarget(), registry),
                    (reward.getAmount() > 0 ? "+" : "") + reward.getAmount());
            case TITLE -> Component.translatable(KEY + "reward.title", id(reward.getTarget())
                    .flatMap(registry::getTitle).map(title -> Component.literal(title.getName()).withColor(title.getColor()))
                    .orElseGet(() -> Component.literal(pretty(reward.getTarget()))));
            case COMMAND -> Component.literal("/" + reward.getTarget());
            case CUSTOM -> OutsideMod.kind(reward.getCustomType(), OutsideKind.Use.REWARD)
                    .map(kind -> outsideReward(kind, reward.getTarget(), reward.getAmount(), names))
                    .orElseGet(() -> Component.literal(reward.getAmount() + " x " + pretty(reward.getTarget())));
        };
    }

    public static Component outsideReward(OutsideKind kind, String target, int amount, OutsideNames names) {
        return Component.translatable(kind.rewardText(), amount, name(kind, target, names));
    }

    private static Component name(OutsideKind kind, String target, OutsideNames names) {
        return names.name(kind, target).orElseGet(() -> Component.literal(pretty(target)));
    }

    private static Component killTarget(String target, DefinitionRegistry registry) {
        if (target.startsWith("#")) return Component.literal(pretty(target.substring(1)));
        if (target.startsWith(QuestTargets.FACTION_PREFIX)) {
            return Component.translatable(KEY + "faction_member",
                    faction(target.substring(QuestTargets.FACTION_PREFIX.length()), registry));
        }
        var id = ResourceLocation.tryParse(QuestTargets.namespaced(target));
        var type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        return type != null ? type.getDescription() : npc(target, registry);
    }

    public static Component item(String target) {
        if (target == null) return Component.empty();
        if (target.startsWith("#")) return Component.literal(pretty(target.substring(1)));
        var id = ResourceLocation.tryParse(target.trim());
        var item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return item != null ? item.getDescription() : Component.literal(pretty(target));
    }

    private static Component npc(String target, DefinitionRegistry registry) {
        return id(target).flatMap(registry::getNpc)
                .map(n -> n.getDisplay() == null ? null : n.getDisplay().getName())
                .filter(n -> !n.isBlank())
                .<Component>map(Component::literal)
                .orElseGet(() -> Component.literal(pretty(target)));
    }

    private static Component faction(String target, DefinitionRegistry registry) {
        return id(target).flatMap(registry::getFaction)
                .map(f -> f.getName())
                .filter(n -> n != null && !n.isBlank())
                .<Component>map(Component::literal)
                .orElseGet(() -> Component.literal(pretty(target)));
    }

    private static Component place(String target, DefinitionRegistry registry) {
        var place = QuestTargets.parsePlace(target).orElse(null);
        if (place == null) return Component.literal(target);
        return switch (place.kind()) {
            case TRANSPORT_LOCATION -> id(target).flatMap(registry::getTransportLocation)
                    .map(l -> l.getName())
                    .filter(n -> n != null && !n.isBlank())
                    .<Component>map(Component::literal)
                    .orElseGet(() -> Component.literal(pretty(target)));
            case COORDINATES -> Component.literal(
                    (long) place.x() + ", " + (long) place.y() + ", " + (long) place.z());
            case REGION -> Component.literal(id(place.id()).flatMap(registry::getRegion)
                    .map(region -> region.getName()).orElseGet(() -> pretty(place.id())));
            case QUEST_LOCATION -> Component.literal(place.id());
            case BIOME, DIMENSION, STRUCTURE -> {
                String kind = place.kind().name().toLowerCase(Locale.ROOT);
                var id = ResourceLocation.tryParse(place.id());
                yield id == null ? Component.literal(pretty(place.id().substring(1)))
                        : Component.translatableWithFallback(Util.makeDescriptionId(kind, id), pretty(place.id()));
            }
        };
    }

    private static java.util.Optional<NamespacedId> id(String raw) {
        try {
            return java.util.Optional.of(NamespacedId.of(raw.trim()));
        } catch (RuntimeException malformed) {
            return java.util.Optional.empty();
        }
    }

    /** "minecraft:village/plains_house" becomes "Plains house". */
    static String pretty(String id) {
        String s = id.substring(id.indexOf(':') + 1);
        s = s.substring(s.lastIndexOf('/') + 1).replace('_', ' ').trim();
        return s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}

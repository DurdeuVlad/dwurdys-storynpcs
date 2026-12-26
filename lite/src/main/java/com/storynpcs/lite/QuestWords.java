package com.storynpcs.lite;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.yaml.DefinitionRegistry;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.storynpcs.lite.Messages.word;

/** Quest wording for players. Item and mob names are sent as translations, so everyone reads their own language. */
final class QuestWords {
    private QuestWords() {}

    static Component objective(QuestObjective o, DefinitionRegistry registry, Messages messages) {
        if (o.getDescription() != null && !o.getDescription().isBlank()) return Component.text(o.getDescription());
        String target = o.getTarget() == null ? "" : o.getTarget().trim();
        return switch (o.getType()) {
            case KILL_ENTITY -> messages.get("defeat", word("target", kill(target, registry, messages)));
            case COLLECT_ITEM -> messages.get(o.isConsume() ? "bring" : "collect", word("target", item(target)));
            case VISIT_LOCATION -> messages.get("visit", word("target", pretty(target)));
            case TALK_TO_NPC -> messages.get("talk", word("target", npc(target, registry)));
            case CUSTOM -> Component.text(pretty(target));
        };
    }

    /** An objective with how far the player is. */
    static Component progress(QuestObjective o, int count, DefinitionRegistry registry, Messages messages) {
        return messages.get("objective", word("objective", objective(o, registry, messages)),
                word("count", count), word("needed", o.getRequiredCount()));
    }

    static List<Component> rewards(Quest quest, DefinitionRegistry registry, Messages messages) {
        List<Component> out = new ArrayList<>();
        if (quest.getRewards() == null) return out;
        for (QuestReward r : quest.getRewards()) {
            switch (r.getType()) {
                case EXPERIENCE -> out.add(messages.get("rewardExperience", word("amount", r.getAmount())));
                case ITEM -> out.add(messages.get("rewardItem", word("amount", r.getAmount()),
                        word("item", item(r.getTarget()))));
                case FACTION_POINTS -> out.add(messages.get("rewardFaction",
                        word("amount", (r.getAmount() > 0 ? "+" : "") + r.getAmount()),
                        word("faction", id(r.getTarget()).flatMap(registry::getFaction).map(f -> f.getName())
                                .orElseGet(() -> pretty(r.getTarget())))));
                case COMMAND -> { }
            }
        }
        return out;
    }

    private static Component kill(String target, DefinitionRegistry registry, Messages messages) {
        if (target.startsWith("#")) return Component.text(pretty(target.substring(1)));
        if (target.startsWith(QuestTargets.FACTION_PREFIX)) {
            String faction = target.substring(QuestTargets.FACTION_PREFIX.length());
            return messages.get("defeatFaction", word("faction", id(faction).flatMap(registry::getFaction)
                    .map(f -> f.getName()).orElseGet(() -> pretty(faction))));
        }
        NamespacedKey key = NamespacedKey.fromString(QuestTargets.namespaced(target));
        var type = key == null ? null : Registry.ENTITY_TYPE.get(key);
        return type != null ? Component.translatable(type.translationKey()) : npc(target, registry);
    }

    private static Component item(String target) {
        NamespacedKey key = target.startsWith("#") ? null : NamespacedKey.fromString(target.trim());
        var material = key == null ? null : Registry.MATERIAL.get(key);
        return material != null ? Component.translatable(material.translationKey())
                : Component.text(pretty(target.replace("#", "")));
    }

    private static Component npc(String target, DefinitionRegistry registry) {
        return Component.text(id(target).flatMap(registry::getNpc).map(n -> n.getDisplay().getName())
                .orElseGet(() -> pretty(target)));
    }

    static Optional<NamespacedId> id(String raw) {
        try {
            return Optional.of(NamespacedId.of(raw.trim()));
        } catch (RuntimeException malformed) {
            return Optional.empty();
        }
    }

    static String pretty(String id) {
        String s = id.substring(id.indexOf(':') + 1);
        s = s.substring(s.lastIndexOf('/') + 1).replace('_', ' ').trim();
        return s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}

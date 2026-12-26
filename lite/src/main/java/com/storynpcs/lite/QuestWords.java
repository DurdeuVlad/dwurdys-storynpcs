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

/** Quest wording for players. Item and mob names are sent as translations, so everyone reads their own language. */
final class QuestWords {
    private QuestWords() {}

    static Component objective(QuestObjective o, DefinitionRegistry registry) {
        if (o.getDescription() != null && !o.getDescription().isBlank()) return Component.text(o.getDescription());
        String target = o.getTarget() == null ? "" : o.getTarget().trim();
        return switch (o.getType()) {
            case KILL_ENTITY -> Component.text("Defeat ").append(kill(target, registry));
            case COLLECT_ITEM -> Component.text(o.isConsume() ? "Bring " : "Collect ").append(item(target));
            case VISIT_LOCATION -> Component.text("Go to " + pretty(target));
            case TALK_TO_NPC -> Component.text("Talk to ").append(npc(target, registry));
            case CUSTOM -> Component.text(pretty(target));
        };
    }

    static List<Component> rewards(Quest quest, DefinitionRegistry registry) {
        List<Component> out = new ArrayList<>();
        if (quest.getRewards() == null) return out;
        for (QuestReward r : quest.getRewards()) {
            switch (r.getType()) {
                case EXPERIENCE -> out.add(Component.text(r.getAmount() + " experience"));
                case ITEM -> out.add(Component.text(r.getAmount() + " x ").append(item(r.getTarget())));
                case FACTION_POINTS -> out.add(Component.text((r.getAmount() > 0 ? "+" : "") + r.getAmount() + " "
                        + id(r.getTarget()).flatMap(registry::getFaction).map(f -> f.getName())
                                .orElseGet(() -> pretty(r.getTarget()))));
                case COMMAND -> { }
            }
        }
        return out;
    }

    private static Component kill(String target, DefinitionRegistry registry) {
        if (target.startsWith("#")) return Component.text(pretty(target.substring(1)));
        if (target.startsWith(QuestTargets.FACTION_PREFIX)) {
            String faction = target.substring(QuestTargets.FACTION_PREFIX.length());
            return Component.text("members of " + id(faction).flatMap(registry::getFaction)
                    .map(f -> f.getName()).orElseGet(() -> pretty(faction)));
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

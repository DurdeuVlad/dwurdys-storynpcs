package com.storynpcs.runtime.quest;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.DungeonAim;
import com.storynpcs.domain.dungeon.DungeonDifficulty;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.integration.Integrations;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.integration.OutsideNames;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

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
        MutableComponent text = generated(objective, target, registry, names);
        if (!objective.getType().canBeInRegion() || objective.getRegion().isBlank()) return text;
        return Component.translatable(KEY + "in_region", text, region(objective.getRegion(), registry));
    }

    private static MutableComponent generated(QuestObjective objective, String target, DefinitionRegistry registry,
                                              OutsideNames names) {
        return switch (objective.getType()) {
            case KILL_ENTITY -> Component.translatable(KEY + "kill", killTarget(target, registry));
            case COLLECT_ITEM -> Component.translatable(
                    KEY + (objective.isConsume() ? "bring" : "collect"),
                    item(target, objective.getItemData()));
            case VISIT_LOCATION -> Component.translatable(KEY + "visit", place(target, registry));
            case TALK_TO_NPC -> Component.translatable(KEY + "talk", npc(target, registry));
            case CRAFT_ITEM -> Component.translatable(KEY + "craft", thing(target));
            case FISH_ITEM -> target.equals(QuestTargets.ANY) ? Component.translatable(KEY + "fish.any")
                    : Component.translatable(KEY + "fish", item(target));
            case UPGRADE_ITEM -> Component.translatable(KEY + "upgrade", thing(target));
            case USE_BLOCK -> QuestTargets.blockAt(target).isPresent() ? Component.translatable(KEY + "use.place")
                    : Component.translatable(KEY + "use", block(target));
            case ESCORT_NPC -> Component.translatable(KEY + "escort", npc(target, registry),
                    place(objective.getDestination(), registry));
            case DEFEND -> Component.translatable(KEY + "defend", id(target).flatMap(registry::getNpc).isPresent()
                    ? npc(target, registry) : place(target, registry));
            case FINISH_DUNGEON -> target.equals(DungeonAim.ANY) ? Component.translatable(KEY + "dungeon.any")
                    : Component.translatable(KEY + "dungeon", dungeon(target, registry));
            case CUSTOM -> OutsideMod.kind(objective.getCustomType(), OutsideKind.Use.STEP)
                    .map(kind -> Component.translatable(kind.stepText(), name(kind, target, names),
                            objective.getRequiredCount()))
                    .orElseGet(() -> Component.literal(pretty(target)));
        };
    }

    /** The name of a dungeon, with the difficulty when one is asked for. */
    public static MutableComponent dungeon(String target, DefinitionRegistry registry) {
        DungeonAim aim = DungeonAim.parse(target).orElse(null);
        if (aim == null || aim.dungeon() == null) return Component.translatable(KEY + "dungeon.some");
        var dungeon = registry.getDungeon(aim.dungeon()).orElse(null);
        if (dungeon == null) return Component.literal(pretty(aim.dungeon().toString()));
        return aim.difficulty().isBlank() ? Component.literal(dungeon.getName())
                : Component.literal(dungeon.getName() + " (" + dungeon.difficulty(aim.difficulty())
                        .map(DungeonDifficulty::shownName).orElse(aim.difficulty()) + ")");
    }

    /** What a quest promises: rewards worth telling about, then those to pick one of. */
    public static List<Component> rewards(Quest quest, DefinitionRegistry registry, Integrations mods) {
        return quest.getRewards() == null ? List.of() : promised(quest.getRewards(), registry, mods);
    }

    public static List<Component> promised(List<QuestReward> rewards, DefinitionRegistry registry, Integrations mods) {
        List<Component> out = new ArrayList<>();
        List<Component> choices = new ArrayList<>();
        for (QuestReward reward : rewards) {
            if (!isTold(reward, mods)) continue;
            Component text = reward(reward, registry, mods);
            if (reward.getChance() < QuestReward.ALWAYS) {
                text = Component.translatable(KEY + "reward.chance", text, reward.getChance());
            }
            (reward.isPick() ? choices : out).add(text);
        }
        if (choices.size() > 1) out.add(Component.translatable(KEY + "reward.pick"));
        for (Component choice : choices) {
            out.add(choices.size() == 1 ? choice : Component.translatable(KEY + "reward.option", choice));
        }
        return out;
    }

    /** What a player got, line by line. */
    public static List<Component> received(List<QuestReward> rewards, DefinitionRegistry registry, Integrations mods) {
        return rewards.stream().filter(reward -> isTold(reward, mods)).map(reward -> reward(reward, registry, mods)).toList();
    }

    /** Commands stay silent, and so does what no mod is there to give. */
    private static boolean isTold(QuestReward reward, Integrations mods) {
        return reward != null && reward.getType() != null
                && (reward.getType() != QuestReward.Type.COMMAND || !reward.getDescription().isBlank())
                && (reward.getType() != QuestReward.Type.CUSTOM || OutsideMod.kind(reward.getCustomType(),
                        OutsideKind.Use.REWARD).filter(mods::works).isPresent());
    }

    public static Component reward(QuestReward reward, DefinitionRegistry registry, OutsideNames names) {
        if (!reward.getDescription().isBlank()) return Component.literal(reward.getDescription());
        return switch (reward.getType()) {
            case EXPERIENCE -> Component.translatable(KEY + "reward.experience", reward.getAmount());
            case ITEM -> Component.translatable(KEY + "reward.item", reward.getAmount(),
                    item(reward.getTarget(), reward.getItemData()));
            case FACTION_POINTS -> Component.translatable(KEY + "reward.faction",
                    faction(reward.getTarget(), registry),
                    (reward.getAmount() > 0 ? "+" : "") + reward.getAmount());
            case TITLE -> Component.translatable(KEY + "reward.title", id(reward.getTarget())
                    .flatMap(registry::getTitle).map(title -> Component.literal(title.getName()).withStyle(style -> style.withColor(title.getColor())))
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

    public static Component region(String region, DefinitionRegistry registry) {
        return Component.literal(id(region).flatMap(registry::getRegion)
                .map(found -> found.getName()).orElseGet(() -> pretty(region)));
    }

    private static Component thing(String target) {
        return target.equals(QuestTargets.ANY) ? Component.translatable(KEY + "any_item") : item(target);
    }

    private static Component block(String target) {
        if (target.equals(QuestTargets.ANY)) return Component.translatable(KEY + "any_block");
        if (target.startsWith("#")) return Component.literal(pretty(target.substring(1)));
        var id = ResourceLocation.tryParse(target);
        var block = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        return block != null ? block.getName() : Component.literal(pretty(target));
    }

    /** By the name that its author gave it, if there is one. */
    private static Component item(String target, String data) {
        return SavedItemData.name(data).orElseGet(() -> item(target));
    }

    public static Component item(String target) {
        if (target == null) return Component.empty();
        if (target.startsWith("#")) return Component.literal(pretty(target.substring(1)));
        var id = ResourceLocation.tryParse(target.trim());
        var item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        // Not its description: a server can have a word of its own for coins.
        return item != null ? new ItemStack(item).getHoverName() : Component.literal(pretty(target));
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

    static Component place(String target, DefinitionRegistry registry) {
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
            case REGION -> region(place.id(), registry);
            case QUEST_LOCATION -> Component.literal(pretty(place.id()));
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

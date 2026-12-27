package com.storynpcs.command;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.domain.role.smith.UpgradeCost;
import com.storynpcs.domain.role.smith.UpgradeStep;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Changes one value of a blacksmith by its path, such as {@code steps.2.chance}. */
final class SmithPath {

    private static final ValuePath<BlacksmithRole> VALUES =
            new ValuePath<>(BlacksmithRole.class, "a blacksmith", SmithPath::read);

    private SmithPath() {}

    static BlacksmithRole set(BlacksmithRole smith, String path, String value) { return VALUES.set(smith, path, value); }

    static BlacksmithRole add(BlacksmithRole smith, String path, String value) { return VALUES.add(smith, path, value); }

    static BlacksmithRole remove(BlacksmithRole smith, String path) { return VALUES.remove(smith, path); }

    static List<String> suggest(@Nullable BlacksmithRole smith, String typed) { return VALUES.suggest(smith, typed); }

    static List<String> suggestValues(String path, boolean adding) {
        Class<?> type = VALUES.typeOf(path, adding);
        if (type == UpgradeCost.class) return List.of("minecraft:iron_ingot 3", "minecraft:diamond 1", "storynpcs:coin 100");
        if (type == UpgradeStep.class) return List.of("5 60", "8 30");
        if (type == ItemKind.class) return List.of("minecraft:emerald", "storynpcs:coin");
        if (adding) return type == String.class ? List.of("minecraft:diamond_sword", "#minecraft:swords") : List.of();
        return VALUES.suggestValues(path);
    }

    private static @Nullable JsonNode read(Class<?> type, String text) {
        if (text.isBlank() || text.startsWith("{") || text.startsWith("[")) return null;
        String[] words = text.split("\\s+");
        if (type == UpgradeStep.class) {
            // The level at which it begins, and the chance.
            ObjectNode step = ValuePath.object().put("from", PathWords.number(words[0]));
            return words.length > 1 ? step.put("chance", PathWords.number(words[1])) : step;
        }
        if (type == UpgradeCost.class) {
            int amount = text.lastIndexOf(' ');
            boolean counted = amount > 0 && text.substring(amount + 1).matches("[0-9]{1,6}");
            return ValuePath.object().put("item", PathWords.namespaced(counted ? text.substring(0, amount).trim() : text))
                    .put("count", counted ? Integer.parseInt(text.substring(amount + 1)) : 1);
        }
        return type == ItemKind.class ? ValuePath.object().textNode(PathWords.namespaced(text)) : null;
    }
}

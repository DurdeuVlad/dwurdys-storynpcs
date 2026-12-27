package com.storynpcs.command;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossAttackType;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.boss.BossPhase;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Changes one value of a boss fight by its path, such as {@code phases.2.attacks.1.radius}. */
final class BossPath {

    private static final ValuePath<BossFight> VALUES = new ValuePath<>(BossFight.class, "a boss", (type, text) -> {
        if (text.startsWith("{") || text.startsWith("[")) return null;
        if (type == BossAttack.class) {
            if (text.isBlank()) throw new IllegalArgumentException("name the type of the attack: " + types());
            String[] words = text.split("\\s+", 2);
            ObjectNode attack = ValuePath.object().put("type", words[0]);
            if (words.length > 1) {
                attack.put(words[0].equalsIgnoreCase(BossAttackType.SPELL.name()) ? "spell" : "helper", words[1]);
            }
            return attack;
        }
        // The health at which it begins.
        return type == BossPhase.class && text.matches("[0-9]{1,3}")
                ? ValuePath.object().put("belowHealthPercent", Integer.parseInt(text)) : null;
    });

    private BossPath() {}

    /** @throws IllegalArgumentException with what is wrong, in words for the author */
    static BossFight set(BossFight boss, String path, String value) {
        if (path.matches(".*\\.[0-9]+\\.?") && !value.trim().startsWith("{")) {
            throw new IllegalArgumentException("'" + path + "' is a whole entry: name a value in it, such as '"
                    + path + "." + (path.contains("attacks") ? "type" : "attacks") + "'");
        }
        return checked(VALUES.set(orNew(boss), path, value));
    }

    /** Adds an attack of a type, or a phase that begins at a percentage of health. */
    static BossFight add(BossFight boss, String path, String value) { return checked(VALUES.add(orNew(boss), path, value)); }

    /** Takes out an attack, a phase or a value. */
    static BossFight remove(BossFight boss, String path) { return checked(VALUES.remove(orNew(boss), path)); }

    static List<String> suggest(BossFight boss, String typed) { return VALUES.suggest(boss, typed); }

    static List<String> suggestValues(String path, boolean adding) {
        if (adding) return path.endsWith("attacks") ? types() : List.of();
        return VALUES.suggestValues(path);
    }

    /** Whether a spell can follow: after the type of a new attack, or as the spell of one that is there. */
    static boolean takesSpell(String path, boolean adding) {
        return adding ? path.endsWith("attacks") : path.endsWith(".spell");
    }

    static List<String> types() {
        return Arrays.stream(BossAttackType.values()).map(type -> type.name().toLowerCase(Locale.ROOT)).toList();
    }

    private static BossFight orNew(BossFight boss) { return boss == null ? new BossFight() : boss; }

    private static BossFight checked(BossFight boss) {
        boss.validate();
        return boss;
    }
}

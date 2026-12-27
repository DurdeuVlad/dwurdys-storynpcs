package com.storynpcs.service;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dungeon.DungeonAim;
import com.storynpcs.domain.npc.DropLog;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.integration.Integrations;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.quest.QuestText;
import com.storynpcs.runtime.smith.Smithy;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.OptionalInt;
import java.util.function.Function;
import java.util.function.Supplier;

/** The numbers about a player that conditions compare and that bonuses of skill checks grow with. */
final class PlayerNumbers {

    private static final String KEY = "message.storynpcs.check.from.";

    private final DefinitionRegistry registry;
    private final Supplier<Integrations> integrations;
    private final Function<PlayerProgression, ServerPlayer> online;

    /** @param online gives null for a player who is away */
    PlayerNumbers(DefinitionRegistry registry, Supplier<Integrations> integrations,
                  Function<PlayerProgression, ServerPlayer> online) {
        this.registry = registry;
        this.integrations = integrations;
        this.online = online;
    }

    /** Empty when there is no such number, or when only a player who is here has it. */
    OptionalInt of(DialogueCondition.Type type, String target, String customType, PlayerProgression progression) {
        return switch (type) {
            case FACTION_POINTS -> {
                NamespacedId id = NamespacedId.of(target);
                yield registry.getFaction(id).map(faction ->
                        OptionalInt.of(progression.getFactionScore(id, faction.getDefaultPoints()))).orElse(OptionalInt.empty());
            }
            case NPC_DEFEATS -> OptionalInt.of(progression.getNpcDefeats(NamespacedId.of(target)));
            case BOSS_DROPS -> {
                NamespacedId boss = NamespacedId.of(target);
                yield OptionalInt.of(registry.getNpc(boss).map(npc -> DropLog.found(
                        DropLog.of(npc.getInventory()), progression.getBossDrops(boss))).orElse(0));
            }
            case DUNGEON -> {
                DungeonAim aim = DungeonAim.parse(target).orElse(null);
                var dungeon = aim == null || aim.dungeon() == null ? null : registry.getDungeon(aim.dungeon()).orElse(null);
                yield aim == null ? OptionalInt.empty() : OptionalInt.of(aim.times(progression, dungeon));
            }
            case PLAYER_LEVEL, LEVEL, GEAR_LEVEL, SCOREBOARD, CUSTOM -> {
                ServerPlayer player = online.apply(progression);
                yield player == null ? OptionalInt.empty() : ofPresent(type, target, customType, player);
            }
            default -> OptionalInt.empty();
        };
    }

    private OptionalInt ofPresent(DialogueCondition.Type type, String target, String customType, ServerPlayer player) {
        return switch (type) {
            case PLAYER_LEVEL -> OptionalInt.of(player.experienceLevel);
            case LEVEL -> {
                var mod = StoryNpcsAccess.mod(player.level());
                yield mod == null ? OptionalInt.empty() : OptionalInt.of(mod.getPlayerLevels().of(player));
            }
            case GEAR_LEVEL -> OptionalInt.of(Smithy.highestLevel(player, target));
            case SCOREBOARD -> {
                var objective = player.getScoreboard().getObjective(target.trim());
                if (objective == null) yield OptionalInt.empty();
                var scores = player.getScoreboard();
                String owner = player.getScoreboardName();
                yield OptionalInt.of(scores.hasPlayerScore(owner, objective) ? scores.getOrCreatePlayerScore(owner, objective).getScore() : 0);
            }
            case CUSTOM -> integrations.get() == null ? OptionalInt.empty()
                    : integrations.get().number(player, customType, target);
            default -> OptionalInt.empty();
        };
    }

    /** What the number is called, such as "Mining" or "Points with the Town Guard". */
    Component name(DialogueCondition.Type type, String target, String customType) {
        NamespacedId id = NamespacedId.parse(target).orElse(null);
        return switch (type) {
            case LEVEL -> PlayerText.of(KEY + "level");
            case PLAYER_LEVEL -> PlayerText.of(KEY + "xp_level");
            case GEAR_LEVEL -> target.equals(QuestTargets.ANY) ? PlayerText.of(KEY + "gear") : QuestText.item(target);
            case FACTION_POINTS -> Component.literal(id == null ? target : registry.getFaction(id)
                    .map(faction -> faction.getName()).filter(name -> name != null && !name.isBlank()).orElse(readable(target)));
            case NPC_DEFEATS -> PlayerText.of(KEY + "defeats", npc(id, target));
            case BOSS_DROPS -> PlayerText.of(KEY + "drops", npc(id, target));
            case DUNGEON -> QuestText.dungeon(target, registry);
            case SCOREBOARD -> Component.literal(readable(target));
            case CUSTOM -> OutsideMod.kind(customType, OutsideKind.Use.CONDITION)
                    .flatMap(kind -> integrations.get() == null ? java.util.Optional.empty() : integrations.get().name(kind, target))
                    .orElseGet(() -> Component.literal(readable(target)));
            default -> PlayerText.of(KEY + "other");
        };
    }

    private String npc(NamespacedId id, String target) {
        return id == null ? target : registry.getNpc(id).filter(npc -> npc.getDisplay() != null)
                .map(npc -> npc.getDisplay().getName()).filter(name -> name != null && !name.isBlank()).orElse(readable(target));
    }

    private static String readable(String id) {
        String name = id.substring(Math.max(id.lastIndexOf(':'), id.lastIndexOf('/')) + 1).replace('_', ' ').trim();
        return name.isEmpty() ? id : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }
}

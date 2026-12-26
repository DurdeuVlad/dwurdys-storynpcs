package com.storynpcs.lite;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.dialogue.DialogueSession;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.role.NpcRoleKind;
import com.storynpcs.yaml.DefinitionRegistry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/** Walks the mod's dialogue graphs: which options a player gets and what a choice does. */
public final class LiteDialogues {
    private final DefinitionRegistry registry;
    private final LiteQuests quests;
    private final LiteShops shops;
    private final Logger log;

    public LiteDialogues(DefinitionRegistry registry, LiteQuests quests, LiteShops shops, Logger log) {
        this.registry = registry;
        this.quests = quests;
        this.shops = shops;
        this.log = log;
    }

    /** The first dialogue of the NPC that is open to this player. */
    public Optional<DialogueSession> open(QuestPlayer player, NpcDefinition npc, UUID entity) {
        return npc.getDialogues().stream()
                .flatMap(id -> registry.getDialogue(id).stream())
                .filter(graph -> met(player, graph.getAvailability()))
                .findFirst()
                .map(graph -> begin(player, graph, entity));
    }

    private DialogueSession begin(QuestPlayer player, DialogueGraph graph, UUID entity) {
        DialogueSession session = new DialogueSession(player.id(), graph, entity, null, 0, 0, 0);
        arrive(player, session);
        return session;
    }

    /** The options to show, in the authored order. */
    public List<DialogueEdge> options(QuestPlayer player, NpcDefinition npc, DialogueSession session) {
        DialogueNode node = session.getCurrentNode();
        if (node == null || node.getOptions() == null) return List.of();
        return node.getOptions().stream()
                .filter(edge -> !(edge.isOnceOnly() && session.hasSelectedOption(key(node, edge))))
                .filter(edge -> edge.getActions() == null || edge.getActions().stream().allMatch(a -> supported(a, npc)))
                .filter(edge -> met(player, edge.getConditions()))
                .filter(edge -> opensClosedDialogue(player, edge) == null)
                .toList();
    }

    /** The dialogue this option goes on with, when the player can't have it now. */
    private String opensClosedDialogue(QuestPlayer player, DialogueEdge edge) {
        if (edge.getActions() == null) return null;
        return edge.getActions().stream()
                .filter(a -> a.getType() == DialogueAction.Type.OPEN_DIALOGUE)
                .map(DialogueAction::getTarget)
                .filter(id -> registry.getDialogue(NamespacedId.of(id))
                        .filter(graph -> met(player, graph.getAvailability())).isEmpty())
                .findFirst().orElse(null);
    }

    /**
     * Follows an option. Empty when the conversation is over, or when the option is no longer
     * there because something changed while the window was open.
     */
    public Optional<DialogueSession> choose(QuestPlayer player, NpcDefinition npc, DialogueSession session,
                                            DialogueEdge edge) {
        if (!session.isActive() || !options(player, npc, session).contains(edge)) return Optional.empty();
        if (edge.isOnceOnly()) session.recordOptionSelection(key(session.getCurrentNode(), edge));
        run(player, session, edge.getActions());
        if (edge.getActions() != null) {
            for (DialogueAction action : edge.getActions()) {
                if (action.getType() != DialogueAction.Type.OPEN_DIALOGUE) continue;
                session.close();
                return registry.getDialogue(NamespacedId.of(action.getTarget()))
                        .filter(graph -> met(player, graph.getAvailability()))
                        .map(graph -> begin(player, graph, session.getNpcEntityUuid()));
            }
        }
        if (!session.isActive() || edge.getTargetNodeId() == null) return Optional.empty();
        session.advanceTo(edge.getTargetNodeId());
        if (session.getCurrentNode() == null) return Optional.empty();
        arrive(player, session);
        return Optional.of(session);
    }

    private void arrive(QuestPlayer player, DialogueSession session) {
        quests.change(player, p -> p.recordDialogueNodeVisit(session.getDialogueId(), session.getCurrentNodeId()));
        run(player, session, session.getCurrentNode().getActions());
    }

    /** Of the roles, Lite has shops. Answers that open another one are left out. */
    private boolean supported(DialogueAction action, NpcDefinition npc) {
        return action.getType() != DialogueAction.Type.OPEN_ROLE || opensShop(action) && shops.hasShop(npc);
    }

    static boolean opensShop(DialogueAction action) {
        if (action.getType() != DialogueAction.Type.OPEN_ROLE) return false;
        NpcRoleKind kind = NpcRoleKind.parse(action.getTarget()).orElse(NpcRoleKind.AUTO);
        return kind == NpcRoleKind.TRADER || kind == NpcRoleKind.AUTO;
    }

    private void run(QuestPlayer player, DialogueSession session, List<DialogueAction> actions) {
        if (actions == null) return;
        for (DialogueAction action : actions) {
            if (action == null || action.getType() == null) continue;
            String target = action.getTarget() == null ? "" : action.getTarget().trim();
            String value = action.getValue() == null ? "" : action.getValue().trim();
            try {
                switch (action.getType()) {
                    case START_QUEST -> quests.start(player, NamespacedId.of(target));
                    case ADVANCE_QUEST -> quests.advance(player, NamespacedId.of(target),
                            value.isEmpty() ? "obj" : value, 1);
                    case COMPLETE_QUEST -> quests.complete(player, NamespacedId.of(target));
                    case ADJUST_FACTION -> quests.adjustFaction(player, NamespacedId.of(target), Integer.parseInt(value));
                    case GIVE_ITEM -> player.giveItem(target, value.isEmpty() ? 1 : Math.max(1, Integer.parseInt(value)));
                    case EXECUTE_COMMAND -> player.runCommand(target);
                    case CLOSE_DIALOGUE -> session.close();
                    case OPEN_DIALOGUE, OPEN_ROLE, PLAY_ANIMATION -> { }
                }
            } catch (RuntimeException e) {
                log.warning("Dialogue " + session.getDialogueId() + ": " + action.getType() + " " + target
                        + " failed: " + e.getMessage());
            }
        }
    }

    boolean met(QuestPlayer player, List<DialogueCondition> conditions) {
        return conditions == null || conditions.stream().allMatch(c -> met(player, c));
    }

    private boolean met(QuestPlayer player, DialogueCondition c) {
        if (c == null || c.getType() == null) return true;
        PlayerProgression progress = quests.progress(player);
        try {
            String target = c.getTarget() == null ? "" : c.getTarget().trim();
            String value = c.getValue() == null ? "" : c.getValue().trim();
            return switch (c.getType()) {
                case QUEST_STATUS -> "!=".equals(c.getOperator())
                        != progress.peekQuestState(NamespacedId.of(target)).getStatus().name().equalsIgnoreCase(value);
                case FACTION_STANDING -> {
                    Faction faction = registry.getFaction(NamespacedId.of(target)).orElse(null);
                    yield faction != null && faction.getStandingForPoints(progress.getFactionScore(faction.getId(),
                            faction.getDefaultPoints())).name().equalsIgnoreCase(value);
                }
                case FACTION_POINTS -> {
                    NamespacedId id = NamespacedId.of(target);
                    int start = registry.getFaction(id).map(Faction::getDefaultPoints).orElse(1000);
                    yield compare(progress.getFactionScore(id, start), c.getOperator(),
                            value.isEmpty() ? 0 : Integer.parseInt(value));
                }
                case DIALOGUE_SEEN -> progress.hasSeenDialogue(NamespacedId.of(target)) != "false".equalsIgnoreCase(value);
                case TIME_OF_DAY -> player.isNight() == target.equalsIgnoreCase("NIGHT");
                case PLAYER_LEVEL -> compare(player.level(), c.getOperator(), Integer.parseInt(value));
                case SCOREBOARD -> {
                    var score = player.score(target);
                    yield score.isPresent() && compare(score.getAsInt(), c.getOperator(), Integer.parseInt(value));
                }
                case HAS_ITEM -> player.carried(target) >= (value.isEmpty() ? 1 : Math.max(1, Integer.parseInt(value)));
                case HAS_PERMISSION -> !target.isEmpty() && player.hasPermission(target);
            };
        } catch (RuntimeException malformed) {
            log.warning("Dialogue condition " + c.getType() + " " + c.getTarget() + ": " + malformed.getMessage());
            return false; // closed when unsure, like the mod
        }
    }

    private static boolean compare(int actual, String operator, int wanted) {
        return switch (operator == null ? "==" : operator) {
            case ">=" -> actual >= wanted;
            case "<=" -> actual <= wanted;
            case ">" -> actual > wanted;
            case "<" -> actual < wanted;
            default -> actual == wanted;
        };
    }

    /** By position: several answers of a line can lead to the same place, and each is used up on its own. */
    private static String key(DialogueNode node, DialogueEdge edge) {
        List<DialogueEdge> options = node.getOptions();
        int position = 0;
        while (position < options.size() && options.get(position) != edge) position++;
        return node.getId() + "#" + position;
    }
}

package com.storynpcs.lite;

import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.yaml.DefinitionRegistry;

import java.util.ArrayList;
import java.util.List;

/** Names what a pack made for the full mod asks for and Lite does not do, so nobody has to find out by playing. */
public final class LiteCheck {
    private LiteCheck() {}

    public static List<String> missing(DefinitionRegistry registry) {
        List<String> out = new ArrayList<>();
        for (NpcDefinition npc : registry.getAllNpcs()) {
            List<String> parts = new ArrayList<>();
            if (npc.getTrader() != null) {
                long hidden = npc.getTrader().getListings().stream().filter(l -> !LiteShops.supported(l)).count();
                if (hidden > 0) parts.add(hidden + " shop offers whose items carry data");
            }
            if (npc.getBanker() != null) parts.add("bank");
            if (npc.getHealer() != null) parts.add("healer");
            if (npc.getTransporter() != null) parts.add("travel");
            if (npc.getJob() != null) parts.add("job");
            if (!npc.getScripts().isEmpty()) parts.add("scripts");
            if (!parts.isEmpty()) out.add("NPC " + npc.getId() + ": " + String.join(", ", parts));
        }
        registry.getAllDialogues().forEach(graph -> graph.getNodes().values().forEach(node -> {
            if (node.getOptions() == null) return;
            node.getOptions().stream()
                    .filter(e -> e.getActions() != null && e.getActions().stream()
                            .anyMatch(a -> a.getType() == DialogueAction.Type.OPEN_ROLE
                                    && !LiteDialogues.opensShop(a)))
                    .forEach(e -> out.add("Dialogue " + graph.getId() + ": the answer \"" + e.getText()
                            + "\" is hidden, because it opens a bank or another role"));
        }));
        registry.getAllQuests().forEach(quest -> LiteQuests.objectives(quest).forEach(o -> {
            String why = unsupported(o);
            if (why != null) out.add("Quest " + quest.getId() + ": objective " + o.getId() + " can't be done, " + why);
        }));
        return out;
    }

    private static String unsupported(QuestObjective o) {
        if (o.getType() == QuestObjective.Type.COLLECT_ITEM && !o.getItemData().isBlank()) {
            return "it asks for an item with certain data";
        }
        if (o.getType() == QuestObjective.Type.VISIT_LOCATION) {
            var place = QuestTargets.parsePlace(o.getTarget()).orElse(null);
            if (place == null) return "its place can't be read";
            if (place.kind() == QuestTargets.PlaceKind.STRUCTURE) return "it asks for a structure";
            if (place.kind() == QuestTargets.PlaceKind.QUEST_LOCATION) return "it asks for a location block";
            if (place.kind() == QuestTargets.PlaceKind.BIOME && place.id().startsWith("#")) return "it asks for a biome group";
        }
        return null;
    }
}

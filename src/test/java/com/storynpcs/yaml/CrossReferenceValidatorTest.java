package com.storynpcs.yaml;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.Quest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CrossReferenceValidatorTest {
    private DefinitionRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new DefinitionRegistry();
    }

    @Test
    void shouldDetectMissingNpcDialogueReference() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:guard"), "Guard");
        npc.setDialogueId(NamespacedId.of("storynpcs:missing_dialogue"));
        registry.registerNpc(npc);

        ValidationResult result = CrossReferenceValidator.validate(registry);

        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("REF_NPC_DIALOGUE_MISSING"));
    }

    @Test
    void whatADailyRoutineNamesIsChecked() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:baker"), "Baker");
        var evening = new com.storynpcs.domain.routine.RoutineStep("18:00", com.storynpcs.domain.routine.Activity.PATROL);
        evening.setDialogueId(NamespacedId.of("storynpcs:gone"));
        evening.setAnimation(NamespacedId.of("storynpcs:gone"));
        npc.setRoutine(new com.storynpcs.domain.routine.Routine());
        npc.getRoutine().setSteps(List.of(evening));
        registry.registerNpc(npc);
        assertThat(CrossReferenceValidator.validate(registry).getDiagnostics()).extracting(found -> found.code())
                .containsExactlyInAnyOrder("REF_NPC_DIALOGUE_MISSING", "REF_NPC_ANIMATION_MISSING", "NPC_IDLE_ROUTINE");
    }

    @Test
    void availabilityConditionsAreChecked() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:hermit"), "Hermit");
        var availability = new com.storynpcs.domain.npc.NpcAvailability();
        npc.setAvailability(availability);
        registry.registerNpc(npc);

        availability.setConditions(List.of(new DialogueCondition(
                DialogueCondition.Type.QUEST_STATUS, "storynpcs:gone", "==", "COMPLETED")));
        ValidationResult missing = CrossReferenceValidator.validate(registry);
        assertThat(missing.isValid()).as("a missing quest hides an NPC, it must not block loading").isTrue();
        assertThat(missing.getDiagnostics()).anyMatch(e -> e.code().equals("REF_NPC_AVAILABILITY_MISSING"));

        availability.setConditions(List.of(new DialogueCondition(
                DialogueCondition.Type.PLAYER_LEVEL, "LEVEL", ">=", "many")));
        assertThat(CrossReferenceValidator.validate(registry).getErrors())
                .anyMatch(e -> e.code().equals("NPC_BAD_AVAILABILITY"));
    }

    @Test
    void anUnknownAnimationIsNamedButKeepsNothingFromLoading() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:smith"), "Smith");
        npc.getDisplay().setAnimation(com.storynpcs.domain.animation.AnimationMoment.STANDING,
                NamespacedId.of("storynpcs:hammer"));
        registry.registerNpc(npc);
        assertThat(CrossReferenceValidator.validate(registry).getDiagnostics())
                .as("one that comes with the mod is known").isEmpty();

        npc.getDisplay().setAnimation(com.storynpcs.domain.animation.AnimationMoment.WALKING,
                NamespacedId.of("storynpcs:gone"));
        registry.registerNpc(npc);
        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isTrue();
        assertThat(result.getDiagnostics()).singleElement().satisfies(warning -> {
            assertThat(warning.code()).isEqualTo("REF_NPC_ANIMATION_MISSING");
            assertThat(warning.message()).contains("storynpcs:smith", "storynpcs:gone", "walking");
        });
    }

    @Test
    void shouldDetectDanglingDialogueEdge() {
        DialogueGraph graph = new DialogueGraph(NamespacedId.of("storynpcs:intro"), "Intro", "start");
        DialogueNode start = new DialogueNode("start", "Hello!");
        // Points to non-existent node
        start.addOption(new DialogueEdge("Go away", "non_existent_node"));
        graph.addNode(start);
        registry.registerDialogue(graph);

        ValidationResult result = CrossReferenceValidator.validate(registry);

        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("GRAPH_DANGLING_EDGE"));
    }

    @Test
    void shouldDetectCircularQuestPrerequisites() {
        Quest q1 = new Quest(NamespacedId.of("storynpcs:quest_a"), "Quest A");
        q1.setPrerequisites(List.of(NamespacedId.of("storynpcs:quest_b")));

        Quest q2 = new Quest(NamespacedId.of("storynpcs:quest_b"), "Quest B");
        q2.setPrerequisites(List.of(NamespacedId.of("storynpcs:quest_a"))); // Circular!

        registry.registerQuest(q1);
        registry.registerQuest(q2);

        ValidationResult result = CrossReferenceValidator.validate(registry);

        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("CYCLE_QUEST_PREREQUISITE"));
    }

    @Test
    void shouldDetectMissingQuestInDialogueAction() {
        DialogueGraph graph = new DialogueGraph(NamespacedId.of("storynpcs:quest_talk"), "Quest Talk", "start");
        DialogueNode start = new DialogueNode("start", "Take this quest!");
        DialogueEdge edge = new DialogueEdge("Accept", "done");
        edge.setActions(List.of(new DialogueAction(DialogueAction.Type.START_QUEST, "storynpcs:nonexistent_quest", "")));
        start.addOption(edge);
        graph.addNode(start);
        graph.addNode(new DialogueNode("done", "Good luck!"));
        registry.registerDialogue(graph);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("GRAPH_ACTION_QUEST_NOT_FOUND"));
    }

    @Test
    void shouldDetectInvalidFactionPointsValueInAction() {
        Faction faction = new Faction(NamespacedId.of("storynpcs:guards"), "Guards", 1000, 500, 1500);
        registry.registerFaction(faction);

        DialogueGraph graph = new DialogueGraph(NamespacedId.of("storynpcs:faction_talk"), "Faction Talk", "start");
        DialogueNode start = new DialogueNode("start", "Help us!");
        DialogueEdge edge = new DialogueEdge("Sure", "done");
        edge.setActions(List.of(new DialogueAction(DialogueAction.Type.ADJUST_FACTION, "storynpcs:guards", "not_a_number")));
        start.addOption(edge);
        graph.addNode(start);
        graph.addNode(new DialogueNode("done", "Thanks!"));
        registry.registerDialogue(graph);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("GRAPH_ACTION_FACTION_VALUE_INVALID"));
    }

    @Test
    void shouldDetectInvalidFactionPointsValueInCondition() {
        Faction faction = new Faction(NamespacedId.of("storynpcs:guards"), "Guards", 1000, 500, 1500);
        registry.registerFaction(faction);

        DialogueGraph graph = new DialogueGraph(NamespacedId.of("storynpcs:cond_talk"), "Cond Talk", "start");
        DialogueNode start = new DialogueNode("start", "Halt!");
        DialogueEdge edge = new DialogueEdge("Let me pass", "passed");
        edge.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.FACTION_POINTS, "storynpcs:guards", ">=", "abc")));
        start.addOption(edge);
        graph.addNode(start);
        graph.addNode(new DialogueNode("passed", "Welcome!"));
        registry.registerDialogue(graph);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("GRAPH_COND_FACTION_POINTS_INVALID"));
    }

    @Test
    void shouldDetectMissingDialogueOptionText() {
        DialogueGraph graph = new DialogueGraph(NamespacedId.of("storynpcs:empty_opt"), "Empty Opt", "start");
        DialogueNode start = new DialogueNode("start", "Hello");
        DialogueEdge edge = new DialogueEdge("", "done");
        start.addOption(edge);
        graph.addNode(start);
        graph.addNode(new DialogueNode("done", "Bye"));
        registry.registerDialogue(graph);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("GRAPH_EDGE_TEXT_MISSING"));
    }

    @Test
    void shouldDetectQuestWithNoObjectives() {
        Quest q = new Quest(NamespacedId.of("storynpcs:no_obj_quest"), "No Obj");
        registry.registerQuest(q);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("QUEST_OBJ_EMPTY"));
    }

    @Test
    void shouldDetectInvalidQuestObjective() {
        Quest q = new Quest(NamespacedId.of("storynpcs:bad_obj_quest"), "Bad Obj");
        q.setObjectives(List.of(
                new com.storynpcs.domain.quest.QuestObjective("obj1", com.storynpcs.domain.quest.QuestObjective.Type.KILL_ENTITY, "zombie", 0)
        ));
        registry.registerQuest(q);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("QUEST_OBJ_COUNT_INVALID"));
    }

    @Test
    void shouldRejectQuestObjectiveAboveProgressionCountLimit() {
        Quest q = new Quest(NamespacedId.of("storynpcs:oversized_obj_quest"), "Oversized Obj");
        q.setObjectives(List.of(new com.storynpcs.domain.quest.QuestObjective(
                "obj1", com.storynpcs.domain.quest.QuestObjective.Type.KILL_ENTITY, "zombie", 100_001)));
        registry.registerQuest(q);

        ValidationResult result = CrossReferenceValidator.validate(registry);

        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("QUEST_OBJ_COUNT_INVALID"));
    }

    @Test
    void shouldAcceptQuestObjectiveAtProgressionCountLimit() {
        Quest q = new Quest(NamespacedId.of("storynpcs:maximum_obj_quest"), "Maximum Obj");
        q.setObjectives(List.of(new com.storynpcs.domain.quest.QuestObjective(
                "obj1", com.storynpcs.domain.quest.QuestObjective.Type.KILL_ENTITY, "zombie", 100_000)));
        registry.registerQuest(q);

        ValidationResult result = CrossReferenceValidator.validate(registry);

        assertThat(result.getErrors()).noneMatch(e -> e.code().equals("QUEST_OBJ_COUNT_INVALID"));
    }

    @Test
    void shouldDetectQuestRewardWithUnknownFaction() {
        Quest q = new Quest(NamespacedId.of("storynpcs:reward_quest"), "Reward Quest");
        q.setObjectives(List.of(
                new com.storynpcs.domain.quest.QuestObjective("obj1", com.storynpcs.domain.quest.QuestObjective.Type.KILL_ENTITY, "zombie", 1)
        ));
        q.setRewards(List.of(
                new com.storynpcs.domain.quest.QuestReward(com.storynpcs.domain.quest.QuestReward.Type.FACTION_POINTS, "storynpcs:unknown_faction", 100)
        ));
        registry.registerQuest(q);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("QUEST_REWARD_FACTION_NOT_FOUND"));
    }

    @Test
    void shouldDetectDanglingFactionRelationshipReference() {
        Faction faction = new Faction(NamespacedId.of("storynpcs:townsfolk"), "Townsfolk", 1000, 500, 1500);
        faction.setRelationshipTo(NamespacedId.of("storynpcs:unknown_faction"),
                com.storynpcs.domain.faction.FactionStanding.HOSTILE);
        registry.registerFaction(faction);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("REF_FACTION_RELATIONSHIP_MISSING"));
    }

    @Test
    void shouldAcceptFactionRelationshipToAnotherRegisteredFaction() {
        Faction townsfolk = new Faction(NamespacedId.of("storynpcs:townsfolk"), "Townsfolk", 1000, 500, 1500);
        Faction bandits = new Faction(NamespacedId.of("storynpcs:bandits"), "Bandits", 1000, 500, 1500);
        townsfolk.setRelationshipTo(bandits.getId(), com.storynpcs.domain.faction.FactionStanding.HOSTILE);
        registry.registerFaction(townsfolk);
        registry.registerFaction(bandits);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.getErrors()).noneMatch(e -> e.code().equals("REF_FACTION_RELATIONSHIP_MISSING"));
    }

    @Test
    void shouldDetectDanglingTransporterDestinationReference() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:ferryman"), "Ferryman");
        com.storynpcs.domain.role.transporter.TransporterRole transporter =
                new com.storynpcs.domain.role.transporter.TransporterRole();
        transporter.addOfferedDestination(NamespacedId.of("storynpcs:unknown_destination"));
        npc.setTransporter(transporter);
        registry.registerNpc(npc);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrors()).anyMatch(e -> e.code().equals("REF_TRANSPORTER_DESTINATION_MISSING"));
    }

    @Test
    void shouldAcceptTransporterOfferingARegisteredDestination() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:ferryman"), "Ferryman");
        com.storynpcs.domain.transport.TransportLocation destination = new com.storynpcs.domain.transport.TransportLocation(
                NamespacedId.of("storynpcs:harbor"), "Harbor", "minecraft:overworld", 100, 64, 200);
        registry.registerTransportLocation(destination);

        com.storynpcs.domain.role.transporter.TransporterRole transporter =
                new com.storynpcs.domain.role.transporter.TransporterRole();
        transporter.addOfferedDestination(destination.getId());
        npc.setTransporter(transporter);
        registry.registerNpc(npc);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.getErrors()).noneMatch(e -> e.code().equals("REF_TRANSPORTER_DESTINATION_MISSING"));
    }

    @Test
    void shouldIgnoreNpcsWithoutATransporterRole() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:villager"), "Villager");
        registry.registerNpc(npc);

        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.getErrors()).noneMatch(e -> e.code().equals("REF_TRANSPORTER_DESTINATION_MISSING"));
    }

    @Test
    void stepsRewardsAndTimeOfAQuestAreChecked() {
        Quest quest = new Quest(NamespacedId.of("storynpcs:fair"), "Fair");
        var step = new com.storynpcs.domain.quest.QuestObjective("fish",
                com.storynpcs.domain.quest.QuestObjective.Type.FISH_ITEM, "a big one", 3);
        step.setRegion("storynpcs:nowhere");
        quest.setObjectives(List.of(step));
        var reward = new com.storynpcs.domain.quest.QuestReward(
                com.storynpcs.domain.quest.QuestReward.Type.EXPERIENCE, "xp", 5);
        reward.setChance(0);
        reward.setPick(true);
        quest.setRewards(List.of(reward));
        quest.setTimeLimitSeconds(-1);
        registry.registerQuest(quest);
        assertThat(CrossReferenceValidator.validate(registry).getDiagnostics()).extracting(e -> e.code())
                .containsExactlyInAnyOrder("QUEST_OBJ_ITEM_INVALID", "QUEST_OBJ_REGION_NOT_FOUND",
                        "QUEST_REWARD_CHANCE_INVALID", "QUEST_REWARD_PICK_SINGLE", "QUEST_TIME_LIMIT_INVALID");

        step.setType(com.storynpcs.domain.quest.QuestObjective.Type.USE_BLOCK);
        step.setTarget("the bell");
        assertThat(CrossReferenceValidator.validate(registry).getErrors()).extracting(e -> e.code())
                .contains("QUEST_OBJ_BLOCK_INVALID");

        step.setTarget("10,64,-20");
        step.setRegion("");
        reward.setChance(50);
        reward.setPick(false);
        quest.setTimeLimitSeconds(300);
        assertThat(CrossReferenceValidator.validate(registry).getDiagnostics()).isEmpty();
    }

    @Test
    void escortsAndDefencesNeedSomebodyAndAPlace() {
        Quest quest = new Quest(NamespacedId.of("storynpcs:road"), "Road");
        var type = com.storynpcs.domain.quest.QuestObjective.Type.class;
        var escort = new com.storynpcs.domain.quest.QuestObjective("way",
                Enum.valueOf(type, "ESCORT_NPC"), "storynpcs:nobody", 1);
        escort.setEnemies(List.of("#minecraft:raiders"));
        escort.setAmbushes(11);
        var defend = new com.storynpcs.domain.quest.QuestObjective("gate",
                Enum.valueOf(type, "DEFEND"), "the old gate", 3);
        quest.setObjectives(List.of(escort, defend));
        registry.registerQuest(quest);
        assertThat(CrossReferenceValidator.validate(registry).getDiagnostics()).extracting(e -> e.code())
                .containsExactlyInAnyOrder("QUEST_ESCORT_NPC_NOT_FOUND", "QUEST_ESCORT_DESTINATION_INVALID",
                        "QUEST_ENEMY_INVALID", "QUEST_ENEMY_COUNT_INVALID", "QUEST_DEFEND_TARGET_INVALID",
                        "QUEST_DEFEND_NO_ENEMIES");

        escort.setTarget("storynpcs:mira");
        escort.setDestination("structure:#minecraft:village");
        escort.setEnemies(List.of("minecraft:wolf"));
        escort.setAmbushes(2);
        defend.setTarget("10,64,-20,12");
        defend.setEnemies(List.of("storynpcs:mira", "minecraft:husk"));
        registry.registerNpc(new com.storynpcs.domain.npc.NpcDefinition(NamespacedId.of("storynpcs:mira"), "Mira"));
        assertThat(CrossReferenceValidator.validate(registry).getErrors()).isEmpty();
    }

    @Test
    void aGuideThatLeadsNowhereIsNamedButKeepsNothingFromLoading() {
        Quest quest = new Quest(NamespacedId.of("storynpcs:mine"), "Mine");
        var objective = new com.storynpcs.domain.quest.QuestObjective("ore",
                com.storynpcs.domain.quest.QuestObjective.Type.COLLECT_ITEM, "minecraft:raw_iron", 3);
        quest.setObjectives(List.of(objective));
        registry.registerQuest(quest);
        objective.setGuide("somewhere north");
        ValidationResult result = CrossReferenceValidator.validate(registry);
        assertThat(result.isValid()).isTrue();
        assertThat(result.getDiagnostics()).anyMatch(e -> e.code().equals("QUEST_GUIDE_UNKNOWN"));

        objective.setGuide("10,64,-20");
        assertThat(CrossReferenceValidator.validate(registry).getDiagnostics())
                .noneMatch(e -> e.code().equals("QUEST_GUIDE_UNKNOWN"));
    }
}

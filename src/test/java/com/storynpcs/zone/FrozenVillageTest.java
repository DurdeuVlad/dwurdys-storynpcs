package com.storynpcs.zone;

import static org.assertj.core.api.Assertions.assertThat;

import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.site.Look;
import com.storynpcs.domain.site.Site;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Sorrelwick, which shows places that change, cutscenes, daily routines and skill checks. */
class FrozenVillageTest extends BundledZoneTest {

    /** Where Karrowmoor ends. */
    private static final int LEVEL_TWENTY = 522;

    FrozenVillageTest() { super("frozen_village", "sorrelwick"); }

    private static NamespacedId id(String path) { return new NamespacedId("sorrelwick", path); }

    private Site village() { return registry.getSite(id("village")).orElseThrow(); }

    private List<DialogueEdge> answers() {
        return registry.getAllDialogues().stream().flatMap(one -> one.getNodes().values().stream())
                .flatMap(one -> one.getOptions().stream()).toList();
    }

    private static boolean does(DialogueEdge answer, DialogueAction.Type type, String target) {
        return answer.getActions().stream().anyMatch(one -> one.getType() == type && target.equals(one.getTarget()));
    }

    @Test
    void nineQuestsLeadFromLevelTwentyToLevelTwentyFour() {
        int points = LEVEL_TWENTY + quests().stream().flatMap(one -> one.getRewards().stream())
                .filter(one -> one.getType() == QuestReward.Type.EXPERIENCE).mapToInt(QuestReward::getAmount).sum();
        assertThat(level(LEVEL_TWENTY)).isEqualTo(20);
        assertThat(level(points)).isEqualTo(24);
        assertThat(quests().stream().map(one -> one.getPrerequisites().stream().map(NamespacedId::getPath).toList()))
                .containsExactly(List.of(), List.of("w1_the_longest_winter"), List.of("w2_the_silent_bell"),
                        List.of("w1_the_longest_winter"), List.of("w1_the_longest_winter"), List.of("w1_the_longest_winter"),
                        List.of("w3_after_closing_time", "w6_the_ones_who_walked_out"), List.of("w7_the_winter_that_stayed"),
                        List.of("w8_first_bell"));
    }

    @Test
    void questsAreOffered() { conversationsOfferEachQuestWhenItIsOpen(); }

    /** The winter has to give way when the last bell rings, and nothing in it may show in the spring. */
    @Test
    void winterEndsWithTheFirstBell() {
        assertThat(village().getLooks()).extracting(Look::getKey).containsExactly("winter", "parting");
        assertThat(village().getLooks().getFirst().getConditions()).singleElement().satisfies(one -> {
            assertThat(one.getTarget()).isEqualTo("sorrelwick:w8_first_bell");
            assertThat(one.getOperator() + one.getValue()).isEqualTo("!=COMPLETED");
        });
        assertThat(village().isFollowLeader()).isFalse();
        var winter = seen(village(), "winter");
        assertThat(winter.palette()).anyMatch(one -> one.startsWith("minecraft:snow["));
        Set<String> there = new HashSet<>();
        for (int cell : winter.blocks()) there.add(winter.palette().get(cell).replaceFirst("\\[.*", ""));
        assertThat(there).contains("minecraft:ice", "minecraft:soul_lantern");
    }

    /** What works only in the world must not be hidden by a look: boards, the places of quests, and the bell. */
    @Test
    void boardsAndTheBellWorkInTheWinter() {
        for (Look look : village().getLooks()) {
            var seen = seen(village(), look.getKey());
            for (var one : contents.blockEntities()) {
                assertThat(at(seen, one.x(), one.y(), one.z())).isEqualTo(at(zone.blocks(), one.x(), one.y(), one.z()));
            }
            assertThat(bells(seen)).as(look.getKey()).isEqualTo(1);
        }
        assertThat(blocks(BlockKind.QUEST_BOARD)).hasSize(2).allSatisfy(one -> assertThat(
                ((BoardSettings) BlockKind.QUEST_BOARD.read(one.data().getStringOr("Settings", ""))).getBoard())
                .isEqualTo("sorrelwick:village_work"));
        assertThat(rankingsWithRoom()).extracting(one -> one.getBy().name()).containsExactly("NPC_DEFEATS");
    }

    private static String at(com.storynpcs.domain.schematic.Schematic blocks, int x, int y, int z) {
        return blocks.palette().get(blocks.blocks()[(y * blocks.length() + z) * blocks.width() + x]);
    }

    private static long bells(com.storynpcs.domain.schematic.Schematic blocks) {
        return java.util.Arrays.stream(blocks.blocks()).filter(one -> blocks.palette().get(one).startsWith("minecraft:bell")).count();
    }

    /** Whoever gives something in the winter belongs to the winter, and so on: nobody lives in two seasons. */
    @Test
    void everybodyBelongsToOneSeason() {
        for (NpcDefinition npc : registry.getAllNpcs()) {
            var asks = npc.getAvailability() == null ? List.<DialogueCondition>of() : npc.getAvailability().getConditions();
            boolean fights = id("stilled").equals(npc.getFactionId());
            assertThat(asks.stream().filter(one -> one.getType() == DialogueCondition.Type.SITE_LOOK).count())
                    .as(npc.getId() + "").isEqualTo(fights ? 0 : 1);
        }
        // Quests until the bell are for the winter, the last one is for the spring.
        for (var quest : quests()) {
            boolean spring = quest.getId().equals(id("w9_an_evening_out"));
            for (var step : quest.getObjectives()) {
                var npc = NamespacedId.parse(step.getTarget()).flatMap(registry::getNpc);
                if (npc.isEmpty() || npc.get().getAvailability() == null) continue;
                String look = npc.get().getAvailability().getConditions().getFirst().getOperator();
                assertThat(look).as(quest.getId() + " " + step.getId()).isEqualTo(spring ? "!=" : "==");
            }
        }
    }

    /** No roll may stand between a player and the end of the story. */
    @Test
    void noQuestNeedsLuck() {
        for (String step : List.of("w2_the_silent_bell truth", "w8_first_bell ansgar")) {
            String[] names = step.split(" ");
            assertThat(answers()).as(step).anyMatch(one -> one.getCheck() == null && one.getActions().stream()
                    .anyMatch(action -> action.getType() == DialogueAction.Type.ADVANCE_QUEST
                            && ("sorrelwick:" + names[0]).equals(action.getTarget()) && names[1].equals(action.getValue())));
        }
        assertThat(answers().stream().filter(one -> one.getCheck() != null).map(one -> one.getCheck().getId())
                .collect(Collectors.toSet())).containsExactlyInAnyOrder(id("persuasion"), id("nerve"), id("winter_lore"));
        // Whoever fails starts nothing and goes on talking.
        assertThat(answers().stream().filter(one -> one.getCheck() != null)).hasSizeGreaterThan(8)
                .allMatch(one -> !one.getCheck().getFailNodeId().isBlank());
    }

    /** Both ends of the story give their own title, and only one of them. */
    @Test
    void everyTitleCanBeEarned() {
        assertThat(registry.getAllTitles()).hasSize(5);
        for (String title : List.of("warm_hands", "gentle_hand")) {
            assertThat(answers()).as(title).anyMatch(one -> does(one, DialogueAction.Type.GIVE_TITLE, "sorrelwick:" + title));
        }
        Set<String> given = registry.getAllQuests().stream().flatMap(one -> one.getRewards().stream())
                .filter(one -> one.getType() == QuestReward.Type.TITLE).map(QuestReward::getTarget).collect(Collectors.toSet());
        answers().stream().flatMap(one -> one.getActions().stream()).filter(one -> one.getType() == DialogueAction.Type.GIVE_TITLE)
                .forEach(one -> given.add(one.getTarget()));
        assertThat(registry.getAllTitles()).allMatch(title -> title.getConditions().isEmpty()
                == given.contains(title.getId().toString()));
    }

    /** Everybody of the spring has a day, and in the evening they are at the inn. */
    @Test
    void theInnIsFullInTheEvening() {
        var spring = registry.getAllNpcs().stream().filter(one -> one.getAvailability() != null
                && !"winter".equals(one.getAvailability().getConditions().getFirst().getValue())
                || one.getAvailability() != null && "!=".equals(one.getAvailability().getConditions().getFirst().getOperator())).toList();
        assertThat(spring).hasSize(11).allMatch(one -> one.getRoutine() != null);
        var chairs = spring.stream().flatMap(one -> one.getRoutine().getSteps().stream())
                .filter(step -> step.getAt().equals("18:00")).map(step -> step.getPlace().x() + " " + step.getPlace().z()).toList();
        assertThat(chairs).hasSize(10).doesNotHaveDuplicates();
    }

    /** The village can be built turned, and then the north is somewhere else. */
    @Test
    void nobodyShowsTheWayByTheCompass() {
        var compass = java.util.regex.Pattern.compile("(?i)\\b(north|south|east|west)(ern|-(east|west))?\\b");
        for (var one : contents.definitions()) {
            if (!one.type().equals("dialogues") && !one.type().equals("quests")) continue;
            String said = one.text().replaceAll("(?m)^\\s*#.*", "").replaceAll("(?m)itemData:.*", "");
            assertThat(compass.matcher(said).results().map(java.util.regex.MatchResult::group).toList()).as(one.id().toString()).isEmpty();
        }
    }
}

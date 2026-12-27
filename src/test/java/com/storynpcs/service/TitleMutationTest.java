package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.api.event.TitleEvent;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.title.Title;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TitleMutationTest {

    private static final NamespacedId HERO = NamespacedId.of("storynpcs:hero");
    private static final NamespacedId MINER = NamespacedId.of("storynpcs:miner");

    @TempDir Path folder;

    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final List<TitleEvent> events = new ArrayList<>();
    private final UUID player = UUID.randomUUID();
    private ProgressionRepository progressions;
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp() {
        var publisher = new EventPublisher();
        publisher.register(event -> { if (event instanceof TitleEvent title) events.add(title); });
        progressions = new ProgressionRepository(folder);
        service = new StoryNpcsApplicationService(registry, progressions, publisher);
        registry.registerTitle(new Title(HERO, "Hero"));
        registry.registerTitle(new Title(MINER, "Miner"));
    }

    private static MutationRequest request(String action, NamespacedId id, long revision) {
        String capability = action.equals("delete") ? "title.delete" : "title.mutate";
        return new MutationRequest("title." + action, "command", capability, id, revision, UUID.randomUUID(), 2);
    }

    private List<TitleEvent.Kind> kinds() { return events.stream().map(TitleEvent::kind).toList(); }

    @Test
    @DisplayName("A title is saved, does not change with the object it came from, and is deleted")
    void savedAndDeleted() {
        NamespacedId id = NamespacedId.of("storynpcs:baron");
        Title mine = new Title(id, "Baron");
        mine.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.LEVEL, "PLAYER", ">=", "30")));
        mine.setKeep(false);
        var saved = service.saveTitle(request("replace", id, 0), mine);
        assertThat(saved.newlyApplied()).as(saved.formatReport(5)).isTrue();
        mine.setName("Changed behind the back");
        mine.getConditions().getFirst().setValue("1");
        Title kept = registry.getTitle(id).orElseThrow();
        assertThat(kept.getName()).isEqualTo("Baron");
        assertThat(kept.getConditions().getFirst().getValue()).isEqualTo("30");
        assertThat(kept.isKeep()).isFalse();
        assertThat(service.deleteTitle(request("delete", id, service.currentRevision("title", id))).applied()).isTrue();
        assertThat(registry.getTitle(id)).isEmpty();
    }

    @Test
    @DisplayName("One without a name or with a broken condition is not saved")
    void mistakes() {
        assertThat(service.saveTitle(new Title(HERO, " ")).hasErrors()).isTrue();
        Title broken = new Title(HERO, "Hero");
        broken.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.LEVEL, "PLAYER", ">=", "many")));
        assertThat(service.saveTitle(broken).hasErrors()).isTrue();
        assertThatThrownBy(() -> new Title(HERO, "x".repeat(Title.MAX_NAME + 1))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("A player earns a title once, wears one at a time, and only what they earned")
    void wearing() {
        assertThat(service.wearTitle(player, HERO)).as("not earned").isFalse();
        assertThat(service.earnTitle(player, HERO)).isTrue();
        assertThat(service.earnTitle(player, HERO)).isFalse();
        assertThat(service.wearTitle(player, HERO)).isTrue();
        service.earnTitle(player, MINER);
        assertThat(service.wearTitle(player, MINER)).isTrue();
        assertThat(progressions.getOrCreate(player).getWornTitle()).isEqualTo(MINER);
        assertThat(service.wearTitle(player, null)).isTrue();
        assertThat(kinds()).containsExactly(TitleEvent.Kind.EARNED, TitleEvent.Kind.PUT_ON, TitleEvent.Kind.EARNED,
                TitleEvent.Kind.TAKEN_OFF, TitleEvent.Kind.PUT_ON, TitleEvent.Kind.TAKEN_OFF);
    }

    @Test
    @DisplayName("A title that is switched off cannot be put on")
    void switchedOff() {
        service.earnTitle(player, HERO);
        registry.getTitle(HERO).orElseThrow().setEnabled(false);
        assertThat(service.wearTitle(player, HERO)).isFalse();
    }

    @Test
    @DisplayName("Who loses the title they wear wears none")
    void losing() {
        service.earnTitle(player, HERO);
        service.wearTitle(player, HERO);
        assertThat(service.loseTitle(player, HERO)).isTrue();
        assertThat(service.loseTitle(player, HERO)).isFalse();
        assertThat(progressions.getOrCreate(player).getWornTitle()).isNull();
    }

    @Test
    @DisplayName("Titles are still there after a restart, and in a copy of the progress")
    void kept() {
        service.earnTitle(player, HERO);
        service.wearTitle(player, HERO);
        PlayerProgression read = new ProgressionRepository(folder).getOrCreate(player);
        assertThat(read.getEarnedTitles()).containsExactly(HERO);
        assertThat(read.getWornTitle()).isEqualTo(HERO);
        PlayerProgression copy = read.copy();
        read.getEarnedTitles().clear();
        read.setWornTitle(null);
        assertThat(copy.getEarnedTitles()).containsExactly(HERO);
        read.restoreFrom(copy);
        assertThat(read.getWornTitle()).isEqualTo(HERO);
        assertThat(read.getEarnedTitles()).containsExactly(HERO);
    }

    @Test
    @DisplayName("Conditions can ask for a title, or for not having it")
    void condition() {
        var with = List.of(new DialogueCondition(DialogueCondition.Type.TITLE, HERO.toString(), "==", ""));
        var without = List.of(new DialogueCondition(DialogueCondition.Type.TITLE, HERO.toString(), "!=", ""));
        assertThat(service.meetsConditions(player, with)).isFalse();
        assertThat(service.meetsConditions(player, without)).isTrue();
        service.earnTitle(player, HERO);
        assertThat(service.meetsConditions(player, with)).isTrue();
        assertThat(service.meetsConditions(player, without)).isFalse();
    }

    @Test
    @DisplayName("A quest gives a title, also a second time without harm")
    void questReward() {
        NamespacedId questId = NamespacedId.of("storynpcs:trial");
        Quest quest = new Quest();
        quest.setId(questId);
        quest.setTitle("Trial");
        quest.setObjectives(List.of(new QuestObjective("wood", QuestObjective.Type.CUSTOM, "wood", 1)));
        quest.setRewards(List.of(new QuestReward(QuestReward.Type.TITLE, HERO.toString(), 1)));
        registry.registerQuest(quest);
        service.earnTitle(player, MINER);
        var state = progressions.getOrCreate(player).getQuestState(questId);
        state.setStatus(com.storynpcs.domain.progression.QuestProgressState.Status.IN_PROGRESS);
        state.getObjectiveCounts().put("wood", 1);
        assertThat(service.completeQuest(player, questId).outcome()).isEqualTo(QuestCompletionResult.Outcome.COMPLETED);
        assertThat(progressions.getOrCreate(player).getEarnedTitles()).containsExactly(MINER, HERO);
        assertThat(kinds()).containsExactly(TitleEvent.Kind.EARNED, TitleEvent.Kind.EARNED);
    }

    @Test
    @DisplayName("The title of the guide can be loaded, and one with a mistake says what is wrong")
    void files() throws IOException {
        var loader = new YamlDefinitionLoader(registry);
        ValidationResult result = new ValidationResult();
        String example = Files.readString(Path.of("docs/creator/examples/goblinbane_title.yaml"));
        Title title = loader.loadTitle(example, "goblinbane", result);
        assertThat(result.hasErrors()).as(result.formatReport(5)).isFalse();
        assertThat(title.getColor()).isEqualTo(0x9BE36A);
        assertThat(Files.readString(Path.of("docs/creator/TITLES.md"))).contains(example);

        ValidationResult wrong = new ValidationResult();
        assertThat(loader.loadTitle("id: a:b\nschemaVersion: 1\nname: ''\n", "b", wrong)).isNull();
        assertThat(wrong.formatReport(5)).contains("TITLE_NAME_MISSING");
        assertThat(registry.getTitle(NamespacedId.of("a:b"))).isEmpty();
    }
}

package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.api.event.QuestCompleteEvent;
import com.storynpcs.api.event.QuestFailedEvent;
import com.storynpcs.api.event.StoryNpcsEvent;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;

class QuestRewardLuckTest {

    private static final NamespacedId QUEST = NamespacedId.of("storynpcs:hunt");
    private static final NamespacedId TOWN = NamespacedId.of("storynpcs:town");

    @TempDir Path folder;
    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final List<StoryNpcsEvent> events = new ArrayList<>();
    private final List<Integer> delivered = new ArrayList<>();
    /** What the next throws of the die give, from 0 to 99. */
    private final Deque<Integer> luck = new ArrayDeque<>();
    private final UUID player = UUID.randomUUID();
    private ProgressionRepository repository;
    private StoryNpcsApplicationService service;

    @BeforeEach
    void start() {
        registry.registerFaction(new Faction(TOWN, "Town", 0, -10, 10));
        repository = new ProgressionRepository(folder);
        service = service();
    }

    private StoryNpcsApplicationService service() {
        EventPublisher publisher = new EventPublisher();
        publisher.register(events::add);
        var made = new StoryNpcsApplicationService(registry, repository, publisher);
        made.setRewardSideEffectOverride((uuid, reward) -> delivered.add(reward.getAmount()));
        made.setRewardLuck(new RandomGenerator() {
            @Override public long nextLong() { throw new AssertionError("only whole numbers are asked for"); }
            @Override public int nextInt(int bound) { return luck.remove(); }
        });
        return made;
    }

    private static QuestReward xp(int amount, int chance, boolean pick) {
        QuestReward reward = new QuestReward(QuestReward.Type.EXPERIENCE, "xp", amount);
        reward.setChance(chance);
        reward.setPick(pick);
        return reward;
    }

    private Quest quest(QuestReward... rewards) {
        Quest quest = new Quest(QUEST, "The hunt");
        quest.setRepeatType(Quest.RepeatType.REPEATABLE);
        quest.setObjectives(new ArrayList<>(List.of(
                new QuestObjective("wolves", QuestObjective.Type.KILL_ENTITY, "minecraft:wolf", 2))));
        quest.setRewards(new ArrayList<>(Arrays.asList(rewards)));
        registry.registerQuest(quest);
        return quest;
    }

    private long revision() { return repository.getOrCreate(player).getQuestRevision(); }

    private void begin() {
        assertThat(service.mutateQuestProgression(QuestProgressionMutationRequest.start(
                "system", null, player, QUEST, revision(), UUID.randomUUID())).applied()).isTrue();
    }

    private void defeat(int wolves) {
        service.mutateQuestProgression(QuestProgressionMutationRequest.progress(
                "system", null, player, QUEST, "wolves", wolves, revision(), UUID.randomUUID()));
    }

    private void finish() { defeat(2); }

    private QuestCompleteEvent told() {
        return (QuestCompleteEvent) events.stream().filter(QuestCompleteEvent.class::isInstance)
                .reduce((first, last) -> last).orElseThrow();
    }
    private QuestProgressState state() { return repository.getOrCreate(player).getQuestState(QUEST); }

    @Test
    @DisplayName("A reward with a chance comes only with luck, and each time the quest is done luck decides anew")
    void chance() {
        quest(xp(1, 100, false), xp(2, 30, false));
        luck.addAll(List.of(30, 29));
        begin();
        finish();
        assertThat(delivered).as("30 is not below 30").containsExactly(1);
        assertThat(told().received()).extracting(QuestReward::getAmount).containsExactly(1);
        begin();
        finish();
        assertThat(delivered).containsExactly(1, 1, 2);
        assertThat(luck).isEmpty();
    }

    @Test
    @DisplayName("Rewards to pick from wait for the player, over a restart too, and only one is given")
    void pick() {
        quest(xp(1, 100, false), xp(10, 100, true), xp(20, 100, true), xp(30, 100, true));
        begin();
        finish();
        assertThat(delivered).containsExactly(1);
        assertThat(told().choices()).hasSize(3);

        repository.clearCache();
        service = service();
        var choice = service.rewardChoices(player).getFirst();
        assertThat(choice.title()).isEqualTo("The hunt");
        assertThat(service.pickReward(player, choice.id(), 3)).as("no such reward").isEmpty();
        assertThat(service.pickReward(player, UUID.randomUUID(), 0)).as("no such choice").isEmpty();
        assertThat(service.pickReward(player, choice.id(), 1)).get().extracting(QuestReward::getAmount).isEqualTo(20);
        assertThat(service.pickReward(player, choice.id(), 2)).as("one is enough").isEmpty();
        assertThat(delivered).containsExactly(1, 20);
        assertThat(service.rewardChoices(player)).isEmpty();
    }

    @Test
    @DisplayName("Changing the quest later does not change what already waits")
    void choicesKeepTheirRewards() {
        Quest quest = quest(xp(10, 100, true), xp(20, 100, true));
        begin();
        finish();
        quest.getRewards().getFirst().setAmount(9999);
        assertThat(service.rewardChoices(player).getFirst().rewards()).extracting(QuestReward::getAmount)
                .containsExactly(10, 20);
    }

    @Test
    @DisplayName("When luck leaves one to pick, the player simply gets it")
    void nothingToPick() {
        quest(xp(10, 50, true), xp(20, 50, true));
        luck.addAll(List.of(0, 99));
        begin();
        finish();
        assertThat(delivered).containsExactly(10);
        assertThat(told().choices()).isEmpty();
        assertThat(service.rewardChoices(player)).isEmpty();
    }

    @Test
    @DisplayName("Standing with a faction has the same luck and choice as everything else")
    void factionPoints() {
        QuestReward sure = new QuestReward(QuestReward.Type.FACTION_POINTS, TOWN.toString(), 5);
        QuestReward missed = new QuestReward(QuestReward.Type.FACTION_POINTS, TOWN.toString(), 100);
        missed.setChance(10);
        QuestReward picked = new QuestReward(QuestReward.Type.FACTION_POINTS, TOWN.toString(), 40);
        picked.setPick(true);
        quest(sure, missed, picked, xp(1, 100, true));
        int before = registry.getFaction(TOWN).orElseThrow().getDefaultPoints();
        luck.add(10);
        begin();
        finish();
        assertThat(repository.getOrCreate(player).getFactionScore(TOWN, before)).isEqualTo(before + 5);
        service.pickReward(player, service.rewardChoices(player).getFirst().id(), 0);
        assertThat(repository.getOrCreate(player).getFactionScore(TOWN, before)).isEqualTo(before + 45);
    }

    @Test
    @DisplayName("Rewards can be given without a quest, and one that can't be given does not hold back the others")
    void withoutAQuest() {
        QuestReward broken = new QuestReward(QuestReward.Type.FACTION_POINTS, "storynpcs:nobody", 5);
        var given = service.giveRewards(player, List.of(broken, xp(1, 100, false), xp(2, 100, true), xp(3, 100, true)),
                NamespacedId.of("storynpcs:board"), "The board");
        assertThat(given.received()).extracting(QuestReward::getAmount).containsExactly(1);
        assertThat(given.choices()).hasSize(2);
        assertThat(service.rewardChoices(player)).singleElement().extracting(choice -> choice.title()).isEqualTo("The board");
        assertThat(delivered).containsExactly(1);
    }

    @Test
    @DisplayName("A quest whose time is up fails, gives nothing and can be started from the beginning")
    void timeIsUp() {
        quest(xp(1, 100, false));
        begin();
        defeat(1);
        assertThat(fail().applied()).isTrue();
        assertThat(state().getStatus()).isEqualTo(QuestProgressState.Status.FAILED);
        assertThat(events).filteredOn(QuestFailedEvent.class::isInstance).hasSize(1);
        assertThat(fail().applied()).as("already over").isFalse();
        finish();
        assertThat(delivered).isEmpty();

        begin();
        assertThat(state().getStatus()).isEqualTo(QuestProgressState.Status.IN_PROGRESS);
        assertThat(state().getCount("wolves")).isZero();
        finish();
        assertThat(delivered).containsExactly(1);
        assertThat(fail().applied()).as("done is done").isFalse();
    }

    private CanonicalMutationResult fail() {
        return service.mutateQuestProgression(QuestProgressionMutationRequest.fail("system", null, player, QUEST,
                revision(), UUID.randomUUID()));
    }
}

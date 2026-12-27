package com.storynpcs.service;

import com.storynpcs.api.event.DialogueCheckEvent;
import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.config.Setting;
import com.storynpcs.domain.check.CheckBonus;
import com.storynpcs.domain.check.CheckShow;
import com.storynpcs.domain.check.DialogueCheck;
import com.storynpcs.domain.check.DialogueCheck.AfterFail;
import com.storynpcs.domain.check.DialogueCheck.AfterPass;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.title.Title;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.service.CheckTag.State;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SkillChecksTest {

    private static final NamespacedId TALK = NamespacedId.of("storynpcs:gate");
    private static final NamespacedId CHARM = NamespacedId.of("storynpcs:charm");
    private static final NamespacedId GUARD = NamespacedId.of("storynpcs:guard");
    private static final NamespacedId FRIEND = NamespacedId.of("storynpcs:friend");

    @TempDir Path folder;

    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final List<DialogueCheckEvent> events = new ArrayList<>();
    private final UUID player = UUID.randomUUID();
    /** What the dice show next. */
    private final Deque<Integer> dice = new ArrayDeque<>();
    private final DialogueCheck check = new DialogueCheck(CHARM, 12, "refused");
    private long now = 1_000_000_000L;
    private ProgressionRepository progressions;
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp() {
        registry.registerFaction(new Faction(GUARD, "Guard"));
        registry.registerTitle(new Title(FRIEND, "Friend"));
        SkillCheck charm = new SkillCheck(CHARM, "Charm");
        CheckBonus known = new CheckBonus("", 1);
        known.setFrom(DialogueCondition.Type.FACTION_POINTS);
        known.setTarget(GUARD.toString());
        known.setPer(100);
        CheckBonus friend = new CheckBonus("A friend", 2);
        friend.setConditions(List.of(new DialogueCondition(DialogueCondition.Type.TITLE, FRIEND.toString(), "==", "")));
        charm.setBonuses(List.of(known, friend));
        registry.registerCheck(charm);

        DialogueGraph talk = new DialogueGraph(TALK, "Gate", "start");
        DialogueNode start = new DialogueNode("start", "Halt!");
        DialogueEdge ask = new DialogueEdge("Let me in.", "open");
        ask.setCheck(check);
        ask.getActions().add(new DialogueAction(DialogueAction.Type.GIVE_TITLE, FRIEND.toString(), ""));
        start.addOption(ask);
        start.addOption(new DialogueEdge("Goodbye.", null));
        talk.addNode(start);
        talk.addNode(new DialogueNode("open", "Come in."));
        DialogueNode refused = new DialogueNode("refused", "No.");
        refused.addOption(new DialogueEdge("Listen...", "start"));
        talk.addNode(refused);
        registry.registerDialogue(talk);
        open();
        score(0);
    }

    /** As after a restart of the server. */
    private void open() {
        var publisher = new EventPublisher();
        publisher.register(event -> { if (event instanceof DialogueCheckEvent rolled) events.add(rolled); });
        progressions = new ProgressionRepository(folder);
        service = new StoryNpcsApplicationService(registry, progressions, publisher);
        service.getSkillChecks().setChance(sides -> dice.remove() - 1, () -> now);
    }

    @AfterEach
    void settingsAsBefore() {
        for (Setting<?> setting : List.of(ServerSettings.CHECKS_ENABLED, ServerSettings.CHECKS_DICE, ServerSettings.CHECKS_EXTREMES_DECIDE,
                ServerSettings.CHECKS_SHOW, ServerSettings.CHECKS_SHOW_LOCKED, ServerSettings.CHECKS_RETRY_MINUTES)) reset(setting);
    }

    private static <T> void reset(Setting<T> setting) { setting.set(setting.defaultValue()); }

    private PlayerProgression progress() { return progressions.getOrCreate(player); }

    private void score(int points) { progress().setFactionScore(GUARD, points); }

    private DialogueView talk() { return service.startDialogue(player, TALK); }

    /** Asks, with these dice. */
    private DialogueView ask(int... faces) {
        talk();
        for (int face : faces) dice.add(face);
        DialogueView view = service.chooseDialogueOption(player, 0);
        assertThat(dice).as("as many dice as expected").isEmpty();
        return view;
    }

    private CheckTag tag() { return talk().optionChecks().getFirst().orElseThrow(); }

    private boolean isFriend() { return progress().hasTitle(FRIEND); }

    @Test
    @DisplayName("A roll that is high enough does what the answer does")
    void passes() {
        score(300);
        assertThat(tag()).returns(3, CheckTag::bonus).returns(60, CheckTag::chance).returns(State.OPEN, CheckTag::state);
        assertThat(ask(9).nodeId()).isEqualTo("open");
        assertThat(isFriend()).isTrue();
        CheckRoll roll = service.consumeCheckRoll(player).orElseThrow();
        assertThat(roll).returns(12, CheckRoll::total).returns(true, CheckRoll::passed).returns(false, CheckRoll::decided);
        assertThat(service.consumeCheckRoll(player)).as("shown once").isEmpty();
        assertThat(events).singleElement().returns(true, DialogueCheckEvent::passed).returns(CHARM, DialogueCheckEvent::checkId);
    }

    @Test
    @DisplayName("A roll that is too low leads to the other line, and nothing of the answer happens")
    void fails() {
        score(300);
        DialogueView view = ask(8);
        assertThat(view.nodeId()).isEqualTo("refused");
        assertThat(view.text()).isEqualTo("No.");
        assertThat(isFriend()).isFalse();
        assertThat(service.consumeCheckRoll(player).orElseThrow().passed()).isFalse();
        assertThat(service.chooseDialogueOption(player, 0).nodeId()).as("the conversation goes on").isEqualTo("start");
    }

    @Test
    @DisplayName("A 20 always succeeds and a 1 always fails, unless the server says otherwise")
    void extremes() {
        check.setAfterFail(AfterFail.ROLL);
        check.setAfterPass(AfterPass.ROLL);
        check.setDifficulty(100);
        assertThat(ask(20).nodeId()).isEqualTo("open");
        assertThat(service.consumeCheckRoll(player).orElseThrow().decided()).isTrue();
        ServerSettings.CHECKS_EXTREMES_DECIDE.set(false);
        assertThat(ask(20).nodeId()).isEqualTo("refused");
        check.setDifficulty(1);
        assertThat(ask(1).nodeId()).isEqualTo("open");
        ServerSettings.CHECKS_EXTREMES_DECIDE.set(true);
        assertThat(ask(1).nodeId()).isEqualTo("refused");
    }

    @Test
    @DisplayName("Who fails has to wait, also over a restart, and choosing the answer all the same rolls nothing")
    void waits() {
        ask(2);
        progressions.saveAll();
        open();
        now += 5 * 60_000;
        assertThat(tag()).returns(State.WAITING, CheckTag::state).returns(15 * 60, CheckTag::waitSeconds);
        assertThat(ask().nodeId()).isEqualTo("start");
        assertThat(events).hasSize(1);
        now += 15 * 60_000;
        assertThat(tag().state()).isEqualTo(State.OPEN);
        assertThat(ask(19).nodeId()).isEqualTo("open");
    }

    @Test
    @DisplayName("An answer can have its own wait, and a clock that was set back does not make it longer")
    void ownWait() {
        check.setWaitMinutes(60);
        ask(2);
        now += 59 * 60_000 + 500;
        assertThat(tag().waitSeconds()).isEqualTo(60);
        now -= 1_000_000_000L;
        assertThat(tag().state()).isEqualTo(State.OPEN);
        now += 1_000_000_000L;
        check.setWaitMinutes(0);
        assertThat(tag().state()).isEqualTo(State.OPEN);
    }

    @Test
    @DisplayName("Or they have to get better first, or never get a second try")
    void betterOrNever() {
        check.setAfterFail(AfterFail.BETTER);
        score(200);
        ask(2);
        now += 1_000_000_000L;
        assertThat(tag().state()).isEqualTo(State.NEEDS_BETTER);
        score(299);
        assertThat(ask().nodeId()).isEqualTo("start");
        score(300);
        assertThat(tag().state()).isEqualTo(State.OPEN);
        check.setAfterFail(AfterFail.NEVER);
        assertThat(tag().state()).isEqualTo(State.LOST);
        assertThat(ask().nodeId()).isEqualTo("start");
        assertThat(service.getSkillChecks().forget(progress(), NamespacedId.of("storynpcs:other"))).isZero();
        assertThat(service.getSkillChecks().forget(progress(), TALK)).isEqualTo(1);
        assertThat(tag().state()).isEqualTo(State.OPEN);
    }

    @Test
    @DisplayName("After success it works without a roll, is rolled again, or is gone")
    void afterSuccess() {
        ask(15);
        assertThat(tag().state()).isEqualTo(State.PASSED);
        assertThat(ask().nodeId()).isEqualTo("open");
        check.setAfterPass(AfterPass.ROLL);
        assertThat(tag().state()).isEqualTo(State.OPEN);
        assertThat(ask(2).nodeId()).isEqualTo("refused");
        ServerSettings.CHECKS_RETRY_MINUTES.set(0L);
        ask(15);
        check.setAfterPass(AfterPass.HIDE);
        assertThat(talk().options()).containsExactly("Goodbye.");
    }

    @Test
    @DisplayName("Servers can leave out answers that wait")
    void hiddenWhileLocked() {
        ServerSettings.CHECKS_SHOW_LOCKED.set(false);
        ask(2);
        assertThat(talk().options()).containsExactly("Goodbye.");
        now += 20 * 60_000;
        assertThat(talk().options()).hasSize(2);
    }

    @Test
    @DisplayName("Turned off, every answer works without a roll, and one that is there once stays gone")
    void turnedOff() {
        ask(2);
        ServerSettings.CHECKS_ENABLED.set(false);
        assertThat(talk().optionChecks().getFirst()).isEmpty();
        check.setAfterPass(AfterPass.HIDE);
        assertThat(ask().nodeId()).isEqualTo("open");
        assertThat(isFriend()).isTrue();
        assertThat(service.consumeCheckRoll(player)).isEmpty();
        assertThat(talk().options()).containsExactly("Goodbye.");
    }

    @Test
    @DisplayName("Players only see what the server wants to show")
    void show() {
        ServerSettings.CHECKS_SHOW.set(CheckShow.DIFFICULTY);
        assertThat(tag()).returns(true, CheckTag::showsDifficulty).returns(false, CheckTag::showsChance);
        ServerSettings.CHECKS_SHOW.set(CheckShow.NOTHING);
        score(300);
        assertThat(tag()).returns(false, CheckTag::showsDifficulty).returns(0, CheckTag::bonus).returns(List.of(), CheckTag::parts);
        ask(5);
        assertThat(service.consumeCheckRoll(player).orElseThrow().difficulty()).isEqualTo(CheckTag.HIDDEN);
    }

    @Test
    @DisplayName("Dice of the server, dice of the skill, and none at all")
    void otherDice() {
        check.setAfterFail(AfterFail.ROLL);
        ServerSettings.CHECKS_DICE.set("2d6");
        assertThat(ask(5, 6).nodeId()).isEqualTo("refused");
        SkillCheck charm = registry.getCheck(CHARM).orElseThrow();
        charm.setDice("none");
        assertThat(ask().nodeId()).isEqualTo("refused");
        score(1200);
        assertThat(tag().chance()).isEqualTo(100);
        assertThat(ask().nodeId()).isEqualTo("open");
    }

    @Test
    @DisplayName("Bonuses add up, and one with conditions only counts for those who meet them")
    void bonuses() {
        score(250);
        assertThat(service.getSkillChecks().skillOf(progress(), CHARM).bonus()).isEqualTo(2);
        progress().earnTitle(FRIEND);
        var skill = service.getSkillChecks().skillOf(progress(), CHARM);
        assertThat(skill.bonus()).isEqualTo(4);
        assertThat(skill.parts()).extracting(part -> part.name().getString()).containsExactly("Guard", "A friend");
        score(-250);
        assertThat(service.getSkillChecks().skillOf(progress(), CHARM).bonus()).isZero();
    }

    @Test
    @DisplayName("A skill without a file is a plain roll")
    void unknownSkill() {
        check.setId(NamespacedId.of("storynpcs:sleight_of_hand"));
        assertThat(tag().name().getString()).isEqualTo("Sleight of hand");
        assertThat(ask(12).nodeId()).isEqualTo("open");
    }

    @Test
    @DisplayName("Answers with the same skill on one line are remembered on their own")
    void sameSkillTwice() {
        DialogueEdge second = new DialogueEdge("Please?", "open");
        second.setCheck(new DialogueCheck(CHARM, 5, "refused"));
        registry.getDialogue(TALK).orElseThrow().getNode("start").orElseThrow().addOption(second);
        ask(2);
        var tags = talk().optionChecks();
        assertThat(tags.getFirst().orElseThrow().state()).isEqualTo(State.WAITING);
        assertThat(tags.getLast().orElseThrow().state()).isEqualTo(State.OPEN);
    }

    @Test
    @DisplayName("The condition asks for the bonus without a roll")
    void condition() {
        DialogueEdge secret = new DialogueEdge("You know me.", "open");
        secret.getConditions().add(new DialogueCondition(DialogueCondition.Type.CHECK, CHARM.toString(), ">=", "3"));
        registry.getDialogue(TALK).orElseThrow().getNode("start").orElseThrow().addOption(secret);
        assertThat(talk().options()).hasSize(2);
        score(300);
        assertThat(talk().options()).hasSize(3);
    }

    @Test
    @DisplayName("A roll outside of a conversation is not remembered")
    void rollByCommand() {
        dice.add(12);
        assertThat(service.getSkillChecks().roll(progress(), CHARM, 12).passed()).isTrue();
        assertThat(progress().getChecks()).isEmpty();
        assertThat(events).singleElement().returns(null, DialogueCheckEvent::dialogueId);
    }

    @Test
    @DisplayName("A skill is saved, does not change with the object it came from, and is deleted")
    void savedAndDeleted() {
        NamespacedId id = NamespacedId.of("storynpcs:lore");
        SkillCheck lore = new SkillCheck(id, "Lore");
        lore.setBonuses(List.of(new CheckBonus("Books", 1)));
        assertThat(service.saveCheck(request("replace", id, 0), lore).newlyApplied()).isTrue();
        lore.setName("Changed behind the back");
        lore.getBonuses().getFirst().setAmount(9);
        SkillCheck kept = registry.getCheck(id).orElseThrow();
        assertThat(kept.getName()).isEqualTo("Lore");
        assertThat(kept.getBonuses().getFirst().getAmount()).isEqualTo(1);
        assertThat(service.saveCheck(new SkillCheck(id, " ")).hasErrors()).isTrue();
        assertThat(service.deleteCheck(request("delete", id, service.currentRevision("check", id))).applied()).isTrue();
        assertThat(registry.getCheck(id)).isEmpty();
    }

    private static MutationRequest request(String action, NamespacedId id, long revision) {
        String capability = action.equals("delete") ? "check.delete" : "check.mutate";
        return new MutationRequest("check." + action, "command", capability, id, revision, UUID.randomUUID(), 2);
    }
}

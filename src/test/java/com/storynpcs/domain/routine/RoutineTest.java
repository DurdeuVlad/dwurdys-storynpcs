package com.storynpcs.domain.routine;

import com.storynpcs.domain.ai.Waypoint;
import com.storynpcs.domain.ai.WaypointPath;
import com.storynpcs.domain.animation.AnimationMoment;
import com.storynpcs.domain.boss.BossLook;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.yaml.CrossReferenceValidator;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import com.storynpcs.yaml.YamlDefinitionWriter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class RoutineTest {

    private static final String HEAD = "schemaVersion: 1\nid: \"storynpcs:maren\"\ndisplay: { name: \"Maren\" }\n";

    private static long time(int day, String clock) {
        return day * (long) GameClock.DAY + GameClock.tick(GameClock.parse(clock).orElseThrow());
    }

    private static RoutineStep step(String at, Activity activity, Consumer<RoutineStep> setup) {
        RoutineStep step = new RoutineStep(at, activity);
        setup.accept(step);
        return step;
    }

    private static Routine day(RoutineStep... steps) {
        Routine day = new Routine();
        day.setSteps(List.of(steps));
        return day;
    }

    private static NpcDefinition load(String yaml, ValidationResult result) {
        return new YamlDefinitionLoader(new DefinitionRegistry()).loadNpc(yaml, "maren.yaml", result);
    }

    // ---- what counts when ----

    @ParameterizedTest
    @CsvSource({"08:00, WORK", "17:59, WORK", "18:00, SIT", "21:59, SIT", "22:00, SLEEP", "03:00, SLEEP", "07:59, SLEEP"})
    @DisplayName("Each part of the day lasts until the next begins, also past midnight")
    void usualDay(String clock, Activity activity) {
        assertThat(Routine.usualDay().stepAt(time(3, clock), false).getActivity()).isEqualTo(activity);
    }

    @Test
    @DisplayName("The order in the file does not matter, and one step alone lasts all day")
    void anyOrder() {
        Routine day = day(new RoutineStep("22:00", Activity.SLEEP), new RoutineStep("08:00", Activity.WORK));
        assertThat(day.stepAt(time(0, "09:00"), false).getActivity()).isEqualTo(Activity.WORK);
        assertThat(day(new RoutineStep("12:00", Activity.STAND)).stepAt(time(0, "11:00"), false)).isNotNull();
    }

    @Test
    @DisplayName("A step for rain counts before one for any weather, and only while it rains")
    void weather() {
        Routine day = day(new RoutineStep("08:00", Activity.WORK),
                step("08:00", Activity.SIT, step -> step.setWeather(RoutineStep.Weather.RAIN)),
                step("12:00", Activity.STAND, step -> step.setWeather(RoutineStep.Weather.CLEAR)));
        assertThat(day.stepAt(time(0, "09:00"), false).getActivity()).isEqualTo(Activity.WORK);
        assertThat(day.stepAt(time(0, "09:00"), true).getActivity()).isEqualTo(Activity.SIT);
        assertThat(day.stepAt(time(0, "13:00"), false).getActivity()).isEqualTo(Activity.STAND);
        assertThat(day.stepAt(time(0, "13:00"), true).getActivity()).isEqualTo(Activity.SIT);
        assertThat(day(day.getSteps().get(1)).stepAt(0, false)).as("nothing for dry weather").isNull();
    }

    @Test
    @DisplayName("On days without a step the one before goes on, and a week has seven days")
    void days() {
        Routine day = day(new RoutineStep("08:00", Activity.WORK),
                step("18:00", Activity.SIT, step -> step.setDays(List.of(7, 6, 6))));
        assertThat(day.getSteps().get(1).getDays()).containsExactly(6, 7);
        assertThat(day.stepAt(time(0, "19:00"), false).getActivity()).isEqualTo(Activity.WORK);
        assertThat(day.stepAt(time(5, "19:00"), false).getActivity()).isEqualTo(Activity.SIT);
        assertThat(day.stepAt(time(6, "07:00"), false).getActivity()).as("the night after").isEqualTo(Activity.SIT);
        assertThat(day.stepAt(time(7, "19:00"), false).getActivity()).isEqualTo(Activity.WORK);
        assertThat(day.stepAt(time(12, "19:00"), false).getActivity()).isEqualTo(Activity.SIT);
    }

    @Test
    @DisplayName("Players hear when the shop opens again")
    void next() {
        Routine day = Routine.usualDay();
        assertThat(day.next(time(2, "23:00"), false, RoutineStep::offersServices)).hasValue(time(2, "08:00") + GameClock.DAY);
        assertThat(day.next(time(2, "18:00"), false, step -> !step.talks())).hasValue(time(2, "22:00"));
        assertThat(day(new RoutineStep("08:00", Activity.SLEEP)).next(0, false, RoutineStep::talks)).isEmpty();
        Routine weekend = day(new RoutineStep("08:00", Activity.SLEEP),
                step("10:00", Activity.WORK, step -> step.setDays(List.of(7))));
        assertThat(weekend.next(time(0, "11:00"), false, RoutineStep::talks)).hasValue(time(6, "10:00"));
    }

    @Test
    @DisplayName("A shop is closed while its keeper rests, unless the author says otherwise")
    void usualServices() {
        for (Activity activity : Activity.values()) {
            RoutineStep step = new RoutineStep("08:00", activity);
            assertThat(step.offersServices()).as(activity.name()).isEqualTo(activity != Activity.SIT && activity != Activity.SLEEP);
            assertThat(step.talks()).as(activity.name()).isEqualTo(activity != Activity.SLEEP);
        }
        assertThat(step("18:00", Activity.SIT, step -> step.setServices(true)).offersServices()).isTrue();
        assertThat(step("08:00", Activity.WORK, step -> step.setTalk(false)).talks()).isFalse();
    }

    // ---- how the NPC is meanwhile ----

    @Test
    @DisplayName("The NPC in the file stays as it is, only what the step names is different")
    void playedBy() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:maren"), "Maren");
        npc.setDialogueId(NamespacedId.of("storynpcs:usual"));
        npc.getAi().setMovementType(NpcAi.MovementType.WANDERING);
        npc.getAi().setAttackOnSight(true);
        npc.getInventory().equip(NpcInventory.ItemSlot.RIGHT_HAND, NpcItemStack.single(NamespacedId.of("minecraft:iron_sword")));
        npc.setVoice(new NpcVoice());
        npc.getVoice().setLinesFor(NpcVoice.Moment.IDLE, List.of("Fresh bread!"));
        RoutineStep evening = step("18:00", Activity.SIT, step -> {
            step.setLines(List.of("Cheers!"));
            step.setDialogueId(NamespacedId.of("storynpcs:tavern"));
            step.setAnimation(NamespacedId.of("storynpcs:wave"));
            step.setLook(new BossLook());
            step.getLook().setSkinTexture("storynpcs:textures/entity/evening.png");
        });
        NpcDefinition there = evening.playedBy(npc, true);
        assertThat(there.getAi().getAnimationStance()).isEqualTo(NpcAi.AnimationStance.SITTING);
        assertThat(there.getAi().getMovementType()).isEqualTo(NpcAi.MovementType.STANDING);
        assertThat(there.getVoice().linesFor(NpcVoice.Moment.IDLE)).containsExactly("Cheers!");
        assertThat(there.getDialogues()).containsExactly(NamespacedId.of("storynpcs:tavern"), NamespacedId.of("storynpcs:usual"));
        assertThat(there.getDisplay().getAnimations().get(AnimationMoment.STANDING)).isEqualTo(NamespacedId.of("storynpcs:wave"));
        assertThat(there.getDisplay().getSkinTexture()).isEqualTo("storynpcs:textures/entity/evening.png");
        NpcDefinition walking = evening.playedBy(npc, false);
        assertThat(walking.getAi().getAnimationStance()).isEqualTo(NpcAi.AnimationStance.NORMAL);

        assertThat(npc.getAi().getMovementType()).isEqualTo(NpcAi.MovementType.WANDERING);
        assertThat(npc.getVoice().linesFor(NpcVoice.Moment.IDLE)).containsExactly("Fresh bread!");
        assertThat(npc.getDialogues()).containsExactly(NamespacedId.of("storynpcs:usual"));

        NpcDefinition asleep = new RoutineStep("22:00", Activity.SLEEP).playedBy(npc, true);
        assertThat(asleep.getInventory().getEquipment()).as("nobody takes a sword to bed").isEmpty();
        assertThat(npc.getInventory().getEquipment()).hasSize(1);
        assertThat(asleep.getAi().isAttackOnSight()).as("it sees nobody").isFalse();
        assertThat(asleep.getVoice().linesFor(NpcVoice.Moment.IDLE)).isEmpty();
        assertThat(new RoutineStep("08:00", Activity.WORK).playedBy(npc, true).getAi().getMovementType())
                .isEqualTo(NpcAi.MovementType.WANDERING);
    }

    @Test
    @DisplayName("On patrol it takes the points of the step, or its own")
    void patrol() {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:guard"), "Guard");
        npc.getAi().setWaypointPath(path(1));
        assertThat(new RoutineStep("20:00", Activity.PATROL).playedBy(npc, true).getAi().getWaypointPath().size()).isEqualTo(1);
        var ai = step("20:00", Activity.PATROL, step -> step.setPath(path(3))).playedBy(npc, false).getAi();
        assertThat(ai.getWaypointPath().size()).isEqualTo(3);
        assertThat(ai.getMovementType()).as("a path has no place to arrive at first").isEqualTo(NpcAi.MovementType.PATHING);
    }

    private static WaypointPath path(int points) {
        WaypointPath path = new WaypointPath();
        for (int i = 0; i < points; i++) path.addWaypoint(new Waypoint(i, 64, 0, 0));
        return path;
    }

    // ---- the file ----

    @Test
    @DisplayName("The example of the guide loads, and comes back the same from a saved file")
    void example() throws Exception {
        var result = new ValidationResult();
        NpcDefinition npc = load(Files.readString(Path.of("docs/creator/examples/grocer_routine_npc.yaml")), result);
        assertThat(result.getDiagnostics()).as(result.formatReport()).isEmpty();
        var registry = new DefinitionRegistry();
        registry.registerNpc(npc);
        assertThat(CrossReferenceValidator.validate(registry).getDiagnostics()).isEmpty();
        String saved = new YamlDefinitionWriter().asText("npcs", npc);
        NpcDefinition again = load(saved, result);
        assertThat(new YamlDefinitionWriter().asText("npcs", again)).isEqualTo(saved);
        assertThat(again.getRoutine().getSteps()).hasSize(6);
        RoutineStep tavern = again.getRoutine().stepAt(time(0, "19:00"), false);
        assertThat(tavern.getPlace()).isEqualTo(new RoutinePlace(40.5, 64, -12.5, null));
        assertThat(tavern.search()).isEqualTo(6);
        assertThat(tavern.getLines()).hasSize(2);
    }

    @Test
    @DisplayName("An NPC without a routine gets no new line in its file")
    void nothingNew() throws Exception {
        NpcDefinition npc = load(HEAD, new ValidationResult());
        assertThat(npc.getRoutine()).isNull();
        assertThat(new YamlDefinitionWriter().asText("npcs", npc)).doesNotContain("routine");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{ at: \"8 am\", do: \"WORK\" } | step 1 needs a time",
            "{ at: \"08:00\", do: \"WORK\", days: [8] } | days are numbers from 1 to 7",
            "{ at: \"08:00\", do: \"WANDER\", radius: 65 } | radius must be between 0 and 64",
            "{ at: \"08:00\", do: \"SIT\", radius: 17 } | radius must be between 0 and 16",
            "{ at: \"08:00\", do: \"WORK\", speed: 9 } | speed must be between"})
    @DisplayName("Mistakes in the file are named")
    void mistakes(String step, String says) {
        var result = new ValidationResult();
        load(HEAD + "routine:\n  steps:\n    - " + step + "\n", result);
        assertThat(result.formatReport()).contains("ROUTINE_INVALID").contains(says);
    }

    @Test
    @DisplayName("A condition can ask for a time from the clock")
    void timeOfDay() {
        for (String fine : List.of("DAY", "night", "18:00..22:00")) assertThat(problems(fine)).as(fine).isEmpty();
        for (String wrong : List.of("EVENING", "18:00", "18:00..25:00")) assertThat(problems(wrong)).as(wrong).hasSize(1);
    }

    private static List<?> problems(String time) {
        var result = new ValidationResult();
        DialogueGraphValidator.checkCondition(result, "here",
                new DialogueCondition(DialogueCondition.Type.TIME_OF_DAY, time, "==", ""), "CODE");
        return result.getDiagnostics();
    }
}

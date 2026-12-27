package com.storynpcs.command;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventStart;
import com.storynpcs.domain.worldevent.WorldEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.DayOfWeek;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventPathTest {

    private static final EventPoint HERE = new EventPoint(10.5, 64, -3.5);

    private static WorldEvent change(String... steps) {
        WorldEvent event = new WorldEvent(NamespacedId.of("storynpcs:raid"), "Raid");
        for (String step : steps) {
            String[] words = step.split(" ", 3);
            event = words[0].equals("add") ? EventPath.add(event, words[1], words[2], HERE)
                    : EventPath.set(event, words[1], words[2], HERE);
        }
        return event;
    }

    @Test
    @DisplayName("A whole event can be made with commands alone, in short words")
    void fromNothing() {
        WorldEvent event = change("set place.at here", "add stages defeat minecraft:husk 5 storynpcs:captain",
                "add stages gather wheat 64", "set stages.2.at 1 70 -8.5", "set stages.1.enemies.1.count 7",
                "add starts every 90", "add starts real_time 20:00 saturday sunday", "add calendar 12-20..01-06 Winter Feast",
                "add rewards item emerald 3", "add rewards experience 100", "add rewards command say %player% won",
                "add protect storynpcs:innkeeper", "add won.commands say hello world", "set lost.next storynpcs:revenge",
                "set occupation.closesServices false", "add occupation.enemies minecraft:pillager 4", "set color blue");
        assertThat(event.validate().isValid()).isTrue();
        assertThat(event.getPlace().getAt()).isEqualTo(HERE);
        EventStage first = event.getStages().get(0);
        assertThat(first.getEnemies()).extracting(squad -> squad.getCount() + " " + squad.getId())
                .containsExactly("7 minecraft:husk", "1 storynpcs:captain");
        EventStage second = event.getStages().get(event.getStages().size() - 1);
        assertThat(second.getGoal()).isEqualTo(EventStage.Goal.GATHER);
        assertThat(second.getItem().itemId()).hasToString("minecraft:wheat");
        assertThat(second.getAmount()).isEqualTo(64);
        assertThat(second.getAt()).isEqualTo(new EventPoint(1, 70, -8.5));
        assertThat(event.getStarts().get(0).getMinutes()).isEqualTo(90);
        assertThat(event.getStarts().get(event.getStarts().size() - 1).getWhen()).isEqualTo(EventStart.When.REAL_TIME);
        assertThat(event.getStarts().get(event.getStarts().size() - 1).getDays()).containsExactly(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        assertThat(event.getCalendar().get(0).name()).isEqualTo("Winter Feast");
        assertThat(event.getRewards()).extracting(QuestReward::getTarget)
                .containsExactly("minecraft:emerald", null, "say %player% won");
        assertThat(event.getProtect()).containsExactly(NamespacedId.of("storynpcs:innkeeper"));
        assertThat(event.getAllCommands()).containsExactlyInAnyOrder("say hello world", "say %player% won");
        assertThat(event.getLost().getNext()).hasToString("storynpcs:revenge");
        assertThat(event.getOccupation().isClosesServices()).isFalse();
    }

    @Test
    @DisplayName("Whatever has no short words can be written as in the file")
    void asInTheFile() {
        WorldEvent event = change("add stages {goal: escort, caravan: [storynpcs:trader], route: [{x: 1, y: 2, z: 3}, {x: 9, y: 2, z: 3}]}",
                "add stages.1.route here", "set stages.1.route.1 here", "set calendar [{from: 10-31, to: 10-31, name: Halloween}]");
        assertThat(event.getStages().get(0).getRoute()).containsExactly(HERE, new EventPoint(9, 2, 3), HERE);
        assertThat(event.getCalendar()).hasSize(1);
        assertThat(EventPath.remove(event, "stages.1.route.2").getStages().get(0).getRoute()).containsExactly(HERE, HERE);
        assertThat(EventPath.set(event, "calendar", "none", HERE).getCalendar()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "set | stages.3.name | x | no 'stages.3'",
            "set | stagez | x | no 'stagez'",
            "set | stages | defeat | is a list",
            "set | minutes | long | minutes",
            "set | place.at | somewhere | three numbers",
            "add | minutes | 5 | is no list",
            "add | stages | dance | none of defeat",
            "add | starts | every hour | 'hour' is no number",
            "add | calendar | tomorrow | month first",
            "add | rewards | item | name what it gives",
            "set | place | here | values of its own"})
    @DisplayName("What does not fit is refused with the reason")
    void refuses(String how, String path, String value, String reason) {
        assertThatThrownBy(() -> change("add stages hold 30", how + " " + path + " " + value))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(reason);
    }

    @Test
    @DisplayName("Tab completion offers the names of the file, the entries that exist, and examples that work")
    void suggests() {
        WorldEvent event = change("add stages hold 30", "add stages.1.enemies minecraft:husk 2");
        assertThat(EventPath.suggest(event, "")).contains("stages", "starts", "occupation", "place");
        assertThat(EventPath.suggest(event, "stages.1.enemies.")).containsExactly("stages.1.enemies.1");
        assertThat(EventPath.suggest(event, "lost.next.")).as("an id is one word").isEmpty();
        assertThat(EventPath.suggestValues("color", false)).contains("red", "none");
        for (String path : new String[] {"stages", "starts", "stages.1.enemies", "rewards", "calendar", "stages.1.route"}) {
            for (String example : EventPath.suggestValues(path, true)) {
                if (path.equals("rewards") && !example.contains(" ")) continue; // still needs a target
                assertThat(EventPath.add(event, path, example, HERE)).as(path + " " + example).isNotNull();
            }
        }
    }
}

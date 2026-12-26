package com.storynpcs.runtime.quest;

import com.storynpcs.admin.RuntimeTunables;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GuideRulesTest {

    private final RuntimeTunables settings = new RuntimeTunables();

    private GuideRules with(String key, String value) {
        assertThat(settings.applyChanges(Map.of(key, value), settings.revision()).committed()).isTrue();
        return GuideRules.of(settings);
    }

    @Test
    void everythingIsOnUnlessTheOwnerSaysOtherwise() {
        assertThat(GuideRules.of(settings)).isEqualTo(new GuideRules(true, 96, true, true, true));
    }

    @Test
    void eachPartCanBeTurnedOffAlone() {
        assertThat(with("guide.arrows", "0")).isEqualTo(new GuideRules(false, 96, true, true, true));
        assertThat(with("guide.suggest.range", "0")).isEqualTo(new GuideRules(false, 0, true, true, true));
        assertThat(with("guide.journal.quests", "0")).isEqualTo(new GuideRules(false, 0, false, true, true));
        assertThat(with("guide.journal.bosses", "0")).isEqualTo(new GuideRules(false, 0, false, false, true));
        assertThat(with("guide.journal.places", "0")).isEqualTo(new GuideRules(false, 0, false, false, false));
    }

    @Test
    void oneSettingTurnsAllOfItOff() {
        assertThat(with("guide.enabled", "0")).isEqualTo(GuideRules.NO_HELP);
    }
}

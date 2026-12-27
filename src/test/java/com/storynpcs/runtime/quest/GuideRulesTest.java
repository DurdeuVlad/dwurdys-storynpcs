package com.storynpcs.runtime.quest;

import com.storynpcs.config.SettingsFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class GuideRulesTest {

    @TempDir Path config;
    private SettingsFile file;

    @BeforeEach
    void open() { file = new SettingsFile(config); }

    @AfterEach
    void close() { file.close(); }

    private GuideRules with(String name, Object value) {
        file.edit(name, value);
        return GuideRules.now();
    }

    @Test
    void everythingIsOnUnlessTheOwnerSaysOtherwise() {
        assertThat(GuideRules.now()).isEqualTo(new GuideRules(true, 96, true, true, true, true));
    }

    @Test
    void eachPartCanBeTurnedOffAlone() {
        assertThat(with("guide.arrows", false)).isEqualTo(new GuideRules(false, 96, true, true, true, true));
        assertThat(with("guide.suggestRangeBlocks", 0)).isEqualTo(new GuideRules(false, 0, true, true, true, true));
        assertThat(with("guide.journalQuests", false)).isEqualTo(new GuideRules(false, 0, false, true, true, true));
        assertThat(with("guide.journalBosses", false)).isEqualTo(new GuideRules(false, 0, false, false, true, true));
        assertThat(with("guide.journalPlaces", false)).isEqualTo(new GuideRules(false, 0, false, false, false, true));
        assertThat(with("guide.journalEvents", false)).isEqualTo(new GuideRules(false, 0, false, false, false, false));
    }

    @Test
    void oneSettingTurnsAllOfItOff() {
        assertThat(with("guide.enabled", false)).isEqualTo(GuideRules.NO_HELP);
    }
}

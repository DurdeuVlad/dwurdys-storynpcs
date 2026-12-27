package com.storynpcs.network;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.editor.world.WorldSection;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Text keys that are put together from a name, which a search through the code does not find. */
class WorldTextsTest {

    private static Map<String, String> english() throws IOException {
        return new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
    }

    @Test
    void everySectionOfTheHubHasItsTexts() throws IOException {
        var texts = english();
        for (WorldSection section : WorldSection.values()) {
            for (String group : List.of("about", "none", "new")) {
                assertThat(texts).containsKey("gui.storynpcs.world." + group + "." + section.key());
            }
        }
    }

    @Test
    void everyKindOfFileWithEarlierVersionsHasAName() throws IOException {
        assertThat(english()).containsKeys(WorldHistory.FOLDERS.stream()
                .map(folder -> "gui.storynpcs.world.history.kind." + folder).toArray(String[]::new));
    }
}

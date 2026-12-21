package com.storynpcs;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Every text the code asks for exists in English, so no player ever sees a raw key. */
class LanguageFileTest {

    private static final Pattern USED = Pattern.compile(
            "\"((?:gui|message|command|key|hud|toast)\\.storynpcs\\.[a-z0-9_.]*[a-z0-9_])\"");

    private static Map<String, String> english() throws IOException {
        return new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
    }

    @Test
    void everyKeyInTheCodeHasAnEnglishText() throws IOException {
        var texts = english();
        var missing = new TreeSet<String>();
        try (var files = Files.walk(Path.of("src/main/java"))) {
            files.filter(f -> f.toString().endsWith(".java")).forEach(file -> {
                try {
                    var used = USED.matcher(Files.readString(file));
                    while (used.find()) {
                        if (!texts.containsKey(used.group(1))) missing.add(used.group(1));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        assertThat(missing).isEmpty();
    }

    @Test
    void textsOnlyUsePlaceholdersTheGameUnderstands() throws IOException {
        assertThat(english()).allSatisfy((key, text) ->
                assertThat(text.replaceAll("%%|%(\\d+\\$)?s", "")).as(key).doesNotContain("%"));
    }
}

package com.storynpcs.lite;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextsTest {
    private static final String HELP = "command.storynpcs.dwurdys_storynpcs_help_storynpcs_quickstart_one";
    private static final Pattern COMMAND = Pattern.compile("§e(/storynpcs \\w+)");

    @SuppressWarnings("unchecked")
    private static Map<String, String> read(String file) throws IOException {
        return new ObjectMapper().readValue(Path.of(file).toFile(), Map.class);
    }

    private static Set<String> commands(String help) {
        return COMMAND.matcher(help).results().map(found -> found.group(1)).collect(Collectors.toCollection(TreeSet::new));
    }

    /** Lite has a help of its own, so a command that the mod gets has to be added to it. */
    @Test void helpNamesEveryCommandOfTheModThatWorksHere() throws IOException {
        Set<String> expected = commands(read("../src/main/resources/assets/storynpcs/lang/en_us.json").get(HELP));
        expected.removeAll(Set.of("/storynpcs blocks", "/storynpcs dungeon"));
        Set<String> own = commands(read("src/main/resources/lang/en_us.json").get(HELP));
        own.removeAll(Set.of("/storynpcs tool", "/storynpcs tracker", "/storynpcs skins"));
        assertEquals(expected, own);
    }

    @Test void everyTextThatTheCodeNamesExists() throws IOException {
        Map<String, String> known = read("../src/main/resources/assets/storynpcs/lang/en_us.json");
        known.putAll(read("src/main/resources/lang/en_us.json"));
        Pattern named = Pattern.compile("translatable(?:Escape)?\\(\\s*\"([\\w.]*storynpcs[\\w.]*[^.\"])\"\\s*[,)]");
        Set<String> missing = new TreeSet<>();
        try (var files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                named.matcher(Files.readString(file)).results().map(found -> found.group(1))
                        .filter(key -> !known.containsKey(key)).forEach(missing::add);
            }
        }
        assertEquals(Set.of(), missing);
    }
}

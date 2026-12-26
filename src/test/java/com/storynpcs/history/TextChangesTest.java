package com.storynpcs.history;

import com.storynpcs.history.TextChanges.Kind;
import com.storynpcs.history.TextChanges.Line;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TextChangesTest {

    private static String numbered(int lines) {
        return IntStream.rangeClosed(1, lines).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
    }

    @Test
    @DisplayName("One changed line is shown with two lines around it")
    void oneLine() {
        assertEquals(List.of(new Line(Kind.SAME, "line 4"), new Line(Kind.SAME, "line 5"),
                        new Line(Kind.GOES, "line 6"), new Line(Kind.COMES, "six"),
                        new Line(Kind.SAME, "line 7"), new Line(Kind.SAME, "line 8")),
                TextChanges.between(numbered(12), numbered(12).replace("line 6", "six")));
    }

    @Test
    @DisplayName("Changes far apart have a gap between them; an insertion moves nothing else")
    void gapAndInsertion() {
        String earlier = numbered(30).replace("line 3\n", "line 3\nnew\n").replace("line 25\n", "");
        var changes = TextChanges.between(numbered(30), earlier);
        assertEquals(List.of("new"), changes.stream().filter(line -> line.kind() == Kind.COMES).map(Line::text).toList());
        assertEquals(List.of("line 25"), changes.stream().filter(line -> line.kind() == Kind.GOES).map(Line::text).toList());
        assertEquals(1, changes.stream().filter(line -> line.kind() == Kind.GAP).count());
    }

    @Test
    void sameOrEmpty() {
        assertEquals(List.of(), TextChanges.between("a\nb", "a\nb"));
        assertEquals(List.of(new Line(Kind.COMES, "a"), new Line(Kind.COMES, "b")), TextChanges.between("", "a\nb"));
    }

    @Test
    @DisplayName("Very long texts stay quick and short")
    void longTexts() {
        var changes = assertTimeoutPreemptively(java.time.Duration.ofSeconds(5),
                () -> TextChanges.between(numbered(20_000), numbered(20_000).replace("line", "other")));
        assertEquals(TextChanges.MAX_LINES + 1, changes.size());
        assertEquals(Kind.MORE, changes.get(changes.size() - 1).kind());
    }
}

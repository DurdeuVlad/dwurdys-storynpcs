package com.storynpcs.history;

import java.util.ArrayList;
import java.util.List;

/** What differs between two texts, line by line, with a few unchanged lines around each change. */
public final class TextChanges {

    /** More than a person would read; a longer answer ends with {@link Kind#MORE}. */
    public static final int MAX_LINES = 400;
    static final int AROUND = 2;
    /** Above this many pairs of lines the changed middle is shown as one block, because comparing takes too long. */
    private static final long MAX_PAIRS = 4_000_000;

    public enum Kind {
        /** In both. */
        SAME,
        /** Only in the text in use: restoring takes it away. */
        GOES,
        /** Only in the earlier text: restoring brings it back. */
        COMES,
        /** Unchanged lines were left out here. */
        GAP,
        /** There is more, but it was left out. */
        MORE
    }

    public record Line(Kind kind, String text) {}

    private TextChanges() {}

    /** @return what restoring {@code earlier} does to {@code now}; empty when they are the same */
    public static List<Line> between(String now, String earlier) {
        return shorten(compare(now.lines().toList(), earlier.lines().toList()));
    }

    private static List<Line> compare(List<String> now, List<String> earlier) {
        int start = 0;
        while (start < now.size() && start < earlier.size() && now.get(start).equals(earlier.get(start))) start++;
        int end = 0;
        while (end < now.size() - start && end < earlier.size() - start
                && now.get(now.size() - 1 - end).equals(earlier.get(earlier.size() - 1 - end))) end++;
        List<Line> lines = new ArrayList<>();
        now.subList(0, start).forEach(text -> lines.add(new Line(Kind.SAME, text)));
        middle(now.subList(start, now.size() - end), earlier.subList(start, earlier.size() - end), lines);
        now.subList(now.size() - end, now.size()).forEach(text -> lines.add(new Line(Kind.SAME, text)));
        return lines;
    }

    /** The longest common subsequence decides which lines stayed. */
    private static void middle(List<String> now, List<String> earlier, List<Line> lines) {
        int rows = now.size();
        int columns = earlier.size();
        if ((long) rows * columns > MAX_PAIRS) {
            now.forEach(text -> lines.add(new Line(Kind.GOES, text)));
            earlier.forEach(text -> lines.add(new Line(Kind.COMES, text)));
            return;
        }
        int[][] common = new int[rows + 1][columns + 1];
        for (int i = rows - 1; i >= 0; i--) {
            for (int j = columns - 1; j >= 0; j--) {
                common[i][j] = now.get(i).equals(earlier.get(j)) ? common[i + 1][j + 1] + 1
                        : Math.max(common[i + 1][j], common[i][j + 1]);
            }
        }
        int i = 0;
        int j = 0;
        while (i < rows || j < columns) {
            if (i < rows && j < columns && now.get(i).equals(earlier.get(j))) {
                lines.add(new Line(Kind.SAME, now.get(i++)));
                j++;
            } else if (i < rows && (j == columns || common[i + 1][j] >= common[i][j + 1])) {
                lines.add(new Line(Kind.GOES, now.get(i++)));
            } else {
                lines.add(new Line(Kind.COMES, earlier.get(j++)));
            }
        }
    }

    private static List<Line> shorten(List<Line> all) {
        boolean[] shown = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).kind() == Kind.SAME) continue;
            for (int near = Math.max(0, i - AROUND); near <= Math.min(all.size() - 1, i + AROUND); near++) shown[near] = true;
        }
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            if (!shown[i]) continue;
            if (lines.size() >= MAX_LINES) {
                lines.add(new Line(Kind.MORE, ""));
                break;
            }
            if (i > 0 && !shown[i - 1] && !lines.isEmpty()) lines.add(new Line(Kind.GAP, ""));
            lines.add(all.get(i));
        }
        return lines;
    }
}

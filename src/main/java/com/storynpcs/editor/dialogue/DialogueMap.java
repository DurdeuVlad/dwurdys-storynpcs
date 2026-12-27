package com.storynpcs.editor.dialogue;

import com.storynpcs.editor.DialogueGraphLayout;
import com.storynpcs.editor.VisualEdge;
import com.storynpcs.editor.VisualNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Geometry of the map: every line is a card with its text and one row per
 * answer, and each answer has a dot at the right edge from which its arrow
 * starts. Positions are only for looking at; they are not saved.
 */
public final class DialogueMap {

    public static final int CARD_W = 150;
    public static final int TEXT_H = 38;
    public static final int ROW_H = 13;
    public static final int GAP_X = 60;
    private static final int GAP_Y = 18;
    private static final double DOT_REACH = 7;

    /** The dot of an answer, or with no answer the one that makes a new answer. */
    public record Dot(VisualNode line, VisualEdge answer) {}

    private DialogueMap() {}

    public static int rowY(int index) { return TEXT_H + index * ROW_H; }

    /** Cards grow with their answers; the last row is for a new one. */
    public static void measure(DialogueGraphLayout layout) {
        for (VisualNode line : layout.getNodes().values()) {
            line.setWidth(CARD_W);
            line.setHeight(rowY(layout.edgesFrom(line.getId()).size() + 1));
        }
    }

    /** Columns by how many answers it takes to get there, without overlaps. */
    public static void arrange(DialogueForm form) {
        DialogueGraphLayout layout = form.layout();
        measure(layout);
        Map<String, Integer> columns = columns(layout);
        Map<Integer, Double> bottoms = new HashMap<>();
        for (DialogueForm.OutlineRow row : form.outline(null)) {
            VisualNode line = layout.getNodes().get(row.lineId());
            int column = columns.getOrDefault(row.lineId(), 0);
            double y = bottoms.getOrDefault(column, 0.0);
            line.setX(column * (CARD_W + GAP_X));
            line.setY(y);
            bottoms.put(column, y + line.getHeight() + GAP_Y);
        }
    }

    private static Map<String, Integer> columns(DialogueGraphLayout layout) {
        Map<String, Integer> columns = new HashMap<>();
        if (layout.getEntryNodeId() == null) return columns;
        var queue = new java.util.ArrayDeque<String>(List.of(layout.getEntryNodeId()));
        columns.put(layout.getEntryNodeId(), 0);
        while (!queue.isEmpty()) {
            String from = queue.poll();
            for (VisualEdge answer : layout.edgesFrom(from)) {
                for (String to : answer.nextLines()) {
                    if (columns.putIfAbsent(to, columns.get(from) + 1) == null) queue.add(to);
                }
            }
        }
        return columns;
    }

    /** Puts a new line in the next column, below what is there. */
    static void placeAfter(DialogueGraphLayout layout, VisualNode from, VisualNode line) {
        measure(layout);
        double x = from.getX() + CARD_W + GAP_X;
        double y = from.getY();
        for (VisualNode other : layout.getNodes().values()) {
            if (other != line && other.getX() < x + CARD_W && x < other.getX() + other.getWidth()) {
                y = Math.max(y, other.getY() + other.getHeight() + GAP_Y);
            }
        }
        line.setX(x);
        line.setY(y);
    }

    public static double dotY(DialogueGraphLayout layout, Dot dot) {
        List<VisualEdge> answers = layout.edgesFrom(dot.line().getId());
        int row = dot.answer() == null ? answers.size() : answers.indexOf(dot.answer());
        return dot.line().getY() + rowY(row) + ROW_H / 2.0;
    }

    public static Dot dotAt(DialogueGraphLayout layout, double x, double y) {
        for (VisualNode line : layout.getNodes().values()) {
            if (Math.abs(x - line.getX() - line.getWidth()) > DOT_REACH) continue;
            for (VisualEdge answer : layout.edgesFrom(line.getId())) {
                Dot dot = new Dot(line, answer);
                if (Math.abs(y - dotY(layout, dot)) <= ROW_H / 2.0) return dot;
            }
            Dot fresh = new Dot(line, null);
            if (Math.abs(y - dotY(layout, fresh)) <= ROW_H / 2.0) return fresh;
        }
        return null;
    }

    /** The answer whose row is at this point of a card, or null for the rest of the card. */
    public static VisualEdge answerAt(DialogueGraphLayout layout, VisualNode line, double y) {
        List<VisualEdge> answers = layout.edgesFrom(line.getId());
        int row = (int) Math.floor((y - line.getY() - TEXT_H) / ROW_H);
        return row >= 0 && row < answers.size() ? answers.get(row) : null;
    }

    /** Joins a dot to a line: the answer leads there now, or a new answer does. */
    public static void connect(DialogueForm form, Dot dot, String lineId) {
        form.run(() -> {
            VisualEdge answer = dot.answer();
            if (answer == null) {
                answer = new VisualEdge(dot.line().getId(), lineId, "");
                form.layout().addEdge(answer);
            }
            form.leadTo(answer, lineId);
            measure(form.layout());
        });
    }
}

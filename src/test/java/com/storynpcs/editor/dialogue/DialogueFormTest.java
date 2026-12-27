package com.storynpcs.editor.dialogue;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.DiagnosticError;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.editor.DialogueEditorScreenModel;
import com.storynpcs.editor.VisualEdge;
import com.storynpcs.editor.VisualNode;
import com.storynpcs.editor.dialogue.DialogueForm.Page;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormTexts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DialogueFormTest {

    private static final EditorCatalog CATALOG = new EditorCatalog(
            Map.of(Source.QUEST, List.of(new EditorCatalog.Entry("storynpcs:wolves", "Wolf hunt"))), List.of());

    /** What "/storynpcs dialogue create" makes. */
    private static DialogueGraph fresh() {
        var graph = new DialogueGraph(NamespacedId.of("storynpcs:talk"), "Talk", "start");
        graph.addNode(new DialogueNode("start", "Hello, traveler!"));
        return graph;
    }

    private final DialogueForm form = form(fresh());

    private static DialogueForm form(DialogueGraph graph) {
        return new DialogueForm(new DialogueEditorScreenModel(graph, null), CATALOG);
    }

    private static FormField row(DialogueForm form, String label) {
        return form.fields(true).stream()
                .filter(f -> f.label().key() != null && f.label().key().endsWith("npc_form." + label))
                .findFirst().orElse(null);
    }

    private void press(String label) {
        FormField row = row(form, label);
        assertNotNull(row, label);
        form.run(row.run());
    }

    private void side(String label, int at) { form.run(row(form, label).sides().get(at).run()); }

    private void type(String label, String text) { assertTrue(form.set(row(form, label), text), label); }

    private DialogueNode saved(String id) { return form.model().exportGraph().getNode(id).orElseThrow(); }

    private List<VisualEdge> answers(String line) { return form.layout().edgesFrom(line); }

    @Test
    @DisplayName("A conversation can be written without ever seeing an id")
    void writeAConversation() {
        assertEquals("start", form.page().line().getId());
        press("dialog.add_answer");
        assertEquals("answer.0.text", form.takeFocus(), "the cursor waits in the new answer");
        assertNull(form.takeFocus());
        type("dialog.answer", "Need any help?");
        side("dialog.then", 0);
        assertEquals("line.1.text", form.takeFocus());
        type("dialog.text", "Yes, wolves!");

        press("dialog.add_answer");
        type("dialog.answer", "On my way.");
        side("dialog.then", 1);
        assertNotNull(form.page().answer());
        press("dialog.add_action");
        FormField quest = row(form, "seen.quest");
        assertEquals(Source.QUEST, quest.source());
        assertEquals(1, form.problems().size(), "the quest is still to be chosen");
        form.set(quest, "storynpcs:wolves");

        assertThat(form.problems()).isEmpty();
        assertThat(form.model().validate()).isEmpty();
        DialogueEdge help = saved("start").getOptions().get(0);
        DialogueEdge accept = saved(help.getTargetNodeId()).getOptions().get(0);
        assertEquals("Need any help?", help.getText());
        assertEquals("Yes, wolves!", saved(help.getTargetNodeId()).getText());
        assertEquals(List.of(DialogueAction.Type.START_QUEST, DialogueAction.Type.CLOSE_DIALOGUE),
                accept.getActions().stream().map(DialogueAction::getType).toList(), "closing comes last");
    }

    @Test
    @DisplayName("An answer gets a skill check, with a line of its own for the failure")
    void skillCheck() {
        press("dialog.add_answer");
        type("dialog.answer", "Let me in.");
        side("dialog.then", 0);
        String works = form.page().line().getId();
        type("dialog.text", "Come in.");
        VisualEdge answer = answers("start").getFirst();
        form.open(new Page(null, answer));
        type("dialog.check", "storynpcs:charm");
        assertEquals(1, form.problems().size(), "the line for the failure is still to be written");
        side("dialog.check.fail", 0);
        String fails = form.page().line().getId();
        type("dialog.text", "No.");
        assertThat(form.problems()).isEmpty();
        assertEquals("Come in.", saved(works).getText());
        var check = saved("start").getOptions().getFirst().getCheck();
        assertEquals("storynpcs:charm " + fails, check.getId() + " " + check.getFailNodeId());
        assertThat(form.outline(null)).extracting(DialogueForm.OutlineRow::lineId).containsExactly("start", works, fails);

        form.model().renameLine(form.layout().getNodes().get(fails), "refused");
        assertEquals("refused", saved("start").getOptions().getFirst().getCheck().getFailNodeId());

        var tryout = new DialogueTryout(form, form.layout().getNodes().get("start"));
        assertEquals(2, tryout.choices().size());
        tryout.choose(1);
        assertEquals("No.", tryout.line().getText());

        form.layout().removeNode("refused");
        assertEquals(1, answers("start").size(), "the answer still works");
        assertEquals("", answers("start").getFirst().getCheck().getFailNodeId());
        form.open(new Page(null, answers("start").getFirst()));
        type("dialog.check", "");
        assertNull(answers("start").getFirst().getCheck());
    }

    @Test
    @DisplayName("What Lifepath knows is one more choice, and only where Lifepath works")
    void conditionsAndGiftsOfOtherMods() {
        var skills = List.of(new EditorCatalog.Entry("lifepath:mining", "Mining"));
        var graph = fresh();
        var with = new DialogueForm(new DialogueEditorScreenModel(graph, null), new EditorCatalog(Map.of(), List.of(),
                Map.of("lifepath:skill_level", skills, "lifepath:skill_xp", skills)));
        with.run(row(with, "dialog.add_answer").run());
        with.set(row(with, "dialog.answer"), "Teach me");
        with.run(row(with, "dialog.then").sides().get(1).run());
        with.run(row(with, "seen.add").run());
        FormField type = row(with, "seen.condition");
        assertThat(type.options()).extracting(FormField.Option::value)
                .contains("QUEST_STATUS", "lifepath:skill_level")
                .doesNotContain("CUSTOM", "lifepath:species", "lifepath:skill_xp");
        with.set(type, "lifepath:skill_level");
        assertEquals("lifepath:skill_level", with.value(row(with, "seen.condition")));
        assertTrue(with.set(row(with, "outside.lifepath.skill_level.target"), "lifepath:mining"));
        assertTrue(with.set(row(with, "outside.lifepath.skill_level.value"), "20"));

        with.run(row(with, "dialog.add_action").run());
        assertThat(row(with, "dialog.does").options()).extracting(FormField.Option::value)
                .contains("GIVE_ITEM", "lifepath:skill_xp").doesNotContain("CUSTOM", "lifepath:skill_level");
        with.set(row(with, "dialog.does"), "lifepath:skill_xp");
        with.set(row(with, "outside.lifepath.skill_xp.target"), "lifepath:mining");
        with.set(row(with, "outside.lifepath.skill_xp.value"), "50");

        DialogueGraph written = with.model().exportGraph();
        DialogueEdge answer = written.getNode("start").orElseThrow().getOptions().get(0);
        DialogueCondition condition = answer.getConditions().get(0);
        assertEquals(DialogueCondition.Type.CUSTOM, condition.getType());
        assertEquals("lifepath:skill_level lifepath:mining >= 20", condition.getCustomType() + " "
                + condition.getTarget() + " " + condition.getOperator() + " " + condition.getValue());
        assertEquals("lifepath:skill_xp", answer.getActions().get(0).getCustomType());
        assertEquals("50", answer.getActions().get(0).getValue());

        var without = form(written);
        without.open(new Page(null, without.layout().edgesFrom("start").get(0)));
        FormField missing = row(without, "seen.condition");
        assertThat(missing.optionLabel("lifepath:skill_level").key()).endsWith("outside.missing");
        assertEquals(FormField.Kind.TEXT, row(without, "outside.lifepath.skill_level.target").kind(),
                "without the mod the id can still be typed");
    }

    @Test
    @DisplayName("An answer ends the conversation, leads to a line, or gets a new one")
    void whereAnAnswerLeads() {
        press("dialog.add_answer");
        FormField then = row(form, "dialog.then");
        assertEquals("end", form.value(then));
        form.set(then, "line:start");
        assertFalse(answers("start").get(0).endsConversation());
        assertEquals("line:start", form.value(then));
        form.set(then, "new");
        assertEquals(2, form.layout().getNodes().size());
        assertEquals(form.page().line().getId(), answers("start").get(0).getTargetNodeId());
        form.set(then, "end");
        assertTrue(answers("start").get(0).endsConversation());
        assertEquals("start", answers("start").get(0).getTargetNodeId());
    }

    @Test
    @DisplayName("Everything the buttons and rows do can be undone, one step each")
    void everythingCanBeUndone() {
        String before = form.model().exportJson();
        press("dialog.add_answer");
        type("dialog.answer", "H");
        type("dialog.answer", "Hi");
        side("dialog.then", 0);
        press("dialog.delete_line");
        assertEquals(1, form.layout().getNodes().size());
        for (int i = 0; i < 4; i++) assertTrue(form.undo(), "step " + i);
        assertFalse(form.undo());
        assertEquals(before, form.model().exportJson());
    }

    @Test
    @DisplayName("Opening pages is not a change")
    void lookingAroundChangesNothing() {
        press("dialog.add_answer");
        form.undo();
        form.redo();
        side("dialog.then", 1);
        press("dialog.back");
        form.undo();
        assertFalse(form.undo());
    }

    @Test
    @DisplayName("Two answers with the same text stay apart")
    void twinAnswers() {
        press("dialog.add_answer");
        press("dialog.add_answer");
        form.open(new Page(null, answers("start").get(1)));
        type("dialog.answer_text", "Second");
        assertEquals("", answers("start").get(0).getText());
        press("dialog.move_up");
        assertEquals("Second", saved("start").getOptions().get(0).getText());
        assertNull(row(form, "dialog.move_up"), "the first answer cannot go higher");
        press("dialog.delete_answer");
        assertEquals(1, answers("start").size());
        assertEquals("start", form.page().line().getId());
    }

    @Test
    @DisplayName("A problem says where it is: empty texts, a line nothing leads to, a missing choice")
    void problems() {
        press("dialog.add_answer");
        VisualNode lost = form.model().addLine(0, 0);
        assertThat(form.problems()).extracting(p -> p.field().id()).containsExactly("answer.0.text", "line.1.text");
        type("dialog.answer", "Bye");
        lost.setText("Nobody hears this");
        DialogueForm.Problem unreached = form.problems().get(0);
        assertEquals(lost, unreached.page().line());
        assertThat(unreached.text().key()).endsWith("dialog.error.unreached");
        assertThat(form.outline(null)).extracting(DialogueForm.OutlineRow::reached).containsExactly(true, false);
        form.layout().getEdges().get(0).setTargetNodeId("gone");
        form.layout().getEdges().get(0).getActions().clear();
        assertThat(form.problems()).extracting(p -> p.field().id()).contains("answer.0.next");
    }

    @Test
    @DisplayName("The list of lines follows the conversation, depth first, and survives loops")
    void outline() {
        var graph = fresh();
        graph.getNode("start").orElseThrow().addOption(new DialogueEdge("Work?", "work"));
        graph.getNode("start").orElseThrow().addOption(new DialogueEdge("Bye", "bye"));
        graph.addNode(new DialogueNode("bye", "Farewell"));
        var work = new DialogueNode("work", "Plenty.\nWolves.");
        work.addOption(new DialogueEdge("Pay?", "pay"));
        work.addOption(new DialogueEdge("Again?", "start"));
        graph.addNode(work);
        graph.addNode(new DialogueNode("pay", "Gold"));
        var rows = form(graph).outline(null);
        assertThat(rows).extracting(r -> r.depth() + " " + r.text())
                .containsExactly("0 Hello, traveler!", "1 Plenty. Wolves.", "2 Gold", "1 Farewell");
        assertThat(form(graph).outline("gold")).extracting(DialogueForm.OutlineRow::lineId).containsExactly("pay");
    }

    @Test
    @DisplayName("The name in the file can change while it is typed, but not to one that is taken")
    void renameWhileTyping() {
        press("dialog.add_answer");
        side("dialog.then", 0);
        type("dialog.name", "wo");
        type("dialog.name", "wolves");
        assertEquals("wolves", form.page().line().getId());
        assertFalse(form.set(row(form, "dialog.name"), "start"));
        assertFalse(form.set(row(form, "dialog.name"), " "));
        assertEquals("wolves", form.page().line().getId());
        assertEquals(" ", form.value(row(form, "dialog.name")));
        type("dialog.name", "wolves");
        form.undo();
        assertEquals("line_2", form.page().line().getId(), "typing a name is one step");
    }

    /** One line whose answer does every kind of thing, and depends on every kind of condition. */
    private static DialogueGraph everything() {
        var graph = fresh();
        var start = graph.getNode("start").orElseThrow();
        start.setSpeaker("Mara");
        var all = new DialogueEdge("All", "second");
        for (var type : DialogueAction.Type.values()) {
            if (type == DialogueAction.Type.CLOSE_DIALOGUE) continue;
            String value = type == DialogueAction.Type.GIVE_ITEM || type == DialogueAction.Type.ADJUST_FACTION ? "3"
                    : type == DialogueAction.Type.SHOW_LOOK ? "rebuilt" : "";
            var action = new DialogueAction(type, type == DialogueAction.Type.OPEN_ROLE ? "trader" : "a:b", value);
            if (type == DialogueAction.Type.CUSTOM) {
                action.setCustomType("lifepath:skill_xp");
                action.setValue("50");
            }
            all.getActions().add(action);
        }
        all.getConditions().addAll(conditions());
        all.setOnceOnly(true);
        all.setCheck(new com.storynpcs.domain.check.DialogueCheck(com.storynpcs.domain.common.NamespacedId.of("a:b"), 12, "second"));
        start.addOption(all);
        start.addOption(new DialogueEdge("Leave", "second"));
        graph.addNode(new DialogueNode("second", "Second"));
        graph.setAvailability(conditions());
        return graph;
    }

    private static List<DialogueCondition> conditions() {
        return java.util.Arrays.stream(DialogueCondition.Type.values()).map(type -> type == DialogueCondition.Type.CUSTOM
                ? DialogueCondition.outside("lifepath:skill_level", "a:b", ">=", "20") : new DialogueCondition(type, switch (type) {
                    case TIME_OF_DAY -> "NIGHT";
                    case PLAYER_LEVEL -> "LEVEL";
                    case DATE -> "12-20..01-06";
                    default -> "a:b";
                }, "==", switch (type) {
                    case QUEST_STATUS -> "COMPLETED";
                    case FACTION_STANDING -> "HOSTILE";
                    case DIALOGUE_SEEN -> "false";
                    case WORLD_EVENT -> "OCCUPIED";
                    case TIME_OF_DAY, HAS_PERMISSION, DATE -> "";
                    default -> "3";
                })).collect(Collectors.toCollection(java.util.ArrayList::new));
    }

    private static List<Page> pages(DialogueForm form) {
        var pages = new java.util.ArrayList<Page>(List.of(Page.SETTINGS));
        form.layout().getNodes().values().forEach(line -> pages.add(new Page(line, null)));
        form.layout().getEdges().forEach(answer ->
                pages.add(new Page(form.layout().getNodes().get(answer.getSourceNodeId()), answer)));
        return pages;
    }

    @Test
    @DisplayName("Showing a value and writing it back changes nothing in the conversation")
    void writingWhatIsShownChangesNothing() {
        var full = form(everything());
        String before = full.model().exportJson();
        assertThat(full.problems()).isEmpty();
        for (Page page : pages(full)) {
            var ids = new HashSet<String>();
            for (FormField field : full.fields(page, true)) {
                assertTrue(ids.add(field.id()), "two rows are called " + field.id());
                if (!field.holdsValue() || field.id().endsWith(".type")) continue;
                assertTrue(full.set(field, full.value(field)), field.id() + " refuses its own value");
            }
        }
        assertEquals(before, full.model().exportJson());
        assertFalse(full.model().canUndo());
    }

    @Test
    @DisplayName("Every row, choice and tooltip of a conversation has an English text that fits")
    void everyTextExists() throws IOException {
        Map<String, String> english = new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
        var texts = new FormTexts(english);
        Map<String, List<EditorCatalog.Entry>> everyMod = com.storynpcs.integration.OutsideMod.allKinds()
                .collect(Collectors.toMap(com.storynpcs.integration.OutsideKind::id, kind -> List.of()));
        for (var full : List.of(form(fresh()), form(everything()), new DialogueForm(
                new DialogueEditorScreenModel(everything(), null), new EditorCatalog(Map.of(), List.of(), everyMod)))) {
            for (Page page : pages(full)) {
                boolean narrow = page.line() != null && page.answer() == null;
                for (FormField field : full.fields(page, false)) texts.check(field, narrow ? 56 : 96);
                for (FormField field : full.fields(page, true)) texts.check(field, 96);
            }
        }
        assertThat(texts.missing()).isEmpty();
        assertThat(texts.tooWide()).as("texts that would be cut off in the editor").isEmpty();
    }

    @Test
    @DisplayName("Trying it out follows the answers, offers a once-only answer once, and ends")
    void tryout() {
        var full = form(everything());
        full.layout().getEdges().get(0).setTargetNodeId("start");
        assertThat(full.layout().getEdges().get(0).endsConversation()).as("goes on with another one").isTrue();
        full.layout().getEdges().get(0).getActions()
                .removeIf(action -> action.getType() == DialogueAction.Type.OPEN_DIALOGUE);
        var tryout = new DialogueTryout(full, full.page().line());
        assertEquals(3, tryout.choices().size(), "one of them works or fails");
        assertNotNull(tryout.note(tryout.choices().get(0)));
        assertNotNull(tryout.note(tryout.choices().get(1)));
        assertNull(tryout.note(tryout.choices().get(2)));
        tryout.choose(0);
        assertEquals("start", tryout.line().getId());
        assertEquals(1, tryout.choices().size());
        tryout.choose(0);
        assertEquals("second", tryout.line().getId());
        assertThat(tryout.choices()).isEmpty();

        press("dialog.add_answer");
        var ending = new DialogueTryout(form, form.page().line());
        ending.choose(0);
        assertNull(ending.line());
    }

    @Test
    @DisplayName("Cards on the map do not overlap, and pulling a dot joins lines")
    void map() {
        var full = form(everything());
        DialogueMap.arrange(full);
        VisualNode start = full.layout().getNodes().get("start");
        VisualNode second = full.layout().getNodes().get("second");
        assertThat(second.getX()).isGreaterThan(start.getX() + start.getWidth());

        double edgeX = start.getX() + start.getWidth();
        var leave = answers(full, "start").get(1);
        var dot = new DialogueMap.Dot(start, leave);
        assertEquals(dot, DialogueMap.dotAt(full.layout(), edgeX, DialogueMap.dotY(full.layout(), dot)));
        assertEquals(leave, DialogueMap.answerAt(full.layout(), start, DialogueMap.dotY(full.layout(), dot)));
        assertNull(DialogueMap.answerAt(full.layout(), start, start.getY() + 3));
        DialogueMap.connect(full, dot, "start");
        assertEquals("start", leave.getTargetNodeId());

        var fresh = DialogueMap.dotAt(full.layout(), second.getX() + second.getWidth(), second.getY()
                + second.getHeight() - 3);
        assertNull(fresh.answer());
        DialogueMap.connect(full, fresh, "start");
        assertEquals("start", answers(full, "second").get(0).getTargetNodeId());
        assertTrue(full.undo());
        assertThat(answers(full, "second")).isEmpty();

        DialogueForm.Page answer = new Page(null, answers(full, "start").get(0));
        full.open(answer);
        full.removeSelected();
        assertEquals(1, answers(full, "start").size());
    }

    private static List<VisualEdge> answers(DialogueForm form, String line) { return form.layout().edgesFrom(line); }

    @Test
    @DisplayName("New lines on the map are placed below what is already in their column")
    void newLinesDoNotCoverOthers() {
        DialogueMap.arrange(form);
        press("dialog.add_answer");
        side("dialog.then", 0);
        VisualNode first = form.page().line();
        form.openLine("start");
        press("dialog.add_answer");
        form.set(form.fields(true).stream().filter(f -> f.id().equals("answer.1.next")).findFirst().orElseThrow(), "new");
        VisualNode second = form.page().line();
        assertEquals(first.getX(), second.getX());
        assertThat(second.getY()).isGreaterThanOrEqualTo(first.getY() + first.getHeight());
    }

    @Test
    @DisplayName("An answer that closes the conversation is no loop")
    void closingIsNoLoop() {
        press("dialog.add_answer");
        type("dialog.answer", "Bye");
        assertThat(form.model().validate()).extracting(DiagnosticError::code).isEmpty();
    }

    @Test
    @DisplayName("Copying a conversation and pasting it replaces the other one, undoable")
    void copyAndPaste() {
        String copied = form(everything()).model().exportJson();
        assertFalse(form.paste("hello"));
        assertTrue(form.paste(copied));
        assertEquals(2, form.layout().getNodes().size());
        assertEquals("start", form.page().line().getId());
        assertTrue(form.undo());
        assertEquals(1, form.layout().getNodes().size());
    }
}

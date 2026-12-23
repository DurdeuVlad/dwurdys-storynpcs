package com.storynpcs.editor;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DialogueGraphLayoutTest {

    @Test
    @DisplayName("DialogueGraphLayout converts from DialogueGraph with automatic layout and entry detection")
    void testFromDialogueGraph() {
        DialogueGraph graph = new DialogueGraph(NamespacedId.of("test:talk"), "Test Talk", "hub");
        DialogueNode hub = new DialogueNode("hub", "Welcome to the village!");
        hub.addOption(new DialogueEdge("Who are you?", "about"));
        hub.addOption(new DialogueEdge("Goodbye.", "bye"));

        DialogueNode about = new DialogueNode("about", "I am the village elder.");
        about.addOption(new DialogueEdge("Tell me more.", "hub"));

        DialogueNode bye = new DialogueNode("bye", "Safe travels!");

        graph.addNode(hub);
        graph.addNode(about);
        graph.addNode(bye);

        DialogueGraphLayout layout = DialogueGraphLayout.fromDialogueGraph(graph);

        assertEquals("hub", layout.getEntryNodeId());
        assertEquals(3, layout.getNodes().size());
        assertEquals(3, layout.getEdges().size());

        VisualNode hubNode = layout.getNodes().get("hub");
        assertNotNull(hubNode);
        assertTrue(hubNode.isEntryNode());

        VisualNode aboutNode = layout.getNodes().get("about");
        assertNotNull(aboutNode);
        assertFalse(aboutNode.isEntryNode());
    }

    @Test
    @DisplayName("DialogueGraphLayout detects intentional narrative cycles")
    void testCycleDetection() {
        DialogueGraph graph = new DialogueGraph(NamespacedId.of("test:loop"), "Loop Talk", "start");
        DialogueNode start = new DialogueNode("start", "Start");
        start.addOption(new DialogueEdge("Go to B", "node_b"));

        DialogueNode nodeB = new DialogueNode("node_b", "Node B");
        nodeB.addOption(new DialogueEdge("Loop back to Start", "start"));

        graph.addNode(start);
        graph.addNode(nodeB);

        DialogueGraphLayout layout = DialogueGraphLayout.fromDialogueGraph(graph);

        assertTrue(layout.hasCycles(), "Graph must detect the cycle between start and node_b");

        boolean foundCyclicEdge = layout.getEdges().stream().anyMatch(VisualEdge::isCyclic);
        assertTrue(foundCyclicEdge, "At least one edge must be marked cyclic");
    }

    @Test
    @DisplayName("Round-trip conversion to DialogueGraph preserves nodes and connections")
    void testRoundTripConversion() {
        DialogueGraphLayout layout = new DialogueGraphLayout();
        layout.setEntryNodeId("root");

        VisualNode root = new VisualNode("root", "Root text", 0, 0);
        VisualNode child = new VisualNode("child", "Child text", 200, 100);
        layout.addNode(root);
        layout.addNode(child);

        layout.addEdge(new VisualEdge("root", "child", "Go child"));

        DialogueGraph graph = layout.toDialogueGraph(NamespacedId.of("test:roundtrip"), "Roundtrip");

        assertEquals("root", graph.getEntryNodeId());
        assertEquals(2, graph.getNodes().size());
        assertTrue(graph.getNode("root").isPresent());
        assertTrue(graph.getNode("child").isPresent());

        DialogueNode convertedRoot = graph.getNode("root").get();
        assertEquals(1, convertedRoot.getOptions().size());
        assertEquals("child", convertedRoot.getOptions().get(0).getTargetNodeId());
        assertEquals("Go child", convertedRoot.getOptions().get(0).getText());
    }

    @Test
    @DisplayName("Round-trip preserves per-node speaker and sound fields")
    void testSpeakerAndSoundRoundTrip() {
        DialogueGraphLayout layout = new DialogueGraphLayout();
        layout.setEntryNodeId("root");

        VisualNode root = new VisualNode("root", "Root text", 0, 0);
        root.setSpeaker("Innkeeper Mara");
        root.setSound("minecraft:entity.villager.ambient");
        VisualNode child = new VisualNode("child", "Child text", 200, 100);
        // child deliberately leaves speaker/sound at defaults
        layout.addNode(root);
        layout.addNode(child);
        layout.addEdge(new VisualEdge("root", "child", "Go child"));

        DialogueGraph graph = layout.toDialogueGraph(NamespacedId.of("test:speaker_rt"), "RT");
        DialogueNode convertedRoot = graph.getNode("root").orElseThrow();
        assertEquals("Innkeeper Mara", convertedRoot.getSpeaker());
        assertEquals("minecraft:entity.villager.ambient", convertedRoot.getSound());
        assertEquals("", graph.getNode("child").orElseThrow().getSpeaker(), "unset speaker stays blank");

        // and back: a graph -> layout -> graph round-trip must not drop them either
        DialogueGraphLayout relayout = DialogueGraphLayout.fromDialogueGraph(graph);
        DialogueGraph reexported = relayout.toDialogueGraph(NamespacedId.of("test:speaker_rt"), "RT");
        assertEquals("Innkeeper Mara", reexported.getNode("root").orElseThrow().getSpeaker());
        assertEquals("minecraft:entity.villager.ambient", reexported.getNode("root").orElseThrow().getSound());
    }

    @Test
    @DisplayName("titleKey/availability/textKey survive a graph -> layout -> graph round-trip")
    void testLocalizationAndAvailabilityRoundTrip() {
        DialogueGraph graph = new DialogueGraph(NamespacedId.of("test:keys"), "Keyed", "start");
        graph.setTitleKey("storynpcs:dialogue/keys_title");
        graph.getAvailability().add(new com.storynpcs.domain.dialogue.DialogueCondition(
                com.storynpcs.domain.dialogue.DialogueCondition.Type.FACTION_STANDING,
                "storynpcs:knights", "==", "FRIENDLY"));
        DialogueNode start = new DialogueNode("start", "Hello");
        start.setTextKey("storynpcs:dialogue/start");
        DialogueEdge edge = new DialogueEdge("Bye", "end");
        edge.setTextKey("storynpcs:dialogue/bye");
        start.addOption(edge);
        graph.addNode(start);
        graph.addNode(new DialogueNode("end", "Bye."));

        DialogueGraphLayout layout = DialogueGraphLayout.fromDialogueGraph(graph);
        DialogueGraph reexported = layout.toDialogueGraph(NamespacedId.of("test:keys"), "Keyed");

        assertEquals("storynpcs:dialogue/keys_title", reexported.getTitleKey());
        assertEquals(1, reexported.getAvailability().size());
        assertEquals("storynpcs:knights", reexported.getAvailability().get(0).getTarget());
        assertEquals("storynpcs:dialogue/start", reexported.getNode("start").orElseThrow().getTextKey());
        assertEquals("storynpcs:dialogue/bye",
                reexported.getNode("start").orElseThrow().getOptions().get(0).getTextKey());
    }

    @Test
    @DisplayName("deepCopy copies mutable lists - mutating the copy leaves the source untouched")
    void testDeepCopyIsolation() {
        DialogueGraphLayout layout = new DialogueGraphLayout();
        VisualNode a = new VisualNode("a", "A", 0, 0);
        VisualNode b = new VisualNode("b", "B", 200, 0);
        layout.addNode(a);
        layout.addNode(b);
        VisualEdge edge = new VisualEdge("a", "b", "go");
        edge.setOnceOnly(true);
        edge.getConditions().add(new com.storynpcs.domain.dialogue.DialogueCondition(
                com.storynpcs.domain.dialogue.DialogueCondition.Type.QUEST_STATUS,
                "storynpcs:q", "==", "DONE"));
        edge.getActions().add(new com.storynpcs.domain.dialogue.DialogueAction(
                com.storynpcs.domain.dialogue.DialogueAction.Type.START_QUEST, "storynpcs:q", ""));
        layout.addEdge(edge);
        layout.setTitleKey("key");

        DialogueGraphLayout copy = layout.deepCopy();
        assertNotSame(layout, copy);
        // Mutate the copy at every level — source must not change
        copy.getNodes().get("a").setText("MUTATED");
        copy.getEdges().get(0).getConditions().get(0).setTarget("mutated:q");
        copy.getEdges().get(0).getActions().clear();
        copy.getEdges().get(0).setText("mutated");
        copy.setTitleKey("mutated");

        assertEquals("A", layout.getNodes().get("a").getText());
        assertEquals("storynpcs:q", layout.getEdges().get(0).getConditions().get(0).getTarget());
        assertEquals(1, layout.getEdges().get(0).getActions().size());
        assertEquals("go", layout.getEdges().get(0).getText());
        assertEquals("key", layout.getTitleKey());

        // And the copy itself round-trips through the domain graph
        DialogueGraph reexported = copy.toDialogueGraph(NamespacedId.of("test:copy"), "Copy");
        assertTrue(reexported.getNode("a").orElseThrow().getOptions().get(0).isOnceOnly());
    }

    @Test
    @DisplayName("Canvas coordinate transformations with pan and zoom")
    void testCoordinateTransformations() {
        double panX = 100;
        double panY = 50;
        double zoom = 2.0;

        double screenX = 300;
        double screenY = 150;

        double canvasX = DialogueGraphLayout.screenToCanvasX(screenX, panX, zoom);
        double canvasY = DialogueGraphLayout.screenToCanvasY(screenY, panY, zoom);

        assertEquals(100.0, canvasX, 0.001); // (300 - 100) / 2 = 100
        assertEquals(50.0, canvasY, 0.001);  // (150 - 50) / 2 = 50

        double backScreenX = DialogueGraphLayout.canvasToScreenX(canvasX, panX, zoom);
        double backScreenY = DialogueGraphLayout.canvasToScreenY(canvasY, panY, zoom);

        assertEquals(screenX, backScreenX, 0.001);
        assertEquals(screenY, backScreenY, 0.001);
    }

    @Test
    @DisplayName("GraphEditorState handles node selection, dragging, and zooming")
    void testEditorStateInteractions() {
        DialogueGraphLayout layout = new DialogueGraphLayout();
        VisualNode nodeA = new VisualNode("A", "Node A", 10, 10);
        VisualNode nodeB = new VisualNode("B", "Node B", 300, 10);
        layout.addNode(nodeA);
        layout.addNode(nodeB);

        GraphEditorState state = new GraphEditorState(layout);

        // Node hit test at screen point
        VisualNode hit = state.findNodeAtScreen(50, 40);
        assertNotNull(hit);
        assertEquals("A", hit.getId());

        // Node dragging
        state.startDragNode("A", 50, 40);
        assertTrue(state.isDragging());
        state.dragNode(150, 90); // drag +100x, +50y
        state.endDrag();
        assertFalse(state.isDragging());

        assertEquals(110.0, nodeA.getX(), 0.001); // 10 + 100
        assertEquals(60.0, nodeA.getY(), 0.001);  // 10 + 50

        // Zooming keeps the point under the mouse where it is
        double canvasX = DialogueGraphLayout.screenToCanvasX(200, state.getPanX(), state.getZoom());
        state.zoomAt(2, 200, 120);
        assertEquals(2.0, state.getZoom(), 0.001);
        assertEquals(canvasX, DialogueGraphLayout.screenToCanvasX(200, state.getPanX(), state.getZoom()), 0.001);

        // Fitting shows every node, without zooming in further than their real size
        state.fit(0, 20, 230, 100);
        for (VisualNode node : layout.getNodes().values()) {
            double left = DialogueGraphLayout.canvasToScreenX(node.getX(), state.getPanX(), state.getZoom());
            double top = DialogueGraphLayout.canvasToScreenY(node.getY(), state.getPanY(), state.getZoom());
            assertTrue(left >= -0.001 && left + node.getWidth() * state.getZoom() <= 230.001);
            assertTrue(top >= 19.999 && top + node.getHeight() * state.getZoom() <= 120.001);
        }
        state.fit(0, 0, 5000, 5000);
        assertEquals(1.0, state.getZoom(), 0.001);
    }
}

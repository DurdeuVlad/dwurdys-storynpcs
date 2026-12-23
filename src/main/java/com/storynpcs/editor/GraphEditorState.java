package com.storynpcs.editor;

/** What is selected in the conversation editor, and which part of the map is in view. */
public class GraphEditorState {

    private DialogueGraphLayout layout;
    private double panX = 0;
    private double panY = 0;
    private double zoom = 1.0;

    private String selectedNodeId;
    private VisualEdge selectedEdge;

    private String draggingNodeId;
    private double dragStartMouseX;
    private double dragStartMouseY;
    private double dragStartNodeX;
    private double dragStartNodeY;

    public GraphEditorState(DialogueGraphLayout layout) {
        this.layout = layout != null ? layout : new DialogueGraphLayout();
    }

    public DialogueGraphLayout getLayout() { return layout; }

    /**
     * Replaces the whole layout (undo restore / import): the old reference is
     * dropped and every transient interaction state is cleared so no stale
     * node/edge handles survive the swap.
     */
    public void replaceLayout(DialogueGraphLayout newLayout) {
        this.layout = newLayout != null ? newLayout : new DialogueGraphLayout();
        this.selectedNodeId = null;
        this.selectedEdge = null;
        this.draggingNodeId = null;
        this.selectedEdgeIndex = -1;
    }

    /** Index (into {@code layout.getEdges()}) of the selected edge — stable across snapshots. */
    private int selectedEdgeIndex = -1;
    public int getSelectedEdgeIndex() { return selectedEdgeIndex; }

    public double getPanX() { return panX; }
    public double getPanY() { return panY; }
    public double getZoom() { return zoom; }

    public void pan(double dx, double dy) {
        this.panX += dx;
        this.panY += dy;
    }

    public void setZoom(double newZoom) {
        this.zoom = Math.max(0.25, Math.min(3.0, newZoom));
    }

    /** Zooms so that the point under the mouse stays where it is. */
    public void zoomAt(double factor, double screenX, double screenY) {
        double canvasX = DialogueGraphLayout.screenToCanvasX(screenX, panX, zoom);
        double canvasY = DialogueGraphLayout.screenToCanvasY(screenY, panY, zoom);
        setZoom(zoom * factor);
        panX = screenX - canvasX * zoom;
        panY = screenY - canvasY * zoom;
    }

    /** Zooms out far enough, but never in, to show every line inside the given area. */
    public void fit(double left, double top, double width, double height) {
        if (layout.getNodes().isEmpty()) return;
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (VisualNode node : layout.getNodes().values()) {
            minX = Math.min(minX, node.getX());
            minY = Math.min(minY, node.getY());
            maxX = Math.max(maxX, node.getX() + node.getWidth());
            maxY = Math.max(maxY, node.getY() + node.getHeight());
        }
        setZoom(Math.min(1, Math.min(width / (maxX - minX), height / (maxY - minY))));
        panX = left + (width - (maxX - minX) * zoom) / 2 - minX * zoom;
        panY = top + (height - (maxY - minY) * zoom) / 2 - minY * zoom;
    }

    public String getSelectedNodeId() { return selectedNodeId; }
    public void setSelectedNodeId(String selectedNodeId) {
        this.selectedNodeId = selectedNodeId;
        this.selectedEdge = null;
        this.selectedEdgeIndex = -1;
    }

    public VisualEdge getSelectedEdge() { return selectedEdge; }
    public void setSelectedEdge(VisualEdge selectedEdge) {
        this.selectedEdge = selectedEdge;
        this.selectedNodeId = null;
        this.selectedEdgeIndex = selectedEdge == null ? -1 : layout.getEdges().indexOf(selectedEdge);
    }

    /** Selects an edge by its index in the layout list (undo/restore seam). */
    public void selectEdgeIndex(int index) {
        if (index >= 0 && index < layout.getEdges().size()) {
            setSelectedEdge(layout.getEdges().get(index));
        }
    }

    public VisualNode findNodeAtScreen(double screenX, double screenY) {
        double canvasX = DialogueGraphLayout.screenToCanvasX(screenX, panX, zoom);
        double canvasY = DialogueGraphLayout.screenToCanvasY(screenY, panY, zoom);

        for (VisualNode node : layout.getNodes().values()) {
            if (node.contains(canvasX, canvasY)) {
                return node;
            }
        }
        return null;
    }

    public void startDragNode(String nodeId, double screenX, double screenY) {
        VisualNode node = layout.getNodes().get(nodeId);
        if (node != null) {
            this.draggingNodeId = nodeId;
            this.dragStartMouseX = screenX;
            this.dragStartMouseY = screenY;
            this.dragStartNodeX = node.getX();
            this.dragStartNodeY = node.getY();
        }
    }

    public void dragNode(double screenX, double screenY) {
        if (draggingNodeId != null) {
            VisualNode node = layout.getNodes().get(draggingNodeId);
            if (node != null) {
                double deltaX = (screenX - dragStartMouseX) / zoom;
                double deltaY = (screenY - dragStartMouseY) / zoom;
                node.setX(dragStartNodeX + deltaX);
                node.setY(dragStartNodeY + deltaY);
            }
        }
    }

    public void endDrag() {
        this.draggingNodeId = null;
    }

    public boolean isDragging() {
        return draggingNodeId != null;
    }
}

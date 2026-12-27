package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.editor.DialogueEditorScreenModel;
import com.storynpcs.editor.DialogueGraphLayout;
import com.storynpcs.editor.GraphEditorState;
import com.storynpcs.editor.VisualEdge;
import com.storynpcs.editor.VisualNode;
import com.storynpcs.editor.dialogue.DialogueForm;
import com.storynpcs.editor.dialogue.DialogueMap;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * The conversation as a map: a card per line, an arrow per answer. It is for
 * seeing how the talk hangs together and for joining lines; writing happens in
 * {@link DialogueEditorScreen}, one double click away.
 */
final class DialogueMapScreen extends Screen implements ChildScreen {

    private static final int CANVAS_BG = 0xFF0F1115;
    private static final int GRID_LINE = 0x0CFFFFFF;
    private static final int CARD_BG = 0xFF1A1D24;
    private static final int CARD_CHOSEN = 0xFF243242;
    private static final int ARROW = 0xFF64748B;
    /** Where an answer leads when its skill check fails. */
    private static final int ARROW_FAIL = 0xFF8B4A4A;
    private static final int BAR_H = 20;
    private static final int GRID = 40;
    private static final int DOUBLE_CLICK_MS = 300;
    private static final int MARGIN = 12;

    private final DialogueEditorScreen editor;
    private final DialogueForm form;
    private final DialogueEditorScreenModel model;
    private final GraphEditorState view;
    private boolean placed;
    private boolean panning;
    private boolean moved;
    private DialogueMap.Dot pulling;
    private String lastClicked;
    private long lastClickMs;

    DialogueMapScreen(DialogueEditorScreen editor, DialogueForm form) {
        super(Component.literal(form.model().getTitle()));
        this.editor = editor;
        this.form = form;
        this.model = form.model();
        this.view = model.getEditorState();
    }

    private DialogueGraphLayout layout() { return model.getLayout(); }

    @Override
    public Screen parent() { return editor; }

    // ---- layout ----

    @Override
    protected void init() {
        int right = width - UiTheme.PAD_S;
        right = addBarButton("gui.storynpcs.npc_form.dialog.map_done", right, this::onClose);
        right = addBarButton("gui.storynpcs.npc_form.dialog.map_tidy", right, this::tidy);
        addBarButton("gui.storynpcs.npc_form.dialog.map_add", right, this::addLine);
        if (!placed) tidy();
        placed = true;
    }

    private int addBarButton(String key, int right, Runnable press) {
        Component label = Component.translatable(key);
        int buttonW = this.font.width(label) + 2 * UiTheme.PAD_M;
        addRenderableWidget(FlatButton.of(label, right - buttonW, (BAR_H - UiTheme.BUTTON_H) / 2, buttonW, press));
        return right - buttonW - UiTheme.PAD_S;
    }

    private void tidy() {
        DialogueMap.arrange(form);
        view.fit(MARGIN, BAR_H + MARGIN, width - 2 * MARGIN, height - 2 * BAR_H - 2 * MARGIN);
    }

    private void addLine() {
        VisualNode line = model.addLine(canvasX(width / 2.0) - DialogueMap.CARD_W / 2.0, canvasY(height / 2.0));
        view.setSelectedNodeId(line.getId());
        DialogueMap.measure(layout());
    }

    private double canvasX(double x) { return DialogueGraphLayout.screenToCanvasX(x, view.getPanX(), view.getZoom()); }

    private double canvasY(double y) { return DialogueGraphLayout.screenToCanvasY(y, view.getPanY(), view.getZoom()); }

    // ---- input ----

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (super.mouseClicked(event, doubleClick)) return true;
        if (mouseY < BAR_H) return false;
        DialogueMap.Dot dot = button == 0 ? DialogueMap.dotAt(layout(), canvasX(mouseX), canvasY(mouseY)) : null;
        if (dot != null) {
            pulling = dot;
            return true;
        }
        VisualNode line = button == 0 ? view.findNodeAtScreen(mouseX, mouseY) : null;
        if (line == null) {
            panning = true;
            if (button == 0) view.setSelectedNodeId(null);
            return true;
        }
        long now = System.currentTimeMillis();
        VisualEdge answer = DialogueMap.answerAt(layout(), line, canvasY(mouseY));
        if (line.getId().equals(lastClicked) && now - lastClickMs < DOUBLE_CLICK_MS) {
            form.write(new DialogueForm.Page(line, answer));
            onClose();
            return true;
        }
        lastClicked = line.getId();
        lastClickMs = now;
        form.open(new DialogueForm.Page(line, answer));
        view.startDragNode(line.getId(), mouseX, mouseY);
        moved = false;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (view.isDragging()) {
            if (!moved) model.rememberPositions();
            moved = true;
            view.dragNode(mouseX, mouseY);
        } else if (panning) view.pan(dragX, dragY);
        else if (pulling == null) return super.mouseDragged(event, dragX, dragY);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        double mouseX = event.x();
        double mouseY = event.y();
        view.endDrag();
        panning = false;
        if (pulling != null) {
            drop(mouseX, mouseY);
            pulling = null;
            return true;
        }
        return super.mouseReleased(event);
    }

    /** On a card the answer leads there; on the empty map it leads to a new line. */
    private void drop(double mouseX, double mouseY) {
        double x = canvasX(mouseX);
        double y = canvasY(mouseY);
        VisualNode line = view.findNodeAtScreen(mouseX, mouseY);
        DialogueMap.Dot from = pulling;
        if (line == from.line() || mouseY < BAR_H) return;
        if (line != null) {
            DialogueMap.connect(form, from, line.getId());
            view.setSelectedNodeId(line.getId());
            return;
        }
        // Only a real pull makes a line; a click beside the card that touched its dot does not.
        if (Math.hypot(x - right(from.line()), y - DialogueMap.dotY(layout(), from)) < DialogueMap.GAP_X / 3.0) return;
        form.run(() -> {
            VisualNode added = model.addLine(x, y - DialogueMap.TEXT_H / 2.0);
            DialogueMap.connect(form, from, added.getId());
            view.setSelectedNodeId(added.getId());
        });
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        view.zoomAt(scrollY > 0 ? 1.15 : 1 / 1.15, mouseX, mouseY);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (event.hasControlDownWithQuirk() && (keyCode == GLFW.GLFW_KEY_Z || keyCode == GLFW.GLFW_KEY_Y)) {
            if (keyCode == GLFW.GLFW_KEY_Y || event.hasShiftDown()) form.redo();
            else form.undo();
            DialogueMap.measure(layout());
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_DELETE || keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            form.removeSelected();
            DialogueMap.measure(layout());
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() { minecraft.setScreen(editor); }

    @Override
    public boolean isPauseScreen() { return false; }

    // ---- drawing ----

    /** The canvas is the background, so the widgets that are drawn after it stay sharp. */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, CANVAS_BG);
        drawGrid(graphics);
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) view.getPanX(), (float) view.getPanY());
        graphics.pose().scale((float) view.getZoom(), (float) view.getZoom());
        for (VisualEdge answer : layout().getEdges()) drawArrow(graphics, answer);
        for (VisualNode line : layout().getNodes().values()) drawCard(graphics, line);
        if (pulling != null) {
            drawPath(graphics, right(pulling.line()), (int) DialogueMap.dotY(layout(), pulling),
                    (int) canvasX(mouseX), (int) canvasY(mouseY), UiTheme.ACCENT);
        }
        graphics.pose().popMatrix();
        drawBars(graphics);
    }

    private void drawBars(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, width, BAR_H, UiTheme.SURFACE_HEADER);
        graphics.fill(0, BAR_H - 1, width, BAR_H, UiTheme.BORDER);
        int room = children().stream().filter(FlatButton.class::isInstance).mapToInt(b -> ((FlatButton) b).getX())
                .min().orElse(width) - 2 * UiTheme.PAD_M;
        graphics.text(this.font, this.font.plainSubstrByWidth(model.getTitle(), room), UiTheme.PAD_M,
                (BAR_H - 8) / 2, UiTheme.TEXT);
        graphics.fill(0, height - BAR_H, width, height, UiTheme.SURFACE_HEADER);
        graphics.text(this.font, Component.translatable("gui.storynpcs.npc_form.dialog.map_help"),
                UiTheme.PAD_M, height - BAR_H + (BAR_H - 8) / 2, UiTheme.TEXT_MUTED);
    }

    private void drawGrid(GuiGraphicsExtractor graphics) {
        double step = GRID * view.getZoom();
        if (step < GRID / 4.0) return;
        for (double x = view.getPanX() % step; x < width; x += step) {
            graphics.fill((int) x, 0, (int) x + 1, height, GRID_LINE);
        }
        for (double y = view.getPanY() % step; y < height; y += step) {
            graphics.fill(0, (int) y, width, (int) y + 1, GRID_LINE);
        }
    }

    private static int right(VisualNode line) { return (int) (line.getX() + line.getWidth()); }

    private void drawCard(GuiGraphicsExtractor graphics, VisualNode line) {
        int x = (int) line.getX();
        int y = (int) line.getY();
        int w = (int) line.getWidth();
        int h = (int) line.getHeight();
        boolean chosen = line.getId().equals(view.getSelectedNodeId());
        graphics.fill(x, y, x + w, y + h, chosen ? CARD_CHOSEN : CARD_BG);
        graphics.outline(x, y, w, h, chosen ? UiTheme.ACCENT : line.isEntryNode() ? UiTheme.SUCCESS
                : UiTheme.CONTROL_BORDER);
        drawText(graphics, line, x + 5, y + 5, w - 10);

        List<VisualEdge> answers = layout().edgesFrom(line.getId());
        for (int i = 0; i <= answers.size(); i++) {
            int rowY = y + DialogueMap.rowY(i);
            VisualEdge answer = i < answers.size() ? answers.get(i) : null;
            boolean answerChosen = answer != null && answer == view.getSelectedEdge();
            if (answerChosen) graphics.fill(x + 1, rowY, x + w - 1, rowY + DialogueMap.ROW_H, CARD_CHOSEN);
            graphics.fill(x + 1, rowY, x + w - 1, rowY + 1, UiTheme.BORDER);
            Component text = answer == null ? Component.translatable("gui.storynpcs.npc_form.dialog.map_answer")
                    : answer.getText().isBlank() ? Component.translatable("gui.storynpcs.npc_form.dialog.empty")
                    : Component.literal(answer.getText());
            graphics.text(this.font, clipped(text, w - 18), x + 5, rowY + 3,
                    answer == null ? UiTheme.TEXT_DISABLED : answer.getText().isBlank() ? UiTheme.WARNING
                            : answerChosen ? UiTheme.ACCENT : UiTheme.TEXT_MUTED, false);
            int dotY = rowY + DialogueMap.ROW_H / 2;
            int color = answer == null ? UiTheme.TEXT_DISABLED : answer.getCheck() != null ? UiTheme.WARNING : answer.endsConversation() ? UiTheme.DANGER
                    : UiTheme.ACCENT;
            graphics.fill(x + w - 3, dotY - 2, x + w + 3, dotY + 4, color);
        }
    }

    private void drawText(GuiGraphicsExtractor graphics, VisualNode line, int x, int y, int w) {
        if (line.getText().isBlank()) {
            graphics.text(this.font, Component.translatable("gui.storynpcs.npc_form.dialog.empty"), x, y,
                    UiTheme.WARNING, false);
            return;
        }
        List<FormattedCharSequence> rows = this.font.split(FormattedText.of(line.getText()), w);
        for (int i = 0; i < Math.min(3, rows.size()); i++) {
            graphics.text(this.font, rows.get(i), x, y + i * 10, UiTheme.TEXT, false);
        }
        if (rows.size() > 3) graphics.text(this.font, "…", x + w - 4, y + 20, UiTheme.TEXT_MUTED, false);
    }

    private String clipped(Component text, int room) {
        String plain = text.getString();
        return this.font.width(plain) <= room ? plain
                : this.font.plainSubstrByWidth(plain, room - this.font.width("…")) + "…";
    }

    private void drawArrow(GuiGraphicsExtractor graphics, VisualEdge answer) {
        VisualNode from = layout().getNodes().get(answer.getSourceNodeId());
        if (!answer.endsConversation()) drawArrow(graphics, answer, from, answer.getTargetNodeId(), ARROW, 0);
        // A little lower, so that both ways of a skill check can be seen.
        if (answer.getCheck() != null) drawArrow(graphics, answer, from, answer.failNodeId(), ARROW_FAIL, 3);
    }

    private void drawArrow(GuiGraphicsExtractor graphics, VisualEdge answer, VisualNode from, String target, int usual, int lower) {
        VisualNode to = layout().getNodes().get(target);
        if (from == null || to == null) return;
        boolean near = from.getId().equals(view.getSelectedNodeId()) || to.getId().equals(view.getSelectedNodeId())
                || answer == view.getSelectedEdge();
        int color = !near ? usual : lower > 0 ? UiTheme.DANGER : UiTheme.ACCENT;
        int tipX = (int) to.getX();
        int tipY = (int) to.getY() + 10 + 2 * lower;
        drawPath(graphics, right(from), (int) DialogueMap.dotY(layout(), new DialogueMap.Dot(from, answer)) + lower,
                tipX, tipY, color);
        for (int i = 0; i < 5; i++) graphics.fill(tipX - 1 - i, tipY - i, tipX - i, tipY + i + 1, color);
    }

    /** Right angles only: straight across to the next column, or around the outside when it leads back. */
    private static void drawPath(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, int color) {
        int out = x1 + 10;
        int in = x2 - 12;
        if (in >= out) {
            horizontal(graphics, x1, in, y1, color);
            vertical(graphics, in, y1, y2, color);
        } else {
            // Just over the card it leads to when that is further down, so it does not hide behind its own card.
            int above = y2 - y1 > 30 ? y2 - 18 : Math.min(y1, y2) - 20;
            horizontal(graphics, x1, out, y1, color);
            vertical(graphics, out, y1, above, color);
            horizontal(graphics, in, out, above, color);
            vertical(graphics, in, above, y2, color);
        }
        horizontal(graphics, in, x2, y2, color);
    }

    private static void horizontal(GuiGraphicsExtractor graphics, int xa, int xb, int y, int color) {
        graphics.fill(Math.min(xa, xb), y, Math.max(xa, xb) + 1, y + 1, color);
    }

    private static void vertical(GuiGraphicsExtractor graphics, int x, int ya, int yb, int color) {
        graphics.fill(x, Math.min(ya, yb), x + 1, Math.max(ya, yb) + 1, color);
    }
}

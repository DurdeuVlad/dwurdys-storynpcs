package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.editor.DialogueEditorScreenModel;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.dialogue.DialogueForm;
import com.storynpcs.editor.dialogue.DialogueForm.OutlineRow;
import com.storynpcs.editor.dialogue.DialogueForm.Page;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.UUID;

/**
 * The conversation editor: all lines of the NPC on the left in the order of
 * the talk, and the open one with the player's answers on the right. "Try it"
 * plays the conversation as players see it; "Map" shows it as a graph.
 */
public class DialogueEditorScreen extends FormScreen implements ChildScreen {

    private static final int SIDEBAR_W = 128;
    private static final int OUTLINE_ROW_H = 13;
    private static final int INDENT = 8;
    private static final int MAX_INDENT = 4;

    private final DialogueForm form;
    private final DialogueEditorScreenModel model;
    private final long[] expectedRevision;
    private final PayloadBoundRequestId requestIds;
    private final Screen parent;
    private final SelectionModel<String> outlineSelection = new SelectionModel<>();
    private final ScrollState outlineScroll = new ScrollState();
    private String search = "";
    private SelectableList<OutlineRow, String> outline;
    private Button undo, redo;
    private Page shown;

    /** @param parent the NPC editor this was opened from, or null */
    public DialogueEditorScreen(DialogueForm form, long[] expectedRevision, PayloadBoundRequestId requestIds,
                                Screen parent) {
        super(Component.literal(form.model().getTitle()));
        this.form = form;
        this.model = form.model();
        this.expectedRevision = expectedRevision;
        this.requestIds = requestIds;
        this.parent = parent;
        this.shown = form.page();
        tellParent();
    }

    public void onSaveResult(UUID requestId, boolean success, String message, long revision) {
        if (!requestIds.matchesCurrent(requestId)) return;
        model.onSaveResult(success);
        // The server echoes the current revision on rejection too, so the next try can succeed.
        expectedRevision[0] = Math.max(0L, revision);
        requestIds.acknowledge(requestId);
        if (success) tellParent();
        showSaveResult(success, message);
    }

    /** The NPC editor shows conversations by name, also one that was just made. */
    private void tellParent() {
        if (parent instanceof NpcEditorScreen npc) npc.knowDialogue(model.getDialogueId().toString(), model.getTitle());
    }

    @Override public Screen parent() { return parent; }
    @Override public Component getTitle() { return Component.literal(model.getTitle()); }
    @Override protected FormInput input() { return form; }
    @Override protected EditorCatalog catalog() { return form.catalog(); }
    @Override protected boolean isDirty() { return model.hasUnsavedChanges(); }
    @Override protected boolean isSaving() { return model.isSaving(); }
    /** Lines and answers need the room for text; settings have longer labels. */
    @Override protected float labelShare() {
        Page page = form.page();
        return page.line() != null && page.answer() == null && !showsAll() ? 0.24f : 0.4f;
    }

    @Override
    protected List<FormField> buildRows(boolean all) {
        Page page = form.page();
        if (!page.equals(shown)) scroll.scrollTo(0);
        shown = page;
        return form.fields(all);
    }

    // ---- layout ----

    @Override
    protected void initContent() {
        initSidebar();
        int formX = contentLeft() + SIDEBAR_W + UiTheme.PAD_M;
        placeForm(formX, contentRight() - formX);
        rebuildRows();
        redo = headerButton("gui.storynpcs.npc_form.dialog.redo", contentRight(), this::redo);
        undo = headerButton("gui.storynpcs.npc_form.dialog.undo", redo.getX() - UiTheme.PAD_XS, this::undo);
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.dialog.try"), b -> tryIt());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.save"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.close"), b -> onClose());
        changed();
        refreshStatus();
    }

    @Override
    protected int titleRoom() { return 2 * (undo.getX() - UiTheme.PAD_M - panelX - panelW / 2); }

    private Button headerButton(String key, int right, Runnable press) {
        Component label = Component.translatable(key);
        int buttonW = this.font.width(label) + UiTheme.PAD_M;
        FlatButton button = FlatButton.of(label, right - buttonW,
                panelY + (UiTheme.HEADER_H - UiTheme.BUTTON_H) / 2 + 1, buttonW, press);
        button.setTooltip(Tooltip.create(Component.translatable(key + ".hint")));
        return addRenderableWidget(button);
    }

    private void initSidebar() {
        int x = contentLeft();
        int top = contentTop();
        int half = (SIDEBAR_W - UiTheme.PAD_XS) / 2;
        FlatButton settings = FlatButton.of(Component.translatable("gui.storynpcs.npc_form.dialog.settings"),
                x, top, half, () -> open(Page.SETTINGS)).chosen(form.page().line() == null);
        settings.setTooltip(Tooltip.create(Component.translatable("gui.storynpcs.npc_form.dialog.settings.hint")));
        addRenderableWidget(settings);
        FlatButton map = FlatButton.of(Component.translatable("gui.storynpcs.npc_form.dialog.map"),
                x + SIDEBAR_W - half, top, half, () -> minecraft.setScreen(new DialogueMapScreen(this, form)));
        map.setTooltip(Tooltip.create(Component.translatable("gui.storynpcs.npc_form.dialog.map.hint")));
        addRenderableWidget(map);
        addDetailSwitch(x, SIDEBAR_W);

        top += ROW_H;
        int bottom = contentBottom() - ROW_H;
        // Searching only helps once the list is longer than the screen.
        if (!search.isEmpty() || model.getLayout().getNodes().size() > (bottom - top) / OUTLINE_ROW_H) {
            addSearch(x, top);
            top += ROW_H;
        }
        outline = new SelectableList<>(x, top, SIDEBAR_W, bottom - top, OUTLINE_ROW_H,
                OutlineRow::lineId, this::outlineLabel, outlineSelection, outlineScroll);
        outline.setOnSelect(row -> open(new Page(model.getLayout().getNodes().get(row.lineId()), null)));
        outline.setOnActivate(row -> open(new Page(model.getLayout().getNodes().get(row.lineId()), null)));
        addRenderableWidget(outline);
    }

    private void addSearch(int x, int y) {
        Component label = Component.translatable("gui.storynpcs.npc_form.picker.search");
        EditBox box = new EditBox(this.font, x, y, SIDEBAR_W, UiTheme.BUTTON_H, label);
        box.setHint(label.copy().withStyle(UiCompat.color(UiTheme.TEXT_MUTED)));
        box.setValue(search);
        box.setResponder(text -> {
            search = text;
            outline.setRows(form.outline(search));
        });
        addRenderableWidget(box);
    }

    private Component outlineLabel(OutlineRow row) {
        int indent = Math.min(row.depth(), MAX_INDENT) * INDENT;
        MutableComponent text = row.text().isEmpty()
                ? Component.translatable("gui.storynpcs.npc_form.dialog.empty") : Component.literal(row.text());
        String spaces = " ".repeat(indent / this.font.width(" "));
        MutableComponent label = Component.literal(spaces + clipped(text, SIDEBAR_W - UiTheme.PAD_M - indent));
        boolean incomplete = !row.reached() || row.text().isEmpty();
        return incomplete ? label.withStyle(UiCompat.color(UiTheme.WARNING)) : label;
    }

    /** The list of lines, the buttons and the open page all follow the model. */
    @Override
    protected void changed() {
        Page page = form.page();
        List<OutlineRow> lines = form.outline(search);
        outlineSelection.setItems(lines.stream().map(OutlineRow::lineId).toList());
        outlineSelection.clear();
        if (page.line() != null) outlineSelection.select(page.line().getId());
        outline.setRows(lines);
        undo.active = model.canUndo();
        redo.active = model.canRedo();
    }

    private void open(Page page) {
        form.open(page);
        rebuildWidgets();
    }

    // ---- input ----

    private void undo() { restored(form.undo()); }

    private void redo() { restored(form.redo()); }

    private void restored(boolean changed) {
        if (changed) rebuildWidgets();
    }

    private void tryIt() {
        Page page = form.page();
        var from = page.line() != null ? page.line()
                : model.getLayout().getNodes().get(model.getLayout().getEntryNodeId());
        if (from != null) DialogueTryScreen.start(this, form, from);
    }

    /** Called by {@link DialogueTryScreen} when the conversation has run its course. */
    void tryEnded() {
        minecraft.setScreen(this);
        echo(Component.translatable("gui.storynpcs.npc_form.dialog.try_ended").withStyle(UiCompat.color(UiTheme.SUCCESS)), 4000);
    }

    @Override
    protected void act(FormField.Action action) {
        if (action == FormField.Action.COPY) {
            minecraft.keyboardHandler.setClipboard(model.exportJson());
            echo(Component.translatable("gui.storynpcs.npc_form.dialog.copied").withStyle(UiCompat.color(UiTheme.SUCCESS)), 4000);
        } else if (action == FormField.Action.PASTE) {
            boolean pasted = form.paste(minecraft.keyboardHandler.getClipboard());
            if (pasted) rebuildWidgets();
            echo(pasted ? Component.translatable("gui.storynpcs.npc_form.dialog.pasted").withStyle(UiCompat.color(UiTheme.SUCCESS))
                    : Component.translatable("gui.storynpcs.npc_form.dialog.not_pasted").withStyle(UiCompat.color(UiTheme.DANGER)), 6000);
        }
    }

    @Override
    protected void save() {
        List<DialogueForm.Problem> problems = form.problems();
        if (!problems.isEmpty()) {
            form.open(problems.get(0).page());
            showProblem(problems.get(0).field(), problems.get(0).text(), problems.size());
            return;
        }
        model.save();
        showSaving();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Z) {
            if (hasShiftDown()) redo();
            else undo();
            return true;
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Y) {
            redo();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected void closed() { minecraft.setScreen(parent); }
}

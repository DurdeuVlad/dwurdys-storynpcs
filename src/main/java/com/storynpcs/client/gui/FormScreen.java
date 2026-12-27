package com.storynpcs.client.gui;

import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.client.gui.animation.AnimationsScreen;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * An editor made of {@link FormField} rows, with a "Simple | All" switch. This
 * class draws the rows and passes input on; what the rows are and what they
 * change is up to the form behind them.
 */
abstract class FormScreen extends UiScreen {

    protected static final int ROW_H = 18;
    /** A paragraph is this many rows high. */
    private static final int PARAGRAPH_ROWS = 3;
    private static final int UNIT_W = 52;
    private static final int SMALL_BUTTON_W = 14;
    private static final int SCROLLBAR_W = 3;
    /** More options than this are easier to read in a list than to step through. */
    private static final int MAX_STEPPED_OPTIONS = 5;
    private static final int MAX_SEGMENTS = 3;
    private static final int CLOSE_AGAIN_MS = 5000;

    protected final ScrollState scroll = new ScrollState();
    private final List<AbstractWidget> rowWidgets = new ArrayList<>();
    private List<FormField> rows = List.of();
    /** Rows up to and including a paragraph stay in place while the rest scrolls. */
    private int pinned;
    private int formX, formW, fieldX, fieldW;
    private AbstractWidget wantsFocus;
    private long closeArmedUntilMs;

    protected FormScreen(Component title) { super(title); }

    // ---- what a form screen provides ----

    protected abstract FormInput input();
    protected abstract EditorCatalog catalog();
    protected abstract List<FormField> buildRows(boolean all);
    protected abstract boolean isDirty();
    protected abstract boolean isSaving();
    protected abstract void save();
    /** Does what the form cannot do by itself. */
    protected abstract void act(FormField.Action action);
    /** Called after every change. */
    protected void changed() {}
    /** Where the rows end, for a form that has something below them. */
    protected int formBottom() { return contentBottom(); }
    /** Part of the row that the label takes. */
    protected float labelShare() { return 0.45f; }

    // ---- layout ----

    /** Call from {@link #initContent}, before {@link #rebuildRows}. */
    protected void placeForm(int x, int width) {
        formX = x;
        formW = width;
    }

    protected void addDetailSwitch(int x, int width) {
        int half = (width - UiTheme.PAD_XS) / 2;
        addDetailButton("gui.storynpcs.npc_form.show_simple", x, half, false);
        addDetailButton("gui.storynpcs.npc_form.show_all", x + width - half, half, true);
    }

    private void addDetailButton(String label, int x, int width, boolean all) {
        FlatButton button = FlatButton.of(Component.translatable(label), x, contentBottom() - UiTheme.BUTTON_H, width,
                () -> {
                    showAll(all);
                    rebuildWidgets();
                }).chosen(showsAll() == all);
        button.setTooltip(Tooltip.create(Component.translatable(label + ".hint")));
        addRenderableWidget(button);
    }

    protected static boolean showsAll() { return StoryNpcsClientConfig.EDITOR_SHOWS_ALL.get(); }

    protected static void showAll(boolean all) {
        StoryNpcsClientConfig.EDITOR_SHOWS_ALL.set(all);
        StoryNpcsClientConfig.EDITOR_SHOWS_ALL.save();
    }

    private int pinnedHeight() { return pinned == 0 ? 0 : (pinned - 1 + PARAGRAPH_ROWS) * ROW_H; }

    private int scrollTop() { return contentTop() + pinnedHeight(); }

    private int visibleRows() { return Math.max(1, (formBottom() - scrollTop()) / ROW_H); }

    /** Lays out the rows in view. Called whenever a value may have changed which rows there are. */
    protected void rebuildRows() {
        String focusedRow = null;
        for (AbstractWidget widget : rowWidgets) {
            if (widget.isFocused()) focusedRow = widget.getMessage().getString();
            removeWidget(widget);
        }
        rowWidgets.clear();
        int rowsW = formW - SCROLLBAR_W - UiTheme.PAD_XS;
        fieldX = formX + (int) (rowsW * labelShare());
        fieldW = formX + rowsW - fieldX;
        rows = buildRows(showsAll());
        pinned = 0;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).kind() == FormField.Kind.PARAGRAPH) pinned = i + 1;
        }
        scroll.setViewportSize(visibleRows());
        scroll.setContentSize(rows.size() - pinned);
        forEachRowInView(this::addRow);
        String wanted = minecraft.screen == this ? input().takeFocus() : null;
        if (wanted != null) {
            showRow(wanted);
            focusText(wanted);
        } else if (focusedRow != null) {
            refocus(focusedRow);
        }
    }

    private interface RowVisitor { void visit(FormField field, int y); }

    private void forEachRowInView(RowVisitor visitor) {
        for (int i = 0; i < pinned; i++) visitor.visit(rows.get(i), contentTop() + i * ROW_H);
        for (int i = 0; i < visibleRows() && pinned + scroll.offset() + i < rows.size(); i++) {
            visitor.visit(rows.get(pinned + scroll.offset() + i), scrollTop() + i * ROW_H);
        }
    }

    /** Brings a row into view, wherever it is in the form. */
    protected void showRow(String id) {
        for (int i = pinned; i < rows.size(); i++) {
            if (rows.get(i).id().equals(id)) scroll.scrollTo(i - pinned - visibleRows() / 2);
        }
        rebuildRows();
    }

    /** Keyboard users keep their place when a choice rebuilds the rows. */
    private void refocus(String message) {
        for (AbstractWidget widget : rowWidgets) {
            if (widget.getMessage().getString().equals(message)) {
                setFocused(widget);
                return;
            }
        }
    }

    /** Puts the cursor into the text box of a row; also right after the click that added the row. */
    protected void focusText(String id) {
        wantsFocus = null;
        forEachRowInView((field, y) -> {
            if (field.id().equals(id)) focusTextBoxAt(y);
        });
        if (wantsFocus != null) setFocused(wantsFocus);
    }

    private void focusTextBoxAt(int y) {
        for (AbstractWidget widget : rowWidgets) {
            if ((widget instanceof EditBox || widget instanceof MultiLineEditBox) && widget.getY() == y) {
                wantsFocus = widget;
            }
        }
    }

    private void addRow(FormField field, int y) {
        if (field.kind() == FormField.Kind.ACTION) {
            addRowWidget(FlatButton.of(PickLists.text(field.label()), formX, y, fieldX + fieldW - formX,
                    () -> press(field)));
            return;
        }
        if (field.kind() == FormField.Kind.ENTRY) {
            addEntry(field, y);
            return;
        }
        if (field.kind() == FormField.Kind.PARAGRAPH) {
            addParagraph(field, y);
            return;
        }
        int width = fieldW;
        if (field.remove() != null) {
            width = addSide(Component.literal("×"), null, y, width, () -> run(field.remove()));
        } else if (field.kind() == FormField.Kind.PICK && !field.isRequired() && !input().value(field).isEmpty()) {
            width = addSide(Component.literal("×"), null, y, width, () -> change(field, ""));
        }
        List<FormField.Side> sides = field.sides();
        for (int i = sides.size() - 1; i >= 0; i--) {
            FormField.Side side = sides.get(i);
            width = addSide(PickLists.text(side.label()), side.hint(), y, width, () -> run(side.run()));
        }
        if (field.hasItemData()) {
            width = addSide(Component.translatable("gui.storynpcs.npc_form.held"), FormText.of("held.hint"), y, width,
                    () -> HeldItem.kind().ifPresentOrElse(item -> change(field, item.toString()),
                            () -> echo(Component.translatable("gui.storynpcs.npc_form.held.empty")
                                    .withColor(UiTheme.WARNING), 5000)));
        }
        if (field.unit() != null) width -= UNIT_W;
        if (field.more() != null) {
            width = addSide(Component.literal("+"), FormText.of("talk.add_line"), y, width, () -> {
                run(field.more());
                focusTextBoxAt(y + ROW_H);
                setFocused(wantsFocus);
            });
        }
        switch (field.kind()) {
            case TEXT, NUMBER, COLOR -> addTextBox(field, y, width);
            case TOGGLE -> {
                boolean on = Boolean.parseBoolean(input().value(field));
                addRowWidget(FlatButton.of(Component.translatable(on
                                ? "gui.storynpcs.npc_form.on" : "gui.storynpcs.npc_form.off"),
                        fieldX, y, width, () -> change(field, String.valueOf(!on))).chosen(on));
            }
            case CHOICE -> addChoice(field, y, width);
            case PICK -> {
                String value = input().value(field);
                addRowWidget(FlatButton.of(value.isEmpty()
                                ? (field.whenEmpty() != null ? PickLists.text(field.whenEmpty()).copy()
                                        : Component.translatable("gui.storynpcs.npc_form.pick")).withColor(UiTheme.TEXT_MUTED)
                                : Component.literal(PickLists.label(field.source(), value, catalog())),
                        fieldX, y, width, () -> openPicker(field)));
            }
            default -> { }
        }
    }

    /** @return the width that is left for the value */
    private int addSide(Component label, FormText hint, int y, int width, Runnable onPress) {
        int buttonW = Math.max(SMALL_BUTTON_W, this.font.width(label) + UiTheme.PAD_M);
        width -= buttonW + UiTheme.PAD_XS;
        FlatButton button = FlatButton.of(label, fieldX + width + UiTheme.PAD_XS, y, buttonW, onPress);
        if (hint != null) button.setTooltip(Tooltip.create(PickLists.text(hint)));
        addRowWidget(button);
        return width;
    }

    private void addRowWidget(AbstractWidget widget) {
        rowWidgets.add(widget);
        addRenderableWidget(widget);
    }

    /** A long line is cut: its start says when and who, and the tooltip has all of it. */
    private void addEntry(FormField field, int y) {
        int width = fieldX + fieldW - formX;
        if (field.remove() != null) {
            width -= SMALL_BUTTON_W + UiTheme.PAD_XS;
            addRowWidget(FlatButton.of(Component.literal("×"), formX + width + UiTheme.PAD_XS, y, SMALL_BUTTON_W,
                    () -> run(field.remove())));
        }
        String line = clipped(PickLists.text(field.label()), width - 2 * UiTheme.PAD_S);
        addRowWidget(FlatButton.of(Component.literal(line), formX, y, width, () -> press(field))
                .leftAligned().chosen(Boolean.parseBoolean(input().value(field))));
    }

    private void addTextBox(FormField field, int y, int width) {
        EditBox box = new EditBox(this.font, fieldX, y, width, UiTheme.BUTTON_H, PickLists.text(field.label()));
        box.setMaxLength(field.maxLength());
        if (field.whenEmpty() != null) {
            box.setHint(PickLists.text(field.whenEmpty()).copy().withColor(UiTheme.TEXT_MUTED));
        }
        box.setValue(input().value(field));
        box.moveCursorToStart(false);
        colorOf(field, box);
        box.setResponder(text -> {
            input().set(field, text);
            colorOf(field, box);
            valueChanged(false);
        });
        addRowWidget(box);
    }

    private void addParagraph(FormField field, int y) {
        Component label = PickLists.text(field.label());
        MultiLineEditBox box = MultiLineEditBox.builder().setX(formX).setY(y).setPlaceholder(label)
                .build(this.font, fieldX + fieldW - formX, PARAGRAPH_ROWS * ROW_H - UiTheme.PAD_S, label);
        box.setValue(input().value(field));
        box.setValueListener(text -> {
            input().set(field, text);
            valueChanged(false);
        });
        addRowWidget(box);
    }

    private void colorOf(FormField field, EditBox box) {
        box.setTextColor(input().error(field) != null ? UiTheme.DANGER : UiTheme.TEXT);
    }

    /** Few short options sit side by side, a handful is stepped through, and many open as a list. */
    private void addChoice(FormField field, int y, int width) {
        String value = input().value(field);
        List<FormField.Option> options = field.options();
        int segmentW = (width - UiTheme.PAD_XS * (options.size() - 1)) / Math.max(1, options.size());
        boolean fits = !field.isListed() && options.size() <= MAX_SEGMENTS;
        for (FormField.Option option : options) {
            fits &= this.font.width(PickLists.text(option.label())) <= segmentW - UiTheme.PAD_S;
        }
        if (fits) {
            for (int i = 0; i < options.size(); i++) {
                FormField.Option option = options.get(i);
                addRowWidget(FlatButton.of(PickLists.text(option.label()), fieldX + i * (segmentW + UiTheme.PAD_XS),
                        y, segmentW, () -> change(field, option.value())).chosen(option.value().equals(value)));
            }
            return;
        }
        Component label = value.isEmpty() ? Component.translatable("gui.storynpcs.npc_form.pick")
                : PickLists.text(field.optionLabel(value));
        if (field.isListed() || options.size() > MAX_STEPPED_OPTIONS) {
            FlatButton button = FlatButton.of(Component.literal(clipped(label, width - UiTheme.PAD_M)), fieldX, y,
                    width, () -> openOptions(field));
            addRowWidget(field.isListed() ? button.leftAligned() : button);
        } else {
            addRowWidget(FlatButton.of(label, fieldX, y, width, () -> step(field, 1))
                    .onRightClick(() -> step(field, -1)));
        }
    }

    // ---- input ----

    private void change(FormField field, String value) {
        input().set(field, value);
        valueChanged(true);
    }

    private void step(FormField field, int direction) {
        input().step(field, direction);
        valueChanged(true);
    }

    private void run(Runnable change) {
        try {
            input().run(change);
        } catch (FormField.FormException refused) {
            // A button that means nothing here, such as "Here" when that is no place for it.
            echo(PickLists.text(refused.text()).copy().withColor(UiTheme.WARNING), 8000);
            return;
        }
        valueChanged(true);
    }

    protected void valueChanged(boolean rowsMayDiffer) {
        closeArmedUntilMs = 0;
        if (rowsMayDiffer) rebuildRows();
        changed();
        refreshStatus();
    }

    /** The label of the row; further rows of a list have none and go by the first one. */
    private FormText titleOf(FormField field) {
        FormText title = field.label();
        for (FormField row : rows) {
            if (row.kind() == field.kind() && row.source() == field.source()
                    && !PickLists.text(row.label()).getString().isBlank()) {
                title = row.label();
            }
            if (row.id().equals(field.id())) break;
        }
        return title;
    }

    private void openPicker(FormField field) {
        if (field.source() == FormField.Source.ANIMATION) {
            minecraft.setScreen(AnimationsScreen.choose(this, look(), input().value(field), !field.isRequired(),
                    value -> change(field, value)));
            return;
        }
        PickerScreen picker = new PickerScreen(PickLists.text(titleOf(field)), this,
                field.hasItemData() ? PickLists.itemsWithData(catalog()) : PickLists.entries(field.source(), catalog()),
                input().value(field), !field.isRequired(), true,
                field.source() == FormField.Source.SOUND, value -> change(field, value)).noneCalled(field.whenEmpty()).alsoAccepting(field.accepts());
        minecraft.setScreen(field.source() == FormField.Source.MOB ? picker.withPreview(this::lookOf) : picker);
    }

    /** The NPC whose editor this is or was opened from, to show animations on; else null. */
    private NpcDefinition look() {
        NpcEditorScreen editor = ChildScreen.find(NpcEditorScreen.class, this);
        return editor == null ? null : editor.npc();
    }

    private void openOptions(FormField field) {
        List<EditorCatalog.Entry> entries = new ArrayList<>();
        for (FormField.Option option : field.options()) {
            entries.add(new EditorCatalog.Entry(option.value(), PickLists.text(option.label()).getString()));
        }
        minecraft.setScreen(new PickerScreen(PickLists.text(field.label()), this, entries, input().value(field),
                false, false, false, value -> change(field, value)));
    }

    private NpcDefinition lookOf(String mob) {
        NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs:preview"), mob.isEmpty() ? ""
                : PickLists.label(FormField.Source.MOB, mob, catalog()));
        npc.getDisplay().becomeMob(mob);
        return npc;
    }

    private void press(FormField field) {
        if (field.run() != null) run(field.run());
        else act(field.action());
    }

    protected void command(String command) {
        if (minecraft.player != null) minecraft.player.connection.sendCommand(command);
    }

    /** Shows the row that keeps the form from being saved, if it is one, and why. */
    protected void showProblem(FormField field, FormText why, int count) {
        if (field == null) {
            echo(PickLists.text(why).copy().withColor(UiTheme.DANGER), 8000);
            return;
        }
        if (field.isAdvanced() && !showsAll()) showAll(true);
        rebuildWidgets();
        showRow(field.id());
        focusText(field.id());
        echo(Component.translatableEscape("gui.storynpcs.npc_form.problem",
                PickLists.text(field.label()).getString().trim(),
                PickLists.text(why), count).withColor(UiTheme.DANGER), 8000);
    }

    protected void refreshStatus() {
        setStatus(isDirty()
                ? Component.translatable("gui.storynpcs.npc_form.unsaved").withColor(UiTheme.WARNING) : null);
    }

    protected void showSaving() {
        overrideStatus(Component.translatable("gui.storynpcs.npc_form.saving").withColor(UiTheme.ACCENT));
    }

    protected void showSaveResult(boolean success, String message) {
        refreshStatus();
        echo(success ? Component.translatable("gui.storynpcs.npc_form.saved").withColor(UiTheme.SUCCESS)
                : Component.literal(message).withColor(UiTheme.DANGER), success ? 3000 : 10_000);
    }

    /** A click that rebuilt the rows would otherwise leave the keyboard with a button that is gone. */
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        wantsFocus = null;
        boolean used = super.mouseClicked(event, doubleClick);
        if (wantsFocus != null && children().contains(wantsFocus)) setFocused(wantsFocus);
        else if (getFocused() != null && !children().contains(getFocused())) setFocused(null);
        return used;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= formX && mouseX < formX + formW && mouseY >= scrollTop() && scroll.wheel(scrollY)) {
            rebuildRows();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_S && event.hasControlDownWithQuirk()) {
            save();
            return true;
        }
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP) {
            if (scroll.page(keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1)) rebuildRows();
            return true;
        }
        return super.keyPressed(event);
    }

    /** Unsaved work is only dropped by closing twice. */
    @Override
    public void onClose() {
        if (isDirty() && !isSaving() && System.currentTimeMillis() >= closeArmedUntilMs) {
            closeArmedUntilMs = System.currentTimeMillis() + CLOSE_AGAIN_MS;
            echo(Component.translatable("gui.storynpcs.npc_form.close_again").withColor(UiTheme.WARNING),
                    CLOSE_AGAIN_MS);
            return;
        }
        closed();
    }

    /** Leaves the editor for good. */
    protected void closed() { super.onClose(); }

    // ---- drawing ----

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int divider = formX - UiTheme.PAD_S;
        graphics.fill(divider, contentTop(), divider + 1, contentBottom(), UiTheme.BORDER);
        forEachRowInView((field, y) -> drawRow(graphics, field, y, mouseX, mouseY));
        if (scroll.scrollable()) {
            int x = formX + formW - SCROLLBAR_W;
            int height = visibleRows() * ROW_H;
            int thumb = Math.max(8, height * scroll.viewportSize() / scroll.contentSize());
            int y = scrollTop() + (height - thumb) * scroll.offset() / scroll.maxOffset();
            graphics.fill(x, scrollTop(), x + SCROLLBAR_W, scrollTop() + height, UiTheme.FIELD_BG);
            graphics.fill(x, y, x + SCROLLBAR_W, y + thumb, UiTheme.CONTROL_BORDER);
        }
    }

    private void drawRow(GuiGraphicsExtractor graphics, FormField field, int y, int mouseX, int mouseY) {
        if (field.kind() == FormField.Kind.PARAGRAPH) return;
        FormText error = input().error(field);
        Component label = PickLists.text(field.label());
        int textY = y + (UiTheme.BUTTON_H - this.font.lineHeight) / 2 + 1;
        switch (field.kind()) {
            case HEADER -> graphics.text(this.font, label, formX, textY, UiTheme.ACCENT);
            case NOTE -> graphics.text(this.font,
                    clipped(label, fieldX + fieldW - formX), formX, textY, UiTheme.TEXT_MUTED);
            case ACTION, ENTRY -> { }
            default -> graphics.text(this.font, clipped(label, fieldX - formX - UiTheme.PAD_S), formX, textY,
                    error != null ? UiTheme.DANGER : UiTheme.TEXT_MUTED);
        }
        if (field.unit() != null) {
            graphics.text(this.font, PickLists.text(field.unit()), fieldX + fieldW - UNIT_W + UiTheme.PAD_S,
                    textY, UiTheme.TEXT_MUTED);
        }
        if (field.kind() == FormField.Kind.COLOR && error == null) {
            int swatch = 0xFF000000 | Integer.parseInt(input().value(field).replace("#", ""), 16);
            graphics.fill(fieldX - 13, y + 2, fieldX - 3, y + 12, swatch);
            graphics.outline(fieldX - 13, y + 2, 10, 10, UiTheme.CONTROL_BORDER);
        }
        boolean hovered = mouseX >= formX && mouseX < fieldX + fieldW && mouseY >= y && mouseY < y + UiTheme.BUTTON_H;
        if (hovered) explain(graphics, field, label, error, mouseX, mouseY);
    }

    private void explain(GuiGraphicsExtractor graphics, FormField field, Component label, FormText error,
                         int mouseX, int mouseY) {
        FormText explained = error != null ? error : field.hint();
        if (explained == null && mouseX >= fieldX) {
            FormText whole = field.kind() == FormField.Kind.TEXT ? FormText.literal(input().value(field))
                    : field.isListed() ? field.optionLabel(input().value(field)) : null;
            if (whole != null && this.font.width(PickLists.text(whole)) > fieldW - 2 * (SMALL_BUTTON_W + UiTheme.PAD_M)) {
                explained = whole;
            }
        }
        if (explained != null) {
            graphics.setTooltipForNextFrame(this.font, this.font.split(PickLists.text(explained), 200), mouseX, mouseY);
        } else if (this.font.width(label) > fieldX - formX - UiTheme.PAD_S && field.holdsValue()) {
            graphics.setTooltipForNextFrame(this.font, label, mouseX, mouseY);
        }
    }

    protected String clipped(Component text, int width) {
        String plain = text.getString();
        if (this.font.width(plain) <= width) return plain;
        return this.font.plainSubstrByWidth(plain, width - this.font.width("…")) + "…";
    }
}

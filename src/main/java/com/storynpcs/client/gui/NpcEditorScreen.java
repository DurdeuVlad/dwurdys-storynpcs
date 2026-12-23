package com.storynpcs.client.gui;

import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.editor.npc.EditorCatalog;
import com.storynpcs.editor.npc.FormField;
import com.storynpcs.editor.npc.FormSection;
import com.storynpcs.editor.npc.FormText;
import com.storynpcs.editor.npc.NpcEditSession;
import com.storynpcs.editor.npc.NpcForm;
import com.storynpcs.network.ServerboundNpcSavePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The NPC editor: sections on the left, the rows of the open section in the
 * middle, and the NPC itself on the right. The rows come from {@link NpcForm};
 * this class only draws them and passes input on. Common options show at
 * once, the rest after a click on "All".
 */
public class NpcEditorScreen extends UiScreen {

    private static final int SIDEBAR_W = 78;
    private static final int ROW_H = 18;
    private static final int UNIT_W = 52;
    private static final int SMALL_BUTTON_W = 14;
    private static final int SCROLLBAR_W = 3;
    /** Below this width the form needs the room more than the preview does. */
    private static final int MIN_WIDTH_FOR_PREVIEW = 360;
    /** More options than this are easier to read in a list than to step through. */
    private static final int MAX_STEPPED_OPTIONS = 5;
    private static final int MAX_SEGMENTS = 3;

    private final NpcEditSession session;
    private final NpcForm form;
    private final NpcPreview preview = new NpcPreview();
    private final ScrollState scroll = new ScrollState();
    private final List<AbstractWidget> rowWidgets = new ArrayList<>();
    private List<FormField> rows = List.of();
    private int formX, formW, fieldX, fieldW;
    private AbstractWidget wantsFocus;
    private long closeArmedUntilMs;
    private long removeArmedUntilMs;

    public NpcEditorScreen(NpcEditSession session) {
        super(Component.literal(session.npc().getDisplay().getName()));
        this.session = session;
        this.form = session.form();
    }

    /** Sends the session's NPC to the server; the open screen gets the answer. */
    static void send(NpcEditSession session) {
        NpcEditSession.Submission save = session.submit();
        PacketDistributor.sendToServer(new ServerboundNpcSavePayload(
                save.npcId(), save.json(), save.expectedRevision(), save.requestId()));
    }

    public void onSaveResult(UUID requestId, boolean success, String message, long revision) {
        if (!session.onResult(requestId, success, revision)) return;
        refreshStatus();
        echo(success ? Component.translatable("gui.storynpcs.npc_form.saved").withColor(UiTheme.SUCCESS)
                : Component.literal(message).withColor(UiTheme.DANGER), success ? 3000 : 10_000);
    }

    // ---- layout ----

    @Override
    protected void initContent() {
        initSidebar();
        boolean showPreview = contentWidth() >= MIN_WIDTH_FOR_PREVIEW;
        formX = contentLeft() + SIDEBAR_W + UiTheme.PAD_M;
        formW = contentRight() - formX - (showPreview ? NpcPreview.WIDTH + UiTheme.PAD_M : 0);
        int rowsW = formW - SCROLLBAR_W - UiTheme.PAD_XS;
        fieldX = formX + rowsW * 9 / 20;
        fieldW = formX + rowsW - fieldX;
        if (showPreview) {
            preview.setRectangle(NpcPreview.WIDTH, Math.min(190, contentBottom() - contentTop()),
                    contentRight() - NpcPreview.WIDTH, contentTop());
            addRenderableWidget(preview);
        }
        preview.show(session.npc());
        scroll.setViewportSize(visibleRows());
        rebuildRows();
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.remove"), b -> remove());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.save"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.close"), b -> onClose());
        refreshStatus();
    }

    private void initSidebar() {
        FormSection[] sections = FormSection.values();
        for (int i = 0; i < sections.length; i++) {
            FormSection section = sections[i];
            addRenderableWidget(FlatButton.of(PickLists.text(section.label()), contentLeft(),
                    contentTop() + i * ROW_H, SIDEBAR_W, () -> openSection(section))
                    .leftAligned().chosen(section == session.section()));
        }
        int half = (SIDEBAR_W - UiTheme.PAD_XS) / 2;
        addDetailSwitch("gui.storynpcs.npc_form.show_simple", contentLeft(), half, false);
        addDetailSwitch("gui.storynpcs.npc_form.show_all", contentLeft() + SIDEBAR_W - half, half, true);
    }

    private void addDetailSwitch(String label, int x, int width, boolean all) {
        FlatButton button = FlatButton.of(Component.translatable(label), x, contentBottom() - UiTheme.BUTTON_H, width,
                () -> {
                    StoryNpcsClientConfig.EDITOR_SHOWS_ALL.set(all);
                    StoryNpcsClientConfig.EDITOR_SHOWS_ALL.save();
                    rebuildWidgets();
                }).chosen(showsAll() == all);
        button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(label + ".hint")));
        addRenderableWidget(button);
    }

    private static boolean showsAll() { return StoryNpcsClientConfig.EDITOR_SHOWS_ALL.get(); }

    private void openSection(FormSection section) {
        session.openAt(section);
        scroll.scrollTo(0);
        rebuildWidgets();
    }

    private int visibleRows() { return Math.max(1, (contentBottom() - contentTop()) / ROW_H); }

    /** Lays out the rows in view. Called whenever a value may have changed which rows there are. */
    private void rebuildRows() {
        String focusedRow = null;
        for (int i = 0; i < rowWidgets.size(); i++) {
            if (rowWidgets.get(i).isFocused()) focusedRow = rowWidgets.get(i).getMessage().getString();
            removeWidget(rowWidgets.get(i));
        }
        rowWidgets.clear();
        rows = form.fields(session.section(), showsAll());
        scroll.setContentSize(rows.size());
        for (int i = 0; i < visibleRows() && i + scroll.offset() < rows.size(); i++) {
            addRow(rows.get(i + scroll.offset()), contentTop() + i * ROW_H);
        }
        if (focusedRow != null) refocus(focusedRow);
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

    private void focusTextBoxAt(int y) {
        for (AbstractWidget widget : rowWidgets) {
            if (widget instanceof EditBox && widget.getY() == y) wantsFocus = widget;
        }
    }

    private void addRow(FormField field, int y) {
        int width = fieldW;
        if (field.kind() != FormField.Kind.ACTION) {
            Runnable side = null;
            Component glyph = null;
            if (field.remove() != null) {
                side = () -> {
                    field.remove().run();
                    valueChanged(true);
                };
                glyph = Component.literal("×");
            } else if (field.action() == FormField.Action.RANDOM_NAME) {
                side = () -> change(field, randomName());
                glyph = Component.literal("🎲");
            } else if (field.kind() == FormField.Kind.PICK && !field.isRequired() && !form.value(field).isEmpty()) {
                side = () -> change(field, "");
                glyph = Component.literal("×");
            }
            if (side != null) {
                width -= SMALL_BUTTON_W + UiTheme.PAD_XS;
                addRowWidget(FlatButton.of(glyph, fieldX + width + UiTheme.PAD_XS, y, SMALL_BUTTON_W, side));
            }
        }
        if (field.unit() != null) width -= UNIT_W;
        if (field.more() != null) {
            width -= SMALL_BUTTON_W + UiTheme.PAD_XS;
            FlatButton more = FlatButton.of(Component.literal("+"), fieldX + width + UiTheme.PAD_XS, y,
                    SMALL_BUTTON_W, () -> {
                        field.more().run();
                        valueChanged(true);
                        focusTextBoxAt(y + ROW_H);
                        setFocused(wantsFocus);
                    });
            more.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                    Component.translatable("gui.storynpcs.npc_form.talk.add_line")));
            addRowWidget(more);
        }
        switch (field.kind()) {
            case TEXT, NUMBER, COLOR -> addTextBox(field, y, width);
            case TOGGLE -> {
                boolean on = Boolean.parseBoolean(form.value(field));
                addRowWidget(FlatButton.of(Component.translatable(on
                                ? "gui.storynpcs.npc_form.on" : "gui.storynpcs.npc_form.off"),
                        fieldX, y, width, () -> change(field, String.valueOf(!on))).chosen(on));
            }
            case CHOICE -> addChoice(field, y, width);
            case PICK -> {
                String value = form.value(field);
                addRowWidget(FlatButton.of(value.isEmpty()
                                ? Component.translatable("gui.storynpcs.npc_form.pick").withColor(UiTheme.TEXT_MUTED)
                                : Component.literal(PickLists.label(field.source(), value, form.catalog())),
                        fieldX, y, width, () -> openPicker(field)));
            }
            case ACTION -> addRowWidget(FlatButton.of(PickLists.text(field.label()),
                    formX, y, fieldX + fieldW - formX, () -> act(field)));
            case HEADER, NOTE -> { }
        }
    }

    private void addRowWidget(AbstractWidget widget) {
        rowWidgets.add(widget);
        addRenderableWidget(widget);
    }

    private void addTextBox(FormField field, int y, int width) {
        EditBox box = new EditBox(this.font, fieldX, y, width, UiTheme.BUTTON_H,
                PickLists.text(field.label()));
        box.setMaxLength(field.maxLength());
        box.setValue(form.value(field));
        box.moveCursorToStart(false);
        colorOf(field, box);
        box.setResponder(text -> {
            form.set(field, text);
            colorOf(field, box);
            valueChanged(false);
        });
        addRowWidget(box);
    }

    private void colorOf(FormField field, EditBox box) {
        box.setTextColor(form.error(field) != null ? UiTheme.DANGER : UiTheme.TEXT);
    }

    /** Few short options sit side by side, a handful is stepped through, and many open as a list. */
    private void addChoice(FormField field, int y, int width) {
        String value = form.value(field);
        List<FormField.Option> options = field.options();
        int segmentW = (width - UiTheme.PAD_XS * (options.size() - 1)) / Math.max(1, options.size());
        boolean fits = options.size() <= MAX_SEGMENTS;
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
        Component label = PickLists.text(field.optionLabel(value));
        if (options.size() > MAX_STEPPED_OPTIONS) {
            addRowWidget(FlatButton.of(label, fieldX, y, width, () -> openOptions(field)));
        } else {
            addRowWidget(FlatButton.of(label, fieldX, y, width, () -> step(field, 1))
                    .onRightClick(() -> step(field, -1)));
        }
    }

    // ---- input ----

    private void change(FormField field, String value) {
        form.set(field, value);
        valueChanged(true);
    }

    private void step(FormField field, int direction) {
        form.step(field, direction);
        valueChanged(true);
    }

    private void valueChanged(boolean rowsMayDiffer) {
        closeArmedUntilMs = 0;
        if (rowsMayDiffer) rebuildRows();
        preview.show(session.npc());
        refreshStatus();
    }

    private String randomName() {
        List<String> names = form.catalog().names();
        String now = session.npc().getDisplay().getName();
        return names.get((names.indexOf(now) + 1) % names.size());
    }

    private void openPicker(FormField field) {
        minecraft.setScreen(new PickerScreen(PickLists.text(field.label()), this,
                PickLists.entries(field.source(), form.catalog()), form.value(field), !field.isRequired(), true,
                field.source() == FormField.Source.SOUND, value -> change(field, value)));
    }

    private void openOptions(FormField field) {
        List<EditorCatalog.Entry> entries = new ArrayList<>();
        for (FormField.Option option : field.options()) {
            entries.add(new EditorCatalog.Entry(option.value(), PickLists.text(option.label()).getString()));
        }
        minecraft.setScreen(new PickerScreen(PickLists.text(field.label()), this, entries, form.value(field),
                false, false, false, value -> change(field, value)));
    }

    private void act(FormField field) {
        if (field.run() != null) {
            field.run().run();
            valueChanged(true);
            return;
        }
        switch (field.action()) {
            case OPEN_ITEMS -> minecraft.setScreen(new NpcEquipmentScreen(session));
            case OPEN_TRADE -> minecraft.setScreen(new TraderBankerAdminScreen(session));
            case OPEN_RULES -> minecraft.setScreen(new NpcRulesScreen(session));
            case CREATE_DIALOGUE -> createDialogue();
            case EDIT_DIALOGUE -> {
                if (session.isDirty() && !save()) return;
                command("storynpcs dialogue edit " + session.npc().getDialogueId());
            }
            case RANDOM_NAME -> { }
        }
    }

    /** Makes an empty conversation for this NPC, saves the link, and lets the server open its editor. */
    private void createDialogue() {
        if (!form.problems().isEmpty()) {
            save();
            return;
        }
        NpcDefinition npc = session.npc();
        String base = npc.getId().getPath() + "_dialogue";
        NamespacedId id = NamespacedId.of(npc.getId().getNamespace(), base);
        for (int i = 2; form.catalog().has(FormField.Source.DIALOGUE, id.toString()); i++) {
            id = NamespacedId.of(npc.getId().getNamespace(), base + "_" + i);
        }
        // In this order: the server only accepts a link to a conversation that exists.
        command("storynpcs dialogue create " + id + " " + npc.getDisplay().getName());
        npc.setDialogueId(id);
        send(session);
    }

    /** Takes the NPC out of the world on the second click; its definition stays and can be spawned again. */
    private void remove() {
        if (System.currentTimeMillis() >= removeArmedUntilMs) {
            removeArmedUntilMs = System.currentTimeMillis() + 5000;
            echo(Component.translatable("gui.storynpcs.npc_form.remove_again").withColor(UiTheme.WARNING), 5000);
            return;
        }
        command("storynpcs npc despawn " + session.npc().getId());
        super.onClose();
    }

    private void command(String command) {
        if (minecraft.player != null) minecraft.player.connection.sendCommand(command);
    }

    /** @return whether the NPC is on its way to the server */
    private boolean save() {
        List<NpcForm.Problem> problems = form.problems();
        if (!problems.isEmpty()) {
            showProblem(problems.get(0), problems.size());
            return false;
        }
        send(session);
        overrideStatus(Component.translatable("gui.storynpcs.npc_form.saving").withColor(UiTheme.ACCENT));
        return true;
    }

    private void showProblem(NpcForm.Problem problem, int count) {
        if (problem.field().isAdvanced() && !showsAll()) StoryNpcsClientConfig.EDITOR_SHOWS_ALL.set(true);
        session.openAt(problem.section());
        rebuildWidgets();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).id().equals(problem.field().id())) scroll.scrollTo(i - visibleRows() / 2);
        }
        rebuildRows();
        Component what = Component.translatableEscape("gui.storynpcs.npc_form.problem",
                PickLists.text(problem.field().label()), PickLists.text(problem.text()), count);
        echo(what.copy().withColor(UiTheme.DANGER), 8000);
    }

    private void refreshStatus() {
        setStatus(session.isDirty()
                ? Component.translatable("gui.storynpcs.npc_form.unsaved").withColor(UiTheme.WARNING) : null);
    }

    /** A click that rebuilt the rows would otherwise leave the keyboard with a button that is gone. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        wantsFocus = null;
        boolean used = super.mouseClicked(mouseX, mouseY, button);
        if (getFocused() != null && !children().contains(getFocused())) setFocused(wantsFocus);
        return used;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= formX && mouseX < formX + formW && scroll.wheel(scrollY)) {
            rebuildRows();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_S && hasControlDown()) {
            save();
            return true;
        }
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP) {
            if (scroll.page(keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1)) rebuildRows();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void tick() { preview.tick(); }

    /** Unsaved work is only dropped by closing twice. */
    @Override
    public void onClose() {
        boolean unsaved = session.isDirty() && !session.isSaving();
        if (unsaved && System.currentTimeMillis() >= closeArmedUntilMs) {
            closeArmedUntilMs = System.currentTimeMillis() + 5000;
            echo(Component.translatable("gui.storynpcs.npc_form.close_again").withColor(UiTheme.WARNING), 5000);
            return;
        }
        super.onClose();
    }

    // ---- drawing ----

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int divider = formX - UiTheme.PAD_S;
        graphics.fill(divider, contentTop(), divider + 1, contentBottom(), UiTheme.BORDER);
        for (int i = 0; i < visibleRows() && i + scroll.offset() < rows.size(); i++) {
            drawRow(graphics, rows.get(i + scroll.offset()), contentTop() + i * ROW_H, mouseX, mouseY);
        }
        if (scroll.scrollable()) {
            int x = formX + formW - SCROLLBAR_W;
            int height = visibleRows() * ROW_H;
            int thumb = Math.max(8, height * scroll.viewportSize() / scroll.contentSize());
            int y = contentTop() + (height - thumb) * scroll.offset() / scroll.maxOffset();
            graphics.fill(x, contentTop(), x + SCROLLBAR_W, contentTop() + height, UiTheme.FIELD_BG);
            graphics.fill(x, y, x + SCROLLBAR_W, y + thumb, UiTheme.CONTROL_BORDER);
        }
    }

    private void drawRow(GuiGraphics graphics, FormField field, int y, int mouseX, int mouseY) {
        FormText error = form.error(field);
        Component label = PickLists.text(field.label());
        int textY = y + (UiTheme.BUTTON_H - this.font.lineHeight) / 2 + 1;
        switch (field.kind()) {
            case HEADER -> graphics.drawString(this.font, label, formX, textY, UiTheme.ACCENT);
            case NOTE -> graphics.drawString(this.font,
                    clipped(label, fieldX + fieldW - formX), formX, textY, UiTheme.TEXT_MUTED);
            case ACTION -> { }
            default -> graphics.drawString(this.font, clipped(label, fieldX - formX - UiTheme.PAD_S), formX, textY,
                    error != null ? UiTheme.DANGER : UiTheme.TEXT_MUTED);
        }
        if (field.unit() != null) {
            graphics.drawString(this.font, PickLists.text(field.unit()), fieldX + fieldW - UNIT_W + UiTheme.PAD_S,
                    textY, UiTheme.TEXT_MUTED);
        }
        if (field.kind() == FormField.Kind.COLOR && error == null) {
            int swatch = 0xFF000000 | Integer.parseInt(form.value(field).replace("#", ""), 16);
            graphics.fill(fieldX - 13, y + 2, fieldX - 3, y + 12, swatch);
            graphics.renderOutline(fieldX - 13, y + 2, 10, 10, UiTheme.CONTROL_BORDER);
        }
        boolean hovered = mouseX >= formX && mouseX < fieldX + fieldW && mouseY >= y && mouseY < y + UiTheme.BUTTON_H;
        if (!hovered) return;
        FormText explained = error != null ? error : field.hint();
        if (explained == null && field.kind() == FormField.Kind.TEXT && mouseX >= fieldX
                && this.font.width(form.value(field)) > fieldW - 2 * (SMALL_BUTTON_W + UiTheme.PAD_M)) {
            explained = FormText.literal(form.value(field));
        }
        if (explained != null) {
            setTooltipForNextRenderPass(this.font.split(PickLists.text(explained), 200));
        } else if (this.font.width(label) > fieldX - formX - UiTheme.PAD_S && field.holdsValue()) {
            setTooltipForNextRenderPass(label);
        }
    }

    private String clipped(Component text, int width) {
        String plain = text.getString();
        if (this.font.width(plain) <= width) return plain;
        return this.font.plainSubstrByWidth(plain, width - this.font.width("…")) + "…";
    }
}

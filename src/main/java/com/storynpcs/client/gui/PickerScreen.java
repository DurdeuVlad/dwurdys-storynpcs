package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.editor.form.EditorCatalog;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Chooses one entry of a list by searching for it. Text that matches no entry
 * but is a valid id can be used as it is, since a list never knows everything:
 * a mod or a file may come later.
 */
final class PickerScreen extends UiScreen implements ChildScreen {

    private static final int ENTRY_H = 22;
    private static final int LINE_H = 13;

    private final Screen parent;
    private final List<EditorCatalog.Entry> all;
    private final boolean canBeEmpty;
    private final boolean acceptsTyped;
    private final boolean plays;
    private final Consumer<String> onPick;
    private final SelectionModel<String> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();
    private String search = "";
    private SelectableList<EditorCatalog.Entry, String> list;
    private boolean nothingFound;
    private SoundInstance playing;

    /**
     * @param canBeEmpty offers "None"
     * @param acceptsTyped takes an id that is not in the list
     * @param plays the entries are sounds: a click plays, a second one chooses
     */
    PickerScreen(Component title, Screen parent, List<EditorCatalog.Entry> entries, String current,
                 boolean canBeEmpty, boolean acceptsTyped, boolean plays, Consumer<String> onPick) {
        super(title);
        this.parent = parent;
        this.all = entries;
        this.canBeEmpty = canBeEmpty;
        this.acceptsTyped = acceptsTyped;
        this.plays = plays;
        this.onPick = onPick;
        this.selection.setItems(entries.stream().map(EditorCatalog.Entry::id).toList());
        this.selection.select(current);
    }

    @Override
    public Screen parent() { return parent; }

    @Override
    protected void initContent() {
        EditBox box = new EditBox(this.font, contentLeft(), contentTop(), contentWidth(), UiTheme.BUTTON_H,
                Component.translatable("gui.storynpcs.npc_form.picker.search"));
        box.setMaxLength(512);
        box.setHint(Component.translatable("gui.storynpcs.npc_form.picker.search").withStyle(UiCompat.color(UiTheme.TEXT_MUTED)));
        box.setValue(search);
        box.setResponder(text -> {
            search = text;
            filter();
        });
        addRenderableWidget(box);
        setInitialFocus(box);

        int top = contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_S;
        // Sounds have no name beside their id, and options have no id worth showing: one line is enough.
        boolean named = acceptsTyped && all.stream().anyMatch(entry -> entry.id().contains(":") && !entry.id().endsWith(entry.label()));
        list = new SelectableList<>(contentLeft(), top, contentWidth(), contentBottom() - top, named ? ENTRY_H : LINE_H,
                EditorCatalog.Entry::id, entry -> Component.literal(entry.label()), selection, scroll);
        if (named) list.setDetailRenderer(entry -> Component.literal(entry.id()));
        list.setOnSelect(entry -> {
            if (plays) play(entry.id());
            else pick(entry.id());
        });
        list.setOnActivate(entry -> pick(entry.id()));
        addRenderableWidget(list);
        filter();

        if (plays) {
            addFooterAction(Component.translatable("gui.storynpcs.npc_form.picker.choose"), b -> {
                if (list.selectedRow() != null) pick(list.selectedRow().id());
            });
            setStatus(Component.translatable("gui.storynpcs.npc_form.picker.click_plays"));
        }
        if (canBeEmpty) {
            addFooterAction(Component.translatable("gui.storynpcs.npc_form.option.none"), b -> pick(""));
        }
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.back"), b -> onClose());
    }

    private void filter() {
        String[] words = search.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<EditorCatalog.Entry> found = new ArrayList<>();
        for (EditorCatalog.Entry entry : all) {
            String text = (entry.label() + " " + entry.id()).toLowerCase(Locale.ROOT);
            boolean matches = true;
            for (String word : words) matches &= text.contains(word);
            if (matches) found.add(entry.label().isBlank()
                    ? new EditorCatalog.Entry(entry.id(), entry.id().substring(entry.id().indexOf(':') + 1)) : entry);
        }
        String typed = search.trim();
        if (acceptsTyped && typed.contains(":") && ResourceLocation.tryParse(typed) != null
                && all.stream().noneMatch(entry -> entry.id().equals(typed))) {
            found.add(new EditorCatalog.Entry(typed,
                    Component.translatable("gui.storynpcs.npc_form.picker.use_typed").getString()));
        }
        nothingFound = found.isEmpty();
        list.setRows(found);
    }

    /** After typing, Enter takes the first match. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
        if (enter && getFocused() instanceof EditBox && !search.isBlank() && list.firstRow() != null) {
            pick(list.firstRow().id());
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void play(String id) {
        ResourceLocation sound = ResourceLocation.tryParse(id);
        if (sound == null) return;
        stop();
        playing = SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(sound), 1.0f);
        minecraft.getSoundManager().play(playing);
    }

    private void stop() {
        if (playing != null) minecraft.getSoundManager().stop(playing);
        playing = null;
    }

    private void pick(String id) {
        onPick.accept(id);
        onClose();
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (nothingFound) {
            int y = contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_XL;
            Component message = Component.translatable(all.isEmpty()
                    ? "gui.storynpcs.npc_form.picker.none_yet" : "gui.storynpcs.npc_form.picker.nothing_found");
            for (var line : this.font.split(message, contentWidth() - 2 * UiTheme.PAD_L)) {
                graphics.drawCenteredString(this.font, line, panelX + panelW / 2, y, UiTheme.TEXT_MUTED);
                y += this.font.lineHeight + 2;
            }
        }
    }

    @Override
    public void onClose() {
        stop();
        minecraft.setScreen(parent);
    }
}

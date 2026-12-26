package com.storynpcs.client.gui.animation;

import com.storynpcs.client.StoryNpcsClient;
import com.storynpcs.client.gui.ChildScreen;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.animation.AnimationLibrary;
import com.storynpcs.domain.animation.AnimationSampler;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.Playback;
import com.storynpcs.domain.animation.ReadyAnimations;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.editor.animation.AnimatorSession;
import com.storynpcs.editor.animation.FigureStage;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * All animations at a glance, each played by the NPC itself: to choose one for
 * it, or to change one or make a new one.
 */
public final class AnimationsScreen extends UiScreen implements ChildScreen {

    private static final int MIN_CELL_W = 62;
    private static final int CELL_H = 80;
    private static final int GAP = 3;
    private static final int NAME_H = 13;
    private static final int SCROLLBAR_W = 3;
    private static final int DOUBLE_CLICK_MS = 300;
    /** An animation that ends is shown again after this many ticks. */
    private static final int PAUSE = 20;

    /** One picture; the one without an animation stands for "none". */
    private record Cell(NpcAnimation animation, boolean own) {
        NamespacedId id() { return animation == null ? null : animation.getId(); }
    }

    private final Screen parent;
    private final NpcDefinition look;
    private final Consumer<String> onPick;
    private final boolean canBeEmpty;
    private final FigureStage stage = new FigureStage();
    private final AnimationFrame frame = new AnimationFrame();
    private final ScrollState scroll = new ScrollState();
    private final long openedMs = Util.getMillis();
    private FigureView figure;
    private List<Cell> cells = List.of();
    private NamespacedId selected;
    private int columns = 1;
    private int cellW = MIN_CELL_W;
    private long clickedMs;

    /**
     * Shows and changes animations.
     * @param parent where to go back to, or null for the game
     * @param look   the NPC to show them on, or null
     */
    public AnimationsScreen(Screen parent, NpcDefinition look) { this(parent, look, "", false, null); }

    private AnimationsScreen(Screen parent, NpcDefinition look, String current, boolean canBeEmpty,
                             Consumer<String> onPick) {
        super(Component.translatable("gui.storynpcs.animations.title"));
        this.parent = parent;
        this.look = look;
        this.canBeEmpty = canBeEmpty;
        this.onPick = onPick;
        this.selected = current.isEmpty() ? null : NamespacedId.of(current);
    }

    /** Lets the author choose an animation; {@code onPick} gets its id, or "" for none. */
    public static AnimationsScreen choose(Screen parent, NpcDefinition look, String current, boolean canBeEmpty,
                                          Consumer<String> onPick) {
        return new AnimationsScreen(parent, look, current, canBeEmpty, onPick);
    }

    @Override
    public Screen parent() { return parent; }

    void select(NamespacedId id) { selected = id; }

    // ---- layout ----

    @Override
    protected void initContent() {
        if (figure == null) figure = new FigureView(look);
        int room = contentWidth() - SCROLLBAR_W;
        columns = Math.max(1, room / (MIN_CELL_W + GAP));
        cellW = room / columns - GAP;
        refresh();
        for (int i = 0; i < cells.size(); i++) {
            if (selected != null && selected.equals(cells.get(i).id())) show(i);
        }
        if (onPick != null) addFooterAction(Component.translatable("gui.storynpcs.animations.use"), b -> use());
        addFooterAction(Component.translatable("gui.storynpcs.animations.edit"), b -> edit());
        addFooterAction(Component.translatable("gui.storynpcs.animations.new"), b -> create());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.back"), b -> onClose());
    }

    @Override
    protected void postInit() { selectionChanged(); }

    /** Reads the animations again, because somebody changed one. */
    public void refresh() {
        List<Cell> all = new ArrayList<>();
        if (canBeEmpty) all.add(new Cell(null, false));
        AnimationLibrary library = StoryNpcsClient.animations();
        if (library != null) {
            for (NpcAnimation own : library.own()) all.add(new Cell(own, true));
            for (NpcAnimation ready : ReadyAnimations.list()) {
                if (!library.isOwn(ready.getId())) all.add(new Cell(ready, false));
            }
        }
        cells = all;
        scroll.setViewportSize(Math.max(1, (contentBottom() - contentTop() + GAP) / (CELL_H + GAP)));
        scroll.setContentSize((cells.size() + columns - 1) / columns);
    }

    private Cell chosen() {
        for (Cell cell : cells) {
            if (selected == null ? cell.id() == null : selected.equals(cell.id())) return cell;
        }
        return null;
    }

    private void selectionChanged() {
        Cell cell = chosen();
        int edit = onPick == null ? 0 : 1;
        footerButtons().get(edit).active = cell != null && cell.animation() != null;
        if (onPick != null) footerButtons().get(0).active = cell != null;
        setStatus(cell == null || cell.animation() == null ? null : Component.translatable(
                cell.own() ? "gui.storynpcs.animations.own" : "gui.storynpcs.animations.ready"));
    }

    // ---- what the buttons do ----

    private void use() {
        if (onPick == null || chosen() == null) return;
        onPick.accept(selected == null ? "" : selected.toString());
        onClose();
    }

    /** One that comes with the mod stays as it is; the author gets a copy. */
    private void edit() {
        Cell cell = chosen();
        if (cell == null || cell.animation() == null) return;
        minecraft.setScreen(cell.own() ? editor(cell.id()) : new AnimatorScreen(this, look,
                AnimatorSession.create(namespace(), Component.translatable("gui.storynpcs.animations.copy_name",
                        cell.animation().label()).getString(), cell.animation()), true));
    }

    private void create() {
        minecraft.setScreen(new AnimatorScreen(this, look, AnimatorSession.create(namespace(),
                Component.translatable("gui.storynpcs.animations.new_name").getString(), null), false));
    }

    private String namespace() {
        return look == null || look.getId() == null ? "storynpcs" : look.getId().getNamespace();
    }

    /** The editor for an animation of this world. */
    public Screen editor(NamespacedId id) {
        selected = id;
        AnimationLibrary library = StoryNpcsClient.animations();
        return new AnimatorScreen(this, look, AnimatorSession.edit(library.get(id), library.revision(id)), false);
    }

    // ---- input ----

    private int cellAt(double mouseX, double mouseY) {
        double x = mouseX - contentLeft();
        double y = mouseY - contentTop();
        if (x < 0 || y < 0 || x % (cellW + GAP) >= cellW || y % (CELL_H + GAP) >= CELL_H) return -1;
        int column = (int) x / (cellW + GAP);
        int row = (int) y / (CELL_H + GAP);
        int index = (row + scroll.offset()) * columns + column;
        return column < columns && row < scroll.viewportSize() && index < cells.size() ? index : -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        int index = cellAt(mouseX, mouseY);
        if (index < 0 || button != 0) return super.mouseClicked(event, doubleClick);
        boolean again = java.util.Objects.equals(selected, cells.get(index).id())
                && Util.getMillis() - clickedMs < DOUBLE_CLICK_MS;
        clickedMs = Util.getMillis();
        selected = cells.get(index).id();
        selectionChanged();
        if (again) open();
        return true;
    }

    private void open() {
        if (onPick != null) use();
        else edit();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return scroll.wheel(scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        int step = switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> -1;
            case GLFW.GLFW_KEY_RIGHT -> 1;
            case GLFW.GLFW_KEY_UP -> -columns;
            case GLFW.GLFW_KEY_DOWN -> columns;
            default -> 0;
        };
        if (step != 0 && !cells.isEmpty()) {
            int index = Math.max(0, Math.min(cells.size() - 1, cells.indexOf(chosen()) + step));
            selected = cells.get(index).id();
            show(index);
            selectionChanged();
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && getFocused() == null) {
            open();
            return true;
        }
        return super.keyPressed(event);
    }

    private void show(int index) {
        int row = index / columns;
        if (row < scroll.offset()) scroll.scrollTo(row);
        if (row >= scroll.offset() + scroll.viewportSize()) scroll.scrollTo(row - scroll.viewportSize() + 1);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    // ---- drawing ----

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int hovered = cellAt(mouseX, mouseY);
        double ticks = (Util.getMillis() - openedMs) / 50.0;
        int first = scroll.offset() * columns;
        int last = Math.min(cells.size(), first + scroll.viewportSize() * columns);
        for (int i = first; i < last; i++) {
            int x = contentLeft() + (i % columns) * (cellW + GAP);
            int y = contentTop() + (i / columns - scroll.offset()) * (CELL_H + GAP);
            drawCell(graphics, cells.get(i), x, y, mouseX, mouseY, i == hovered, ticks);
        }
        if (scroll.scrollable()) {
            int height = contentBottom() - contentTop();
            int thumb = Math.max(8, height * scroll.viewportSize() / scroll.contentSize());
            int y = contentTop() + (height - thumb) * scroll.offset() / scroll.maxOffset();
            graphics.fill(contentRight() - SCROLLBAR_W, contentTop(), contentRight(), contentBottom(), UiTheme.FIELD_BG);
            graphics.fill(contentRight() - SCROLLBAR_W, y, contentRight(), y + thumb, UiTheme.CONTROL_BORDER);
        }
    }

    private void drawCell(GuiGraphicsExtractor graphics, Cell cell, int x, int y, int mouseX, int mouseY, boolean hovered,
                          double ticks) {
        boolean chosen = cell == chosen();
        graphics.fill(x, y, x + cellW, y + CELL_H, chosen ? UiTheme.CONTROL_CHOSEN : UiTheme.FIELD_BG);
        play(cell.animation(), ticks);
        stage.place(x + cellW / 2f, y + CELL_H - NAME_H - 5, (CELL_H - NAME_H) / 2.5f);
        figure.draw(graphics, stage, frame, x + 1, y + 1, x + cellW - 1, y + CELL_H - NAME_H);
        graphics.outline(x, y, cellW, CELL_H, chosen ? UiTheme.ACCENT
                : hovered ? UiTheme.CONTROL_BORDER : UiTheme.BORDER);
        String name = cell.animation() == null ? Component.translatable("gui.storynpcs.npc_form.option.none").getString()
                : cell.animation().label();
        String fitting = this.font.plainSubstrByWidth(name, cellW - 2);
        graphics.centeredText(this.font, fitting, x + cellW / 2, y + CELL_H - NAME_H + 2,
                cell.own() ? UiTheme.ACCENT : UiTheme.TEXT);
        if (hovered && !fitting.equals(name)) {
            graphics.setTooltipForNextFrame(this.font, Component.literal(name), mouseX, mouseY);
        };
    }

    private void play(NpcAnimation animation, double ticks) {
        if (animation == null) {
            AnimationSampler.still(new NpcAnimation(), 0, frame);
            return;
        }
        boolean repeats = animation.getPlayback() == Playback.REPEAT;
        double time = repeats ? ticks : ticks % (animation.length() + PAUSE);
        AnimationSampler.sample(animation, time, animation.getPlayback(), frame);
    }
}

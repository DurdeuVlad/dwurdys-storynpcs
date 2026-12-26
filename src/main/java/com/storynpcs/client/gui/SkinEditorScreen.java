package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.render.NpcSkins;
import com.storynpcs.client.render.PaintedSkins;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.DisplayProjection;
import com.storynpcs.domain.npc.DisplayProjectionResolver;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcVariant;
import com.storynpcs.domain.skin.SkinPng;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.npc.NpcEditSession;
import com.storynpcs.editor.skin.SkinCanvas;
import com.storynpcs.editor.skin.SkinCanvas.Stroke;
import com.storynpcs.editor.skin.SkinCanvas.Tool;
import com.storynpcs.editor.skin.SkinPart;
import com.storynpcs.editor.skin.SkinShape;
import com.storynpcs.editor.skin.SkinShape.Layer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Paints the skin of an NPC on the model itself: tools on the left, the figure
 * in the middle, colors on the right. It starts from whatever the NPC wears,
 * and the result is saved together with the NPC.
 */
public class SkinEditorScreen extends UiScreen implements SkinView.Host {

    private static final int TOOLS_W = 80;
    private static final int COLORS_W = 90;
    private static final int LINE_H = 16;
    private static final int SIZES = 4;
    private static final int RECENT = 8;

    private final NpcEditSession session;
    private final SkinView view = new SkinView(this);
    private final BodyPartSwitch parts = new BodyPartSwitch();
    private final ColorPicker colors = new ColorPicker(0xB03A2E, this::colorChosen);
    private final List<Integer> recent = new ArrayList<>();
    private EditBox hex;
    private Tool tool = Tool.BRUSH;
    private Layer layer = Layer.ALL;
    private int size = 1;
    private boolean mirrored;
    private boolean rough;
    /** A painted skin that the server still has to send, to start from; null when there is none. */
    private NamespacedId awaited;
    /** Whether the awaited skin is what the NPC wears, not one that was picked to replace it. */
    private boolean awaitedIsWorn;
    private boolean syncingHex;

    public SkinEditorScreen(NpcEditSession session) {
        super(Component.translatable("gui.storynpcs.skin.title", session.npc().getDisplay().getName()));
        this.session = session;
        if (!session.wearsPainting()) {
            startFromWorn();
        } else if (session.npc().getDisplay().getVariant() == NpcVariant.ALEX && !session.skin().slim()) {
            // The body was changed after it was painted.
            session.skin().setSlim(true);
            session.painted();
        }
        if (session.skin() != null && awaited == null) opened();
    }

    // ---- where the picture comes from ----

    private void startFromWorn() {
        DisplayProjection worn = DisplayProjectionResolver.resolve(session.npc().getDisplay());
        if (worn.skinPainted() != null) {
            await(worn.skinPainted(), true);
            return;
        }
        NpcSkins.Skin skin = NpcSkins.of(worn);
        session.openPainting(asWorn(NpcSkins.canvas(skin)), false);
    }

    /** With the arms that the NPC has now. */
    private SkinCanvas asWorn(SkinCanvas picture) {
        return session.npc().getDisplay().getVariant() == NpcVariant.ALEX ? picture.withArms(true) : picture;
    }

    private void await(NamespacedId painted, boolean worn) {
        awaited = painted;
        awaitedIsWorn = worn;
        arrive();
    }

    /** Opens the awaited skin once the server has answered. */
    private void arrive() {
        if (!PaintedSkins.isAnswered(awaited)) return;
        SkinCanvas picture = NpcSkins.canvas(NpcSkins.painted(awaited));
        boolean own = awaited.equals(session.npc().getId());
        awaited = null;
        if (awaitedIsWorn) {
            // Painting on a skin that others wear too makes a new one for this NPC.
            session.openPainting(asWorn(picture), own);
            opened();
        } else {
            use(picture);
        }
    }

    private void opened() {
        PaintedSkins.showDraft(session.npc().getId(), session.skin());
        showColors();
        if (minecraft != null) rebuildWidgets();
    }

    /** Goes on with another picture, as a change of the NPC. */
    private void use(SkinCanvas picture) {
        session.skin().replace(picture);
        painted();
        opened();
    }

    private void openStartFrom() {
        EditorCatalog catalog = session.form().catalog();
        List<EditorCatalog.Entry> entries = new ArrayList<>(PickLists.entries(FormField.Source.SKIN, catalog));
        entries.addAll(PickLists.entries(FormField.Source.TEXTURE, catalog));
        minecraft.setScreen(new PickerScreen(Component.translatable("gui.storynpcs.skin.start_from"), this, entries,
                "", false, false, false, this::startFrom));
    }

    private void startFrom(String id) {
        if (!id.endsWith(".png")) {
            NamespacedId.parse(id).ifPresent(painted -> await(painted, false));
            return;
        }
        use(NpcSkins.canvas(NpcSkins.file(new ResourceLocation(id))));
    }

    /** A skin file from the computer, dropped onto the window. */
    @Override
    public void onFilesDrop(List<Path> files) {
        if (awaited != null || files.isEmpty()) return;
        view.release();
        try {
            if (Files.size(files.get(0)) > SkinPng.MAX_BYTES) throw new IOException("the file is too large");
            use(PaintedSkins.read(Files.readAllBytes(files.get(0))));
        } catch (IOException e) {
            echo(Component.translatable("gui.storynpcs.skin.bad_file", e.getMessage())
                    .withStyle(UiCompat.color(UiTheme.DANGER)), 8000);
        }
    }

    // ---- what the figure asks for ----

    @Override public SkinCanvas canvas() { return awaited != null ? null : session.skin(); }
    @Override public ResourceLocation texture() { return PaintedSkins.draftTexture(); }
    @Override public SkinShape shape() { return SkinShape.of(session.skin().slim()); }
    @Override public Layer layer() { return layer; }
    @Override public Set<SkinPart> shownParts() { return parts.shown(); }

    @Override
    public Stroke stroke() {
        return new Stroke(tool, colors.color(), size, mirrored, rough, hasShiftDown());
    }

    @Override
    public void picked(int color) {
        colors.setColor(color);
        showHex();
        choose(Tool.BRUSH);
    }

    @Override
    public void painted() {
        setBody();
        session.painted();
        refreshStatus();
    }

    @Override
    public void strokeEnded() {
        if (tool == Tool.BRUSH || tool == Tool.FILL) {
            recent.remove((Integer) colors.color());
            recent.add(0, colors.color());
            if (recent.size() > RECENT) recent.remove(RECENT);
        }
        showColors();
        refreshButtons();
    }

    /** The body has the arms that the skin was made for. */
    private void setBody() {
        NpcDisplay display = session.npc().getDisplay();
        boolean slim = session.skin().slim();
        if (display.getVariant() == (slim ? NpcVariant.HUMANOID : NpcVariant.ALEX)) {
            display.setVariant(slim ? NpcVariant.ALEX : NpcVariant.HUMANOID);
        }
    }

    // ---- layout ----

    @Override
    protected void initContent() {
        view.release();
        int left = contentLeft();
        int y = contentTop();
        toolButton(Tool.BRUSH, left, y, 0);
        toolButton(Tool.FILL, left, y, 1);
        toolButton(Tool.SHADE, left, y + LINE_H, 0);
        toolButton(Tool.ERASER, left, y + LINE_H, 1);
        y += 2 * LINE_H;
        option("pick", left, y, TOOLS_W, tool == Tool.PICK, () -> choose(Tool.PICK));
        y += LINE_H;
        int sizeW = (TOOLS_W - UiTheme.PAD_XS * (SIZES - 1)) / SIZES;
        for (int i = 1; i <= SIZES; i++) {
            int width = i;
            FlatButton button = addRenderableWidget(FlatButton.of(Component.literal(String.valueOf(i)),
                    left + (i - 1) * (sizeW + UiTheme.PAD_XS), y, sizeW, () -> {
                        size = width;
                        rebuildWidgets();
                    }).chosen(size == i));
            button.setTooltip(Tooltip.create(Component.translatable("gui.storynpcs.skin.size.hint")));
        }
        y += LINE_H;
        option("mirror", left, y, TOOLS_W, mirrored, () -> mirrored = !mirrored);
        y += LINE_H;
        option("rough", left, y, TOOLS_W, rough, () -> rough = !rough);
        y += LINE_H;
        NpcVariant body = session.npc().getDisplay().getVariant();
        if (body == NpcVariant.HUMANOID || body == NpcVariant.ALEX) {
            option("slim", left, y, TOOLS_W, canvas() != null && canvas().slim(), () -> {
                if (canvas() == null) return;
                canvas().setSlim(!canvas().slim());
                painted();
                refreshButtons();
            });
        }
        y += LINE_H + UiTheme.PAD_XS;
        parts.setPosition(left + (TOOLS_W - BodyPartSwitch.WIDTH) / 2, y);
        parts.setTooltip(Tooltip.create(Component.translatable("gui.storynpcs.skin.parts.hint")));
        addRenderableWidget(parts);

        int viewX = left + TOOLS_W + UiTheme.PAD_M;
        int colorsX = contentRight() - COLORS_W;
        int viewW = colorsX - UiTheme.PAD_M - viewX;
        int layerW = (viewW - 2 * UiTheme.PAD_XS) / 3;
        for (Layer one : Layer.values()) {
            option("layer." + one.name().toLowerCase(Locale.ROOT), viewX + one.ordinal() * (layerW + UiTheme.PAD_XS),
                    contentTop(), layerW, layer == one, () -> layer = one);
        }
        UiCompat.place(view, viewW, contentBottom() - contentTop() - LINE_H, viewX, contentTop() + LINE_H);
        addRenderableWidget(view);

        int startY = contentBottom() - UiTheme.BUTTON_H;
        option("start_from", colorsX, startY, COLORS_W, false, this::openStartFrom);
        int hexY = startY - LINE_H;
        UiCompat.place(colors, COLORS_W, Math.min(130, hexY - UiTheme.PAD_S - contentTop()), colorsX, contentTop());
        addRenderableWidget(colors);
        hex = new EditBox(this.font, colorsX, Math.min(hexY, contentTop() + colors.getHeight() + UiTheme.PAD_S),
                COLORS_W - LINE_H, UiTheme.BUTTON_H, Component.translatable("gui.storynpcs.skin.color"));
        hex.setMaxLength(7);
        hex.setResponder(this::hexTyped);
        addRenderableWidget(hex);
        showHex();

        addFooterAction(Component.translatable("gui.storynpcs.npc_form.dialog.undo"), b -> step(false));
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.dialog.redo"), b -> step(true));
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.save"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.back"), b -> onClose());
    }

    @Override
    protected void postInit() {
        refreshButtons();
        refreshStatus();
    }

    private void toolButton(Tool one, int x, int y, int column) {
        int width = (TOOLS_W - UiTheme.PAD_XS) / 2;
        option(one.name().toLowerCase(Locale.ROOT), x + column * (width + UiTheme.PAD_XS), y, width, tool == one,
                () -> choose(one));
    }

    private void option(String name, int x, int y, int width, boolean chosen, Runnable onPress) {
        String key = "gui.storynpcs.skin." + name;
        FlatButton button = FlatButton.of(Component.translatable(key), x, y, width, () -> {
            onPress.run();
            if (minecraft.screen == this) rebuildWidgets();
        }).chosen(chosen);
        button.setTooltip(Tooltip.create(Component.translatable(key + ".hint")));
        addRenderableWidget(button);
    }

    private void choose(Tool one) {
        tool = one;
        rebuildWidgets();
    }

    // ---- colors ----

    private void colorChosen(int color) {
        showHex();
        if (tool != Tool.BRUSH && tool != Tool.FILL) choose(Tool.BRUSH);
    }

    private void showHex() {
        if (hex == null) return;
        syncingHex = true;
        hex.setValue(String.format(Locale.ROOT, "#%06X", colors.color()));
        hex.setTextColor(UiTheme.TEXT);
        syncingHex = false;
    }

    private void hexTyped(String text) {
        if (syncingHex) return;
        boolean valid = text.matches("#?[0-9a-fA-F]{6}");
        hex.setTextColor(valid ? UiTheme.TEXT : UiTheme.DANGER);
        if (valid) colors.setColor(Integer.parseInt(text.replace("#", ""), 16));
    }

    /** What was used last comes first, then the colors of the skin. */
    private void showColors() {
        if (session.skin() == null) return;
        List<Integer> shown = new ArrayList<>(recent);
        for (int color : session.skin().mainColors(ColorPicker.swatchCount(), shape())) {
            if (shown.size() < ColorPicker.swatchCount() && !shown.contains(color)) shown.add(color);
        }
        colors.setSwatches(shown);
    }

    // ---- input ----

    private void step(boolean forward) {
        if (canvas() == null) return;
        view.release();
        int before = canvas().version();
        if (forward) canvas().redo();
        else canvas().undo();
        if (canvas().version() == before) return;
        painted();
        showColors();
        rebuildWidgets();
    }

    private void refreshButtons() {
        if (footerButtons().isEmpty()) return;
        view.active = canvas() != null;
        footerButtons().get(0).active = canvas() != null && canvas().canUndo();
        footerButtons().get(1).active = canvas() != null && canvas().canRedo();
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        // The game only passes on what the left button drags.
        if (view.isHeld()) return view.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (view.isHeld()) view.mouseReleased(mouseX, mouseY, button);
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (hasControlDown()) {
            switch (keyCode) {
                case GLFW.GLFW_KEY_S -> save();
                case GLFW.GLFW_KEY_Z -> step(hasShiftDown());
                case GLFW.GLFW_KEY_Y -> step(true);
                default -> { return super.keyPressed(keyCode, scanCode, modifiers); }
            }
            return true;
        }
        if (getFocused() != hex) {
            Tool wanted = switch (keyCode) {
                case GLFW.GLFW_KEY_B -> Tool.BRUSH;
                case GLFW.GLFW_KEY_F -> Tool.FILL;
                case GLFW.GLFW_KEY_S -> Tool.SHADE;
                case GLFW.GLFW_KEY_E -> Tool.ERASER;
                case GLFW.GLFW_KEY_P -> Tool.PICK;
                default -> null;
            };
            if (wanted != null) {
                choose(wanted);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void save() {
        view.release();
        if (awaited != null) return;
        if (!session.form().problems().isEmpty()) {
            // The NPC editor shows which row it is.
            echo(Component.translatable("gui.storynpcs.skin.fix_first").withStyle(UiCompat.color(UiTheme.DANGER)), 6000);
            return;
        }
        overrideStatus(Component.translatable("gui.storynpcs.npc_form.saving").withStyle(UiCompat.color(UiTheme.ACCENT)));
        NpcEditorScreen.send(session);
    }

    public void onSaveResult(UUID requestId, boolean success, String message, long revision) {
        if (!session.onResult(requestId, success, revision)) return;
        refreshStatus();
        echo(success ? Component.translatable("gui.storynpcs.npc_form.saved").withStyle(UiCompat.color(UiTheme.SUCCESS))
                : Component.literal(message).withStyle(UiCompat.color(UiTheme.DANGER)), success ? 3000 : 10_000);
    }

    private void refreshStatus() {
        setStatus(awaited != null ? Component.translatable("gui.storynpcs.skin.loading")
                : session.isDirty() ? Component.translatable("gui.storynpcs.npc_form.unsaved").withStyle(UiCompat.color(UiTheme.WARNING))
                : Component.translatable("gui.storynpcs.skin.help"));
    }

    @Override
    public void tick() {
        if (awaited == null) return;
        arrive();
        if (awaited == null) refreshStatus();
    }

    /** Back to the NPC; the painting stays open there until the NPC is saved or closed. */
    @Override
    public void onClose() {
        view.release();
        minecraft.setScreen(new NpcEditorScreen(session).openedFrom(openedFrom()));
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = hex.getX() + hex.getWidth() + UiTheme.PAD_XS;
        graphics.fill(x, hex.getY(), contentRight(), hex.getY() + UiTheme.BUTTON_H, 0xFF000000 | colors.color());
        graphics.renderOutline(x, hex.getY(), contentRight() - x, UiTheme.BUTTON_H, UiTheme.CONTROL_BORDER);
    }
}

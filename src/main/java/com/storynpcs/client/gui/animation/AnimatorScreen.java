package com.storynpcs.client.gui.animation;

import com.storynpcs.client.StoryNpcsClient;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.client.gui.ChildScreen;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.domain.animation.AnimatedPart;
import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.animation.AnimationLibrary;
import com.storynpcs.domain.animation.AnimationSampler;
import com.storynpcs.domain.animation.NpcAnimation;
import com.storynpcs.domain.animation.Pace;
import com.storynpcs.domain.animation.Playback;
import com.storynpcs.domain.animation.Turn;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.editor.animation.AnimatorSession;
import com.storynpcs.editor.animation.FigureStage;
import com.storynpcs.network.ServerboundAnimationSavePayload;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Makes an animation like stop motion with a puppet: pose the figure, add the
 * next pose, press Play. The game fills in the movement between the poses.
 */
public final class AnimatorScreen extends UiScreen implements ChildScreen, AnimatorStage.Choice {

    private static final int STAGE_W = 172;
    private static final int NAME_W = 150;
    private static final int AGAIN_MS = 5000;
    /** Ticks per click on plus or minus, and with shift. */
    private static final int TIME_STEP = 2;
    private static final int BIG_TIME_STEP = 20;
    private static final int ROW = UiTheme.BUTTON_H + UiTheme.PAD_XS;

    private final AnimationsScreen parent;
    private final NpcDefinition look;
    private final AnimatorSession session;
    private final boolean copied;
    private final FigureStage stage = new FigureStage();
    private final AnimationFrame playedFrame = new AnimationFrame();
    private FigureView figure;
    private AnimatorStage view;
    private PoseStrip strip;
    private AnimatedPart part = AnimatedPart.RIGHT_ARM;
    private boolean moves;
    /** Start of the playing animation, or 0 while it stands still. */
    private long playingSince;
    private long closeArmedUntilMs;
    private long deleteArmedUntilMs;
    private int posedShown;
    private int timeLabelX, timeLabelY;
    private int holdLabelY = -1;
    private int paceLabelX;

    /** @param copied the animation started out as a copy of one that comes with the mod */
    AnimatorScreen(AnimationsScreen parent, NpcDefinition look, AnimatorSession session, boolean copied) {
        super(Component.translatable("gui.storynpcs.animator.title"));
        this.parent = parent;
        this.look = look;
        this.session = session;
        this.copied = copied;
    }

    @Override protected boolean showsTitle() { return false; }
    @Override public Screen parent() { return parent; }

    // ---- layout ----

    @Override
    protected void initContent() {
        if (figure == null) figure = new FigureView(look);
        posedShown = posed();
        boolean all = StoryNpcsClientConfig.EDITOR_SHOWS_ALL.get();
        int stripY = contentBottom() - PoseStrip.HEIGHT;
        int detailY = stripY - UiTheme.PAD_XS - UiTheme.BUTTON_H;
        int controlsY = all ? detailY - ROW : detailY;
        int stageBottom = controlsY - UiTheme.PAD_S;
        int rightX = contentLeft() + STAGE_W + UiTheme.PAD_M;

        addName();
        view = new AnimatorStage(contentLeft(), contentTop(), STAGE_W, stageBottom - contentTop(),
                session, figure, stage, this);
        addRenderableWidget(view);
        addPart(rightX, contentTop(), contentRight() - rightX);
        addPlaying(contentLeft(), controlsY);
        addTiming(rightX, controlsY, all);
        holdLabelY = all ? detailY : -1;
        if (all) addDetails(detailY);
        strip = new PoseStrip(contentLeft(), stripY, contentWidth(), session, figure, () -> {
            stopPlaying();
            changed();
            strip.follow();
            later = this::rebuildWidgets; // the drag that moves a pose goes on
        });
        addRenderableWidget(strip);

        if (!session.isNew()) {
            addFooterAction(Component.translatable("gui.storynpcs.animator.delete"), b -> delete());
        }
        addFooterAction(Component.translatable("gui.storynpcs.animator.undo"), b -> undo());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.save"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.back"), b -> onClose());
    }

    @Override
    protected void postInit() { refreshStatus(); }

    /** The name takes the place of the title, as in a document. */
    private void addName() {
        EditBox name = new EditBox(this.font, panelX + (panelW - NAME_W) / 2, panelY + 2, NAME_W, UiTheme.BUTTON_H,
                Component.translatable("gui.storynpcs.animator.name"));
        name.setMaxLength(NpcAnimation.MAX_NAME);
        name.setValue(session.animation().getName());
        name.setHint(Component.translatable("gui.storynpcs.animator.name").withColor(UiTheme.TEXT_MUTED));
        name.setResponder(text -> {
            session.rename(text);
            changed();
        });
        addRenderableWidget(name);
    }

    /** What to turn, and by how much. */
    private void addPart(int x, int y, int width) {
        AnimatedPart[] parts = {AnimatedPart.HEAD, AnimatedPart.BODY, AnimatedPart.WHOLE, null,
                AnimatedPart.RIGHT_ARM, AnimatedPart.LEFT_ARM, AnimatedPart.RIGHT_LEG, AnimatedPart.LEFT_LEG};
        int chipW = (width - 3 * UiTheme.PAD_XS) / 4;
        for (int i = 0; i < parts.length; i++) {
            AnimatedPart one = parts[i];
            addRenderableWidget(chip(one, x + (i % 4) * (chipW + UiTheme.PAD_XS), y + (i / 4) * ROW, chipW));
        }
        int barY = y + 2 * ROW + UiTheme.PAD_XS;
        for (int axis = 0; axis < 3; axis++) {
            addRenderableWidget(moves ? moveBar(axis, x, barY, width) : turnBar(axis, x, barY, width));
            barY += ROW;
        }
        int half = (width - UiTheme.PAD_XS) / 2;
        FlatButton natural = button("gui.storynpcs.animator.natural", x, barY, half, () -> {
            session.release(part);
            changed();
            rebuildWidgets();
        });
        natural.active = session.animation().uses(part);
        button("gui.storynpcs.animator.mirror", x + half + UiTheme.PAD_XS, barY, half, () -> {
            session.mirror();
            changed();
        });
    }

    /** @param one the part it chooses; null for moving the whole figure */
    private FlatButton chip(AnimatedPart one, int x, int y, int width) {
        String key = "gui.storynpcs.animator.part." + (one == null ? "move" : one.wire());
        boolean used = one == null ? usesMove() : session.animation().getPoses().stream()
                .anyMatch(pose -> pose.getParts().containsKey(one));
        Component label = Component.translatable(key);
        FlatButton chip = FlatButton.of(used ? Component.literal("• ").append(label) : label, x, y, width, () -> {
            stopPlaying();
            part = one == null ? AnimatedPart.WHOLE : one;
            moves = one == null;
            session.settle();
            rebuildWidgets();
        }).chosen(one == null ? moves : !moves && one == part);
        chip.setTooltip(Tooltip.create(Component.translatable(key + ".hint")));
        return chip;
    }

    private boolean usesMove() {
        return session.animation().getPoses().stream().anyMatch(pose -> pose.getMove() != null);
    }

    /** Forward, to the side and around are the same way on both sides of the body, whatever the model says. */
    private float sign(int axis) {
        if (axis == 0) return part.isLimb() ? -1 : 1;
        return part == AnimatedPart.LEFT_ARM || part == AnimatedPart.LEFT_LEG ? -1 : 1;
    }

    private TurnBar turnBar(int axis, int x, int y, int width) {
        String[] names = {"forward", "around", part.isLimb() ? "outward" : "sideways"};
        float sign = sign(axis);
        return new TurnBar(x, y, width, Component.translatable("gui.storynpcs.animator.turn." + names[axis]),
                part == AnimatedPart.WHOLE ? 360 : 180, "°",
                () -> session.pose().turnOf(part).get(axis) * sign, degrees -> {
                    stopPlaying();
                    session.turn(part, session.pose().turnOf(part).with(axis, degrees * sign));
                    changed();
                }, this::barReleased);
    }

    private TurnBar moveBar(int axis, int x, int y, int width) {
        String[] names = {"left", "up", "forward"};
        return new TurnBar(x, y, width, Component.translatable("gui.storynpcs.animator.move." + names[axis]),
                NpcAnimation.MAX_MOVE / 2, " px", () -> moved().get(axis), pixels -> {
                    stopPlaying();
                    session.move(moved().with(axis, pixels));
                    changed();
                }, this::barReleased);
    }

    private void barReleased() { session.settle(); }

    private Turn moved() { return session.pose().getMove() == null ? Turn.NONE : session.pose().getMove(); }

    private void addPlaying(int x, int y) {
        int playW = 46;
        FlatButton play = button(playingSince > 0 ? "gui.storynpcs.animator.stop" : "gui.storynpcs.animator.play",
                x, y, playW, this::playOrStop);
        play.chosen(playingSince > 0);
        int each = (STAGE_W - playW - 3 * UiTheme.PAD_XS) / 3;
        for (Playback playback : Playback.values()) {
            button("gui.storynpcs.animator.playback." + playback.wire(),
                    x + playW + UiTheme.PAD_XS + playback.ordinal() * (each + UiTheme.PAD_XS), y, each, () -> {
                        session.setPlayback(playback);
                        changed();
                        rebuildWidgets();
                    }).chosen(session.animation().getPlayback() == playback);
        }
    }

    private void addTiming(int x, int y, boolean all) {
        FlatButton details = button("gui.storynpcs.npc_form.show_all", contentRight() - 26, y, 26, () -> {
            StoryNpcsClientConfig.EDITOR_SHOWS_ALL.set(!all);
            StoryNpcsClientConfig.EDITOR_SHOWS_ALL.save();
            rebuildWidgets();
        });
        details.chosen(all);
        timeLabelX = x;
        timeLabelY = y;
        addTime(contentRight() - 26 - UiTheme.PAD_S, y, () -> session.pose().getTicks(), session::setTicks);
    }

    private void addDetails(int y) {
        int timeRight = contentLeft() + STAGE_W;
        addTime(timeRight, y, () -> session.pose().getHold(), session::setHold);
        paceLabelX = timeRight + UiTheme.PAD_M;
        int paceX = paceLabelX + 90;
        Pace pace = session.pose().getPace();
        button("gui.storynpcs.animator.pace." + pace.wire(), paceX, y, contentRight() - paceX, () -> pace(1))
                .onRightClick(() -> pace(-1));
    }

    private void pace(int direction) {
        Pace[] all = Pace.values();
        session.setPace(all[Math.floorMod(session.pose().getPace().ordinal() + direction, all.length)]);
        changed();
        rebuildWidgets();
    }

    private static final int TIME_W = 36;

    /** Minus, the time in seconds, plus; ends at {@code right}. */
    private void addTime(int right, int y, IntSupplier read, IntConsumer write) {
        int side = UiTheme.BUTTON_H;
        int left = right - 2 * side - TIME_W;
        // A text widget starts at its left edge: keep the number in the middle between the buttons.
        StringWidget shown = new StringWidget(left + side, y, TIME_W, UiTheme.BUTTON_H, seconds(read.getAsInt()),
                this.font);
        Runnable center = () -> shown.setX(left + side + (TIME_W - this.font.width(shown.getMessage())) / 2);
        center.run();
        for (int direction = -1; direction <= 1; direction += 2) {
            int step = direction;
            FlatButton button = FlatButton.of(Component.literal(step < 0 ? "−" : "+"),
                    step < 0 ? left : right - side, y, side, () -> {
                        write.accept(read.getAsInt() + step * (minecraft.hasShiftDown() ? BIG_TIME_STEP : TIME_STEP));
                        shown.setMessage(seconds(read.getAsInt()));
                        center.run();
                        changed();
                    });
            button.setTooltip(Tooltip.create(Component.translatable("gui.storynpcs.animator.time.hint")));
            addRenderableWidget(button);
        }
        addRenderableWidget(shown);
    }

    private static Component seconds(int ticks) {
        return Component.literal(String.format(Locale.ROOT, "%.1f s", ticks / 20f));
    }

    private FlatButton button(String key, int x, int y, int width, Runnable onPress) {
        FlatButton button = FlatButton.of(Component.translatable(key), x, y, width, onPress);
        if (net.minecraft.locale.Language.getInstance().has(key + ".hint")) {
            button.setTooltip(Tooltip.create(Component.translatable(key + ".hint")));
        }
        addRenderableWidget(button);
        return button;
    }

    // ---- what is chosen, for the stage ----

    @Override public AnimatedPart part() { return part; }
    @Override public boolean moves() { return moves; }

    @Override
    public void choose(AnimatedPart chosen) {
        if (part == chosen && !moves) return;
        part = chosen;
        moves = false;
        later = this::rebuildWidgets;
    }

    /** Work that must wait until the click that asked for it has reached its widget. */
    private Runnable later;

    @Override
    public AnimationFrame played() { return playingSince > 0 ? playedFrame : null; }

    @Override
    public void changed() {
        closeArmedUntilMs = 0;
        // The dots and "let go" say which parts are posed. A drag goes on until it is let go.
        if (posed() != posedShown) later = this::rebuildWidgets;
        refreshStatus();
    }

    /** One bit for each part that some pose turns, and one for moving the figure. */
    private int posed() {
        int bits = usesMove() ? 1 << AnimatedPart.values().length : 0;
        for (AnimatedPart one : AnimatedPart.values()) {
            if (session.animation().uses(one)) bits |= 1 << one.ordinal();
        }
        return bits;
    }

    // ---- playing ----

    private void playOrStop() {
        playingSince = playingSince > 0 ? 0 : Util.getMillis();
        rebuildWidgets();
    }

    @Override
    public void stopPlaying() {
        if (playingSince == 0) return;
        playingSince = 0;
        later = this::rebuildWidgets;
    }

    private void play() {
        NpcAnimation animation = session.animation();
        double time = (Util.getMillis() - playingSince) / 50.0;
        // One that stays is shown for a second, or there would be no way to see that it ended.
        int rest = animation.getPlayback() == Playback.STAY ? 20 : AnimationSampler.CHANGE_TICKS;
        if (animation.getPlayback() != Playback.REPEAT && time > animation.length() + rest) {
            stopPlaying();
            return;
        }
        AnimationSampler.sample(animation, time, animation.getPlayback(), playedFrame);
    }

    // ---- saving ----

    private void refreshStatus() {
        if (footerButtons().isEmpty()) return;
        footerButtons().get(session.isNew() ? 0 : 1).active = session.canUndo();
        setStatus(session.isDirty() ? Component.translatable("gui.storynpcs.npc_form.unsaved").withColor(UiTheme.WARNING)
                : session.isNew() ? Component.translatable(copied ? "gui.storynpcs.animator.is_copy"
                        : "gui.storynpcs.animator.how") : null);
    }

    private void undo() {
        session.undo();
        changed();
        rebuildWidgets();
    }

    private void redo() {
        session.redo();
        changed();
        rebuildWidgets();
    }

    private void save() {
        if (session.isSaving()) return;
        if (session.animation().getName().isBlank()) {
            session.rename(Component.translatable("gui.storynpcs.animations.new_name").getString());
            rebuildWidgets();
        }
        AnimationLibrary library = StoryNpcsClient.animations();
        send(session.submit(id -> library != null && library.get(id) != null));
        overrideStatus(Component.translatable("gui.storynpcs.npc_form.saving").withColor(UiTheme.ACCENT));
    }

    /** NPCs may be using it, so this takes two clicks. */
    private void delete() {
        if (session.isSaving()) return;
        if (Util.getMillis() >= deleteArmedUntilMs) {
            deleteArmedUntilMs = Util.getMillis() + AGAIN_MS;
            echo(Component.translatable("gui.storynpcs.animator.delete_again").withColor(UiTheme.WARNING), AGAIN_MS);
            return;
        }
        send(session.submitDelete());
    }

    private static void send(AnimatorSession.Submission save) {
        ClientPacketDistributor.sendToServer(new ServerboundAnimationSavePayload(
                save.id(), save.json(), save.expectedRevision(), save.requestId()));
    }

    public void onSaveResult(UUID requestId, boolean success, String message, long revision) {
        switch (session.onResult(requestId, success, revision)) {
            case SAVED -> {
                parent.select(session.animation().getId());
                rebuildWidgets(); // there is something to delete now
                echo(Component.translatable("gui.storynpcs.npc_form.saved").withColor(UiTheme.SUCCESS), 3000);
            }
            case DELETED -> {
                parent.select(null);
                minecraft.setScreen(parent);
            }
            case REJECTED -> {
                refreshStatus();
                echo(Component.literal(message).withColor(UiTheme.DANGER), 10_000);
            }
            case NOT_OURS -> { }
        }
    }

    /** Unsaved work is only dropped by closing twice. */
    @Override
    public void onClose() {
        if (session.isDirty() && !session.isSaving() && Util.getMillis() >= closeArmedUntilMs) {
            closeArmedUntilMs = Util.getMillis() + AGAIN_MS;
            echo(Component.translatable("gui.storynpcs.npc_form.close_again").withColor(UiTheme.WARNING), AGAIN_MS);
            return;
        }
        minecraft.setScreen(parent);
    }

    // ---- input ----

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        boolean typing = getFocused() instanceof EditBox;
        if (event.hasControlDown() && !typing || event.hasControlDown() && keyCode == GLFW.GLFW_KEY_S) {
            switch (keyCode) {
                case GLFW.GLFW_KEY_S -> save();
                case GLFW.GLFW_KEY_Z -> {
                    if (event.hasShiftDown()) redo();
                    else undo();
                }
                case GLFW.GLFW_KEY_Y -> redo();
                case GLFW.GLFW_KEY_C -> session.copyPose();
                case GLFW.GLFW_KEY_V -> {
                    session.pastePose();
                    changed();
                    rebuildWidgets();
                }
                default -> { return super.keyPressed(event); }
            }
            return true;
        }
        if (!typing && keyCode == GLFW.GLFW_KEY_SPACE) {
            playOrStop();
            return true;
        }
        if (!typing && keyCode == GLFW.GLFW_KEY_DELETE) {
            session.deletePose();
            changed();
            rebuildWidgets();
            return true;
        }
        return super.keyPressed(event);
    }

    /** A click beside the name ends typing, so that the keys work again. */
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        boolean used = super.mouseClicked(event, doubleClick);
        if (getFocused() instanceof EditBox name && !name.isMouseOver(mouseX, mouseY)) setFocused(null);
        return used;
    }

    /** Vanilla passes on drags with the left button only. */
    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return event.button() != 0 ? view.mouseDragged(event, dragX, dragY)
                : super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean used = event.button() != 0 ? view.mouseReleased(event)
                : super.mouseReleased(event);
        if (later != null) {
            Runnable work = later;
            later = null;
            work.run();
        }
        return used;
    }

    // ---- drawing ----

    /** Where the window leaves room for it, a word on what one cannot see. */
    private void renderHelp(GuiGraphicsExtractor graphics) {
        int x = contentLeft() + STAGE_W + UiTheme.PAD_M;
        var lines = this.font.split(Component.translatable("gui.storynpcs.animator.help"), contentRight() - x);
        int step = this.font.lineHeight + 2;
        int y = timeLabelY - UiTheme.PAD_M - lines.size() * step;
        if (y < contentTop() + 6 * ROW + UiTheme.PAD_M) return;
        for (var line : lines) {
            graphics.text(this.font, line, x, y, UiTheme.TEXT_MUTED);
            y += step;
        }
    }

    @Override
    public void tick() {
        // The end of an animation, unlike a click, has no release to wait for.
        if (later != null && !isDragging()) {
            Runnable work = later;
            later = null;
            work.run();
        }
    }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (playingSince > 0) play();
        strip.showPlaying(playingSince == 0 ? -1 : AnimationSampler.poseAt(session.animation(),
                (Util.getMillis() - playingSince) / 50.0 % session.animation().length()));
        int text = (UiTheme.BUTTON_H - this.font.lineHeight) / 2 + 1;
        graphics.text(this.font, Component.translatable("gui.storynpcs.animator.ticks", session.poseIndex() + 1),
                timeLabelX, timeLabelY + text, UiTheme.TEXT_MUTED);
        renderHelp(graphics);
        if (holdLabelY >= 0) {
            graphics.text(this.font, Component.translatable("gui.storynpcs.animator.hold"), contentLeft(),
                    holdLabelY + text, UiTheme.TEXT_MUTED);
            graphics.text(this.font, Component.translatable("gui.storynpcs.animator.pace"), paceLabelX,
                    holdLabelY + text, UiTheme.TEXT_MUTED);
        }
    }
}

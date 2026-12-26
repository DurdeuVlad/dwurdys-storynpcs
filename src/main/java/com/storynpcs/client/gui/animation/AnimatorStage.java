package com.storynpcs.client.gui.animation;

import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.domain.animation.AnimatedPart;
import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.animation.AnimationPose;
import com.storynpcs.domain.animation.AnimationSampler;
import com.storynpcs.domain.animation.FigurePose;
import com.storynpcs.domain.animation.Turn;
import com.storynpcs.editor.animation.AnimatorSession;
import com.storynpcs.editor.animation.FigureStage;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;

/**
 * The figure that is being posed. Drag a part to turn it around its joint, or
 * drag beside the figure to look at it from another side.
 */
final class AnimatorStage extends AbstractWidget {

    /** Blocks that fit in the height: a standing figure with some room for raised arms and jumps. */
    private static final float ROOM = 2.7f;
    private static final int SNAP = 15;

    /** What the author works on, shared with the buttons beside the figure. */
    interface Choice {
        AnimatedPart part();
        /** Whether dragging moves the figure instead of turning it. */
        boolean moves();
        void choose(AnimatedPart part);
        void changed();
        /** The frame to show while the animation plays, or null while it is being changed. */
        AnimationFrame played();
        void stopPlaying();
    }

    private enum Drag { NONE, LOOK, TURN, MOVE }

    private final AnimatorSession session;
    private final FigureView figure;
    private final FigureStage stage;
    private final Choice choice;
    private final FigurePose pose = new FigurePose();
    private final AnimationFrame frame = new AnimationFrame();

    private Drag drag = Drag.NONE;
    private AnimationPose from;
    private Vector3f joint;
    private float turned;
    private double movedX, movedY;
    private boolean dragged;
    private AnimatedPart pressed;

    AnimatorStage(int x, int y, int width, int height, AnimatorSession session, FigureView figure, FigureStage stage,
                  Choice choice) {
        super(x, y, width, height, Component.translatable("gui.storynpcs.animator.stage"));
        this.session = session;
        this.figure = figure;
        this.stage = stage;
        this.choice = choice;
        float scale = height / ROOM;
        stage.place(x + width / 2f, y + height - scale * 0.2f, scale);
    }

    private void readPose() {
        AnimationSampler.still(session.animation(), session.poseIndex(), frame);
        pose.rest();
        pose.apply(frame);
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (!isMouseOver(mouseX, mouseY) || button > 2) return false;
        choice.stopPlaying();
        session.settle();
        readPose();
        dragged = false;
        turned = 0;
        movedX = movedY = 0;
        pressed = button == 0 ? stage.partAt(pose, mouseX, mouseY) : null;
        if (pressed == null) {
            drag = Drag.LOOK;
            return true;
        }
        if (choice.part() != AnimatedPart.WHOLE) choice.choose(pressed);
        drag = choice.moves() ? Drag.MOVE : Drag.TURN;
        from = session.pose().copy();
        joint = stage.joint(pose, choice.part());
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (drag == Drag.NONE) return false;
        dragged = true;
        switch (drag) {
            case LOOK -> stage.lookFurther(dragX, dragY);
            case TURN -> {
                turned += FigureStage.around(joint, mouseX - dragX, mouseY - dragY, mouseX, mouseY);
                float shown = net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? Math.round(turned / SNAP) * SNAP : turned;
                AnimatedPart part = choice.part();
                session.turn(part, FigurePose.turned(from, part, stage.turnInModel(shown), session.pose().turnOf(part)));
                choice.changed();
            }
            case MOVE -> {
                movedX += dragX;
                movedY += dragY;
                Turn way = stage.moveInModel(movedX, movedY);
                Turn start = from.getMove() == null ? Turn.NONE : from.getMove();
                session.move(new Turn(start.x() + way.x(), start.y() + way.y(), start.z() + way.z()));
                choice.changed();
            }
            default -> { }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (drag == Drag.NONE) return false;
        // While the whole figure is chosen, a drag takes all of it, but a click still chooses a part.
        if (!dragged && pressed != null) choice.choose(pressed);
        drag = Drag.NONE;
        session.settle();
        return true;
    }

    // ---- drawing ----

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int right = getX() + width;
        int bottom = getY() + height;
        graphics.fill(getX(), getY(), right, bottom, UiTheme.FIELD_BG);
        AnimationFrame played = choice.played();
        readPose();
        figure.draw(graphics, stage, played != null ? played : frame, getX() + 1, getY() + 1, right - 1, bottom - 1);
        if (played == null) {
            graphics.enableScissor(getX() + 1, getY() + 1, right - 1, bottom - 1);
            AnimatedPart under = drag == Drag.NONE && isMouseOver(mouseX, mouseY)
                    ? stage.partAt(pose, mouseX, mouseY) : null;
            if (under != null && under != choice.part()) outline(graphics, under, UiTheme.TEXT_MUTED);
            if (choice.part() != AnimatedPart.WHOLE) {
                outline(graphics, choice.part(), UiTheme.ACCENT);
            } else {
                for (int i = 0; i < AnimatedPart.LIMBS; i++) outline(graphics, AnimatedPart.values()[i], UiTheme.ACCENT);
            }
            Vector3f at = stage.joint(pose, choice.part());
            graphics.fill((int) at.x - 1, (int) at.y - 1, (int) at.x + 2, (int) at.y + 2, UiTheme.WARNING);
            graphics.disableScissor();
        }
        graphics.outline(getX(), getY(), width, height, UiTheme.BORDER);
    }

    private void outline(GuiGraphicsExtractor graphics, AnimatedPart part, int color) {
        Vector3f[] corners = stage.corners(pose, part);
        for (int i = 0; i < corners.length; i++) {
            for (int bit = 1; bit < corners.length; bit <<= 1) {
                if ((i & bit) == 0) line(graphics, corners[i], corners[i | bit], color);
            }
        }
    }

    private static void line(GuiGraphicsExtractor graphics, Vector3f from, Vector3f to, int color) {
        float length = (float) Math.hypot(to.x - from.x, to.y - from.y);
        if (length < 0.5f) return;
        var poses = graphics.pose();
        poses.pushMatrix();
        poses.translate(from.x, from.y);
        poses.rotate((float) Math.atan2(to.y - from.y, to.x - from.x));
        poses.scale(length, 0.6f);
        graphics.fill(0, 0, 1, 1, color);
        poses.popMatrix();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}

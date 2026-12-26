package com.storynpcs.client.gui.animation;

import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.animation.AnimationSampler;
import com.storynpcs.editor.animation.AnimatorSession;
import com.storynpcs.editor.animation.FigureStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * The poses of the animation in a row, like the frames of a film: click one to
 * work on it, drag it to another place, or add one at the end of the row.
 */
final class PoseStrip extends AbstractWidget {

    static final int HEIGHT = 42;
    private static final int CARD_W = 34;
    private static final int GAP = 2;
    private static final int CROSS = 9;

    private final AnimatorSession session;
    private final FigureView figure;
    private final Runnable onChange;
    private final FigureStage stage = new FigureStage();
    private final AnimationFrame frame = new AnimationFrame();
    private final ScrollState scroll = new ScrollState();

    PoseStrip(int x, int y, int width, AnimatorSession session, FigureView figure, Runnable onChange) {
        super(x, y, width, HEIGHT, Component.translatable("gui.storynpcs.animator.poses"));
        this.session = session;
        this.figure = figure;
        this.onChange = onChange;
        setTooltip(Tooltip.create(Component.translatable("gui.storynpcs.animator.poses.hint")));
        scroll.setViewportSize(Math.max(1, (width + GAP) / (CARD_W + GAP)));
        follow();
    }

    /** The chosen pose is always in view. */
    void follow() {
        scroll.setContentSize(session.animation().getPoses().size() + 1);
        int chosen = session.poseIndex();
        if (chosen < scroll.offset()) scroll.scrollTo(chosen);
        // Together with what follows it: the next pose, or the plus.
        if (chosen + 1 >= scroll.offset() + scroll.viewportSize()) {
            scroll.scrollTo(chosen + 2 - scroll.viewportSize());
        }
    }

    private int cardX(int index) { return getX() + (index - scroll.offset()) * (CARD_W + GAP); }

    private int indexAt(double mouseX) {
        return scroll.offset() + (int) Math.floor((mouseX - getX()) / (CARD_W + GAP));
    }

    private boolean onCross(double mouseX, double mouseY) {
        int right = cardX(session.poseIndex()) + CARD_W;
        return session.canDeletePose() && mouseX >= right - CROSS && mouseX < right && mouseY < getY() + CROSS;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (onCross(mouseX, mouseY)) {
            session.deletePose();
        } else {
            int index = indexAt(mouseX);
            int poses = session.animation().getPoses().size();
            if (index == poses) {
                session.selectPose(poses - 1);
                session.addPose();
            } else if (index < poses) {
                session.selectPose(index);
            }
        }
        onChange.run();
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
        int index = Math.min(indexAt(mouseX), session.animation().getPoses().size() - 1);
        if (index >= 0 && index != session.poseIndex()) {
            session.placePose(index);
            onChange.run();
        }
    }

    @Override
    public void onRelease(double mouseX, double mouseY) { session.settle(); }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return isMouseOver(mouseX, mouseY) && scroll.wheel(scrollY != 0 ? scrollY : -scrollX);
    }

    /** The pose that is being played now, or -1. */
    private int playing = -1;

    void showPlaying(int pose) { playing = pose; }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var font = Minecraft.getInstance().font;
        int poses = session.animation().getPoses().size();
        int hovered = isMouseOver(mouseX, mouseY) ? indexAt(mouseX) : -1;
        int bottom = getY() + height;
        for (int i = scroll.offset(); i <= poses && i < scroll.offset() + scroll.viewportSize(); i++) {
            int x = cardX(i);
            boolean chosen = playing >= 0 ? i == playing : i == session.poseIndex();
            graphics.fill(x, getY(), x + CARD_W, bottom, chosen ? UiTheme.CONTROL_CHOSEN : UiTheme.FIELD_BG);
            if (i < poses) {
                AnimationSampler.still(session.animation(), i, frame);
                stage.place(x + CARD_W / 2f, bottom - 4, (height - 6) / 2.4f);
                figure.draw(graphics, stage, frame, x + 1, getY() + 1, x + CARD_W - 1, bottom - 1);
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, 300);
                graphics.drawString(font, String.valueOf(i + 1), x + 2, getY() + 2, UiTheme.TEXT_MUTED);
                if (i == session.poseIndex() && session.canDeletePose() && playing < 0) {
                    graphics.drawString(font, "×", x + CARD_W - 7, getY() + 1,
                            onCross(mouseX, mouseY) ? UiTheme.DANGER : UiTheme.TEXT);
                }
                graphics.pose().popPose();
            } else {
                graphics.drawCenteredString(font, "+", x + CARD_W / 2, getY() + (height - font.lineHeight) / 2 + 1,
                        session.canAddPose() ? UiTheme.TEXT : UiTheme.TEXT_DISABLED);
            }
            graphics.renderOutline(x, getY(), CARD_W, height, chosen ? UiTheme.ACCENT
                    : i == hovered ? UiTheme.CONTROL_BORDER : UiTheme.BORDER);
        }
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {}

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
}

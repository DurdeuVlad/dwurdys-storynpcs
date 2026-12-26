package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.util.LightCoordsUtil;

/** The NPC as it will stand in the world, turned by dragging. Drawn with the real renderer. */
final class NpcPreview extends AbstractWidget {

    static final int WIDTH = 96;
    /** Blocks that fit in the frame, so a bigger NPC also looks bigger until it no longer fits. */
    private static final float ROOM = 2.3f;
    private static final int CAPTION_H = 24;
    /** Room under the feet, in pixels. */
    private static final int FLOOR = 6;

    private final StoryNpcEntity figure;
    private NpcDefinition npc;
    private float turn = 20;

    NpcPreview() {
        super(0, 0, WIDTH, 0, Component.translatable("gui.storynpcs.npc_form.preview"));
        var level = Minecraft.getInstance().level;
        this.figure = level == null ? null : StoryNpcRegistry.STORY_NPC.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (figure != null) {
            figure.yBodyRot = figure.yBodyRotO = 180;
            figure.yHeadRot = figure.yHeadRotO = 180;
        }
    }

    void show(NpcDefinition npc) {
        this.npc = npc;
        if (figure != null) figure.showPreviewOf(npc);
    }

    /** Keeps the idle animation going; nothing else ticks an entity outside the world. */
    void tick() {
        if (figure == null) return;
        figure.tickCount++;
        figure.tickMobBody();
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int left = getX();
        int top = getY();
        graphics.fill(left, top, left + width, top + height, UiTheme.FIELD_BG);
        graphics.outline(left, top, width, height, UiTheme.BORDER);
        if (figure == null || npc == null) return;
        int stage = height - CAPTION_H;
        float tall = Math.max(ROOM, figure.getBbHeight() * 1.15f);
        float wide = Math.max(1.2f, figure.getBbWidth() * 1.4f);
        float scale = Math.min((stage - FLOOR) / tall, (width - 6) / wide);
        graphics.enableScissor(left + 1, top + 1, left + width - 1, top + stage);
        EntityRenderState look = Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(figure, 1);
        look.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        look.shadowPieces.clear();
        look.outlineColor = 0;
        // The game puts the NPC's feet in the middle of the frame; move them down to the floor of the stage.
        float floor = (stage / 2f - FLOOR) / scale;
        graphics.entity(look, scale, new Vector3f(0, floor, 0),
                new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-6))
                        .rotateY((float) Math.toRadians(turn)),
                null, left + 1, top + 1, left + width - 1, top + stage);
        graphics.disableScissor();
        var font = Minecraft.getInstance().font;
        caption(graphics, font.plainSubstrByWidth(npc.getDisplay().getName(), width - 4), top + stage + 2, UiTheme.TEXT);
        caption(graphics, font.plainSubstrByWidth(npc.getDisplay().getTitle(), width - 4), top + stage + 12,
                UiTheme.TEXT_MUTED);
    }

    private void caption(GuiGraphicsExtractor graphics, String text, int y, int color) {
        graphics.centeredText(Minecraft.getInstance().font, text, getX() + width / 2, y, color);
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dragX, double dragY) {
        turn += (float) dragX * 2;
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {}

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}

package com.storynpcs.client.ui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.function.UnaryOperator;

/** Small client calls that later Minecraft versions have built in. */
public final class UiCompat {

    private UiCompat() {}

    /** Text colour for {@code withStyle}; the alpha byte of theme colours is not part of a text colour. */
    public static UnaryOperator<Style> color(int rgb) {
        return style -> style.withColor(rgb & 0xFFFFFF);
    }

    public static void place(AbstractWidget widget, int width, int height, int x, int y) {
        widget.setWidth(width);
        widget.setHeight(height);
        widget.setPosition(x, y);
    }

    /** Draws a mob on the screen with its feet at a point between two pixels, in any size. */
    public static void drawEntity(GuiGraphics graphics, float x, float y, float scale, Quaternionf pose,
                                  LivingEntity entity) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 50);
        graphics.pose().mulPoseMatrix(new Matrix4f().scaling(scale, scale, -scale));
        graphics.pose().mulPose(pose);
        Lighting.setupForEntityInInventory();
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        dispatcher.setRenderShadow(false);
        RenderSystem.runAsFancy(() -> dispatcher.render(entity, 0, 0, 0, 0, 1, graphics.pose(),
                graphics.bufferSource(), LightTexture.FULL_BRIGHT));
        graphics.flush();
        dispatcher.setRenderShadow(true);
        graphics.pose().popPose();
        Lighting.setupFor3DItems();
    }

    /**
     * Turns something towards the camera with x to the right and z towards the
     * viewer. Up to 1.20.6 the camera rotation itself points the other way.
     */
    public static Quaternionf facing(Quaternionf camera) {
        return new Quaternionf(camera).rotateY((float) Math.PI);
    }
}

package com.storynpcs.client.hud;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.storynpcs.domain.quest.GuideSpot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Locale;

/** How far away and in which direction things are, seen by the player in this frame. */
public record GuideView(String dimension, Vec3 at, float yaw) {

    /** Width that an arrow takes in front of a text. */
    public static final int ARROW_SPACE = 12;
    public static final int COLOR = 0xFF7DD3FC;
    private static final int OUTLINE = 0xFF0B1B26;

    public static GuideView of(Player player, float partialTick) {
        return new GuideView(player.level().dimension().location().toString(), player.getPosition(partialTick),
                player.getViewYRot(partialTick));
    }

    private boolean isHere(GuideSpot spot) {
        return spot.isIn(dimension) && spot.isReached(at.x, at.y, at.z);
    }

    /** No arrow at the goal itself, and none into another dimension. */
    public boolean hasArrow(GuideSpot spot) {
        return spot.isIn(dimension) && !isHere(spot);
    }

    /** "34 m", "12 m, below you", "Right here" or "In the Nether". */
    public Component text(GuideSpot spot) {
        if (!spot.isIn(dimension)) {
            return Component.translatable("quest.storynpcs.guide.other_dimension", dimensionName(spot.dimension()));
        }
        if (isHere(spot)) return Component.translatable("quest.storynpcs.guide.here");
        String meters = String.format(Locale.ROOT, "%d", Math.round(spot.distanceTo(at.x, at.y, at.z)));
        return Component.translatable(switch (spot.overhead(at.x, at.y, at.z)) {
            case 1 -> "quest.storynpcs.guide.above";
            case -1 -> "quest.storynpcs.guide.below";
            default -> "quest.storynpcs.guide.distance";
        }, meters);
    }

    private static Component dimensionName(String id) {
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        String plain = path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1);
        return Component.translatableWithFallback("quest.storynpcs.dimension." + id.replace(':', '.'), plain);
    }

    /** An arrow in a text line whose top is {@code top}; up is where the player looks. */
    public void drawArrow(GuiGraphics g, GuideSpot spot, int left, int top) {
        g.pose().pushPose();
        g.pose().translate(left + 5.0F, top + 4.0F, 0.0F);
        g.pose().mulPose(Axis.ZP.rotationDegrees(spot.turnFrom(at.x, at.z, yaw)));
        arrow(g, 1.35F, OUTLINE);
        g.pose().translate(0.0F, 0.0F, 0.1F);
        arrow(g, 1.0F, COLOR);
        g.pose().popPose();
    }

    /** Two triangles that share the line from the tip to the notch. */
    private static void arrow(GuiGraphics g, float size, int color) {
        Matrix4f pose = g.pose().last().pose();
        VertexConsumer corners = g.bufferSource().getBuffer(RenderType.gui());
        float tip = -4.5F * size;
        float wing = 3.5F * size;
        float notch = 1.5F * size;
        corners.addVertex(pose, 0, tip, 0).setColor(color);
        corners.addVertex(pose, -wing, wing, 0).setColor(color);
        corners.addVertex(pose, 0, notch, 0).setColor(color);
        corners.addVertex(pose, 0, notch, 0).setColor(color);
        corners.addVertex(pose, 0, tip, 0).setColor(color);
        corners.addVertex(pose, 0, notch, 0).setColor(color);
        corners.addVertex(pose, wing, wing, 0).setColor(color);
        corners.addVertex(pose, wing, wing, 0).setColor(color);
        g.flush();
    }
}

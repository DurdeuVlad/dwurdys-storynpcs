package com.storynpcs.client.hud;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.storynpcs.domain.quest.GuideSpot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;

import java.util.Locale;

/** How far away and in which direction things are, seen by the player in this frame. */
public record GuideView(String dimension, Vec3 at, float yaw) {

    /** Width that an arrow takes in front of a text. */
    public static final int ARROW_SPACE = 14;
    public static final int COLOR = 0xFF7DD3FC;
    private static final int OUTLINE = 0xFF0B1B26;

    public static GuideView of(Player player, float partialTick) {
        return new GuideView(player.level().dimension().identifier().toString(), player.getPosition(partialTick),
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
    public void drawArrow(GuiGraphicsExtractor g, GuideSpot spot, int left, int top) {
        g.pose().pushMatrix();
        g.pose().translate(left + 6.0F, top + 4.0F);
        g.pose().rotate((float) Math.toRadians(spot.turnFrom(at.x, at.z, yaw)));
        var pose = new Matrix3x2f(g.pose());
        g.submitGuiElementRenderState(new Arrow(pose, 1.0F, OUTLINE, g.peekScissorStack()));
        g.submitGuiElementRenderState(new Arrow(pose, 0.0F, COLOR, g.peekScissorStack()));
        g.pose().popMatrix();
    }

    /** A head and a shaft, so that no turn of it can be read as another one. {@code grow} makes room for an outline. */
    private record Arrow(Matrix3x2f pose, float grow, int color, @Nullable ScreenRectangle scissorArea)
            implements GuiElementRenderState {

        @Override
        public void buildVertices(VertexConsumer corners) {
            float tip = -5.5F - 1.8F * grow;
            float neck = 0.5F * grow;
            float wing = 4.0F + 1.8F * grow;
            float shaft = 1.0F + grow;
            corner(corners, 0, tip);
            corner(corners, -wing, neck);
            corner(corners, 0, neck);
            corner(corners, wing, neck);
            corner(corners, -shaft, neck);
            corner(corners, -shaft, 5.0F + grow);
            corner(corners, shaft, 5.0F + grow);
            corner(corners, shaft, neck);
        }

        private void corner(VertexConsumer corners, float x, float y) {
            corners.addVertexWith2DPose(pose, x, y).setColor(color);
        }

        @Override
        public RenderPipeline pipeline() { return RenderPipelines.GUI; }

        @Override
        public TextureSetup textureSetup() { return TextureSetup.noTexture(); }

        @Override
        public ScreenRectangle bounds() {
            var all = new ScreenRectangle(-8, -8, 16, 16).transformMaxBounds(pose);
            return scissorArea == null ? all : scissorArea.intersection(all);
        }
    }
}

package com.storynpcs.client.gui;

import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.storynpcs.StoryNpcs;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Draws the player model of the skin editor: solid shapes with the plain colors of the skin, without light. */
public final class SkinModelRenderer extends PictureInPictureRenderer<SkinModelRenderer.Picture> {

    /** Flattens the model: zoomed in, it would otherwise reach out of the space that can be drawn. */
    private static final float DEPTH = 0.1f;

    private static final DepthStencilState SOLID = new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true);
    private static final RenderPipeline SKIN_PIPELINE = RenderPipeline.builder(RenderPipelines.GUI_TEXTURED_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "pipeline/skin_model"))
            .withDepthStencilState(SOLID).withCull(false).build();
    private static final RenderPipeline MARK_PIPELINE = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "pipeline/skin_mark"))
            .withDepthStencilState(SOLID).withCull(false).build();
    private static final Function<Identifier, RenderType> SKIN = Util.memoize(texture -> RenderType.create(
            "storynpcs_skin_model", RenderSetup.builder(SKIN_PIPELINE).withTexture("Sampler0", texture).createRenderSetup()));
    private static final RenderType MARK = RenderType.create("storynpcs_skin_mark",
            RenderSetup.builder(MARK_PIPELINE).createRenderSetup());

    private record Corner(Vector3f at, float u, float v, int color) {}

    /**
     * The model as it stands in one frame, in units of its own around its middle.
     *
     * @param right how far the middle is moved to the right in the frame, in pixels of the screen
     * @param down  how far it is moved down
     */
    public record Picture(Identifier texture, float scale, Quaternionf turned, float right, float down,
                          ScreenRectangle frame, @Nullable ScreenRectangle scissorArea,
                          List<Corner> skin, List<Corner> marks) implements PictureInPictureRenderState {

        /** Four of them make a face. */
        void skin(Vector3f at, float u, float v, int color) { skin.add(new Corner(at, u, v, color)); }

        void mark(Vector3f at, int color) { marks.add(new Corner(at, 0, 0, color)); }

        void show(GuiGraphicsExtractor graphics) { graphics.submitPictureInPictureRenderState(this); }

        @Override public int x0() { return frame.left(); }
        @Override public int y0() { return frame.top(); }
        @Override public int x1() { return frame.right(); }
        @Override public int y1() { return frame.bottom(); }

        @Override
        public @Nullable ScreenRectangle bounds() { return frame; }
    }

    static Picture picture(Identifier texture, float scale, Quaternionf turned, float right, float down,
                           ScreenRectangle frame) {
        return new Picture(texture, scale, turned, right, down, frame, null, new ArrayList<>(), new ArrayList<>());
    }

    private SkinModelRenderer(MultiBufferSource.BufferSource buffers) { super(buffers); }

    public static void register(RegisterPictureInPictureRenderersEvent event) {
        event.register(Picture.class, SkinModelRenderer::new);
    }

    public static void register(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(SKIN_PIPELINE);
        event.registerPipeline(MARK_PIPELINE);
    }

    @Override
    public Class<Picture> getRenderStateClass() { return Picture.class; }

    @Override
    protected float getTranslateY(int height, int guiScale) { return height / 2f; }

    @Override
    protected void renderToTexture(Picture picture, PoseStack pose) {
        pose.translate(picture.right() / picture.scale(), picture.down() / picture.scale(), 0);
        pose.scale(1, 1, DEPTH);
        pose.mulPose(picture.turned());
        draw(picture.skin(), SKIN.apply(picture.texture()), pose, true);
        draw(picture.marks(), MARK, pose, false);
    }

    private void draw(List<Corner> corners, RenderType type, PoseStack pose, boolean textured) {
        if (corners.isEmpty()) return;
        VertexConsumer buffer = bufferSource.getBuffer(type);
        for (Corner corner : corners) {
            buffer.addVertex(pose.last(), corner.at());
            if (textured) buffer.setUv(corner.u(), corner.v());
            buffer.setColor(corner.color());
        }
        bufferSource.endBatch(type);
    }

    @Override
    protected String getTextureLabel() { return "storynpcs skin model"; }
}

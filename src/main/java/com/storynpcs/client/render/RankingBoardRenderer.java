package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.storynpcs.StoryNpcs;
import com.storynpcs.block.BoardBlock;
import com.storynpcs.block.RankingBoardEntity;
import com.storynpcs.domain.ranking.RankingSheet;
import com.storynpcs.runtime.ranking.RankingText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Writes the players on a ranking board. A board of one block is an ordinary model; larger ones are drawn here,
 * around the block. Seen from the front, x runs to the right and z towards the reader, with the middle of the
 * block's floor at 0.
 */
final class RankingBoardRenderer implements BlockEntityRenderer<RankingBoardEntity> {

    private static final ResourceLocation PANEL = ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "block/board_panel");
    private static final ResourceLocation FRAME = ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "block/board_frame");
    private static final float PIXEL = 1 / 16F;
    /** Frame of a large board; the model of a small one has half of it. */
    private static final float FRAME_WIDTH = 2 * PIXEL;
    /** Keeps what lies on each other apart. */
    private static final float APART = 0.004F;

    /** In pixels of the font. */
    private static final int LINE = 10;
    private static final float TITLE_SIZE = 1.25F;
    private static final int GAP = 3;
    /** How much a long name is pressed together. */
    private static final float NARROWEST_NAME = 0.7F;
    private static final float SMALLEST_ROW = 0.5F;
    private static final int VALUE_COLOR = 0xFFFFFF;
    private static final int QUIET_COLOR = 0xA89F90;

    private final Font font;

    RankingBoardRenderer(BlockEntityRendererProvider.Context context) { this.font = context.getFont(); }

    @Override
    public void render(RankingBoardEntity board, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        BlockState state = board.getBlockState();
        boolean stands = state.getValue(BoardBlock.STANDING);
        int size = board.look().size();
        float height = size - 2 * PIXEL;
        float bottom = stands ? 2 * PIXEL : (1 - height) / 2;
        float back = stands ? -PIXEL : -0.5F;
        float front = back + 2 * PIXEL;

        pose.pushPose();
        pose.translate(0.5F, 0, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-state.getValue(BoardBlock.FACING).toYRot()));
        if (size > 1) drawBoard(pose, buffers, light, size, bottom, height, stands ? back - APART : back + APART, front + APART);
        float frame = size > 1 ? FRAME_WIDTH : PIXEL;
        pose.translate(0, bottom + height - frame, front + 3 * APART);
        write(board, pose, buffers, board.look().lit() ? LightTexture.FULL_BRIGHT : light,
                size - 2 * frame, height - 2 * frame);
        pose.popPose();
    }

    // ---- text ----

    /** From the upper edge of the room, around its middle. */
    private void write(RankingBoardEntity board, PoseStack pose, MultiBufferSource buffers, int light,
                       float width, float height) {
        RankingSheet sheet = board.sheet();
        Component title = RankingText.title(board.look().title(), sheet.by(), sheet.target());
        Component period = RankingText.period(sheet.period());
        float tall = 2 * GAP + LINE * TITLE_SIZE + (period == null ? 0 : LINE) + GAP + board.look().lines() * LINE;
        float scale = height / tall;
        float half = width / scale / 2 - GAP;
        pose.scale(scale, -scale, scale);

        float y = GAP;
        float titleSize = Math.min(TITLE_SIZE, 2 * half / font.width(title));
        centered(title, y + (TITLE_SIZE - titleSize) * LINE / 2, titleSize, board.look().titleColor(), pose, buffers, light);
        y += LINE * TITLE_SIZE;
        if (period != null) {
            centered(period, y, 1, QUIET_COLOR, pose, buffers, light);
            y += LINE;
        }
        y += GAP;
        if (sheet.lines().isEmpty()) {
            Component instead = RankingText.instead(sheet.state());
            centered(instead, y, Math.min(1, 2 * half / font.width(instead)), QUIET_COLOR, pose, buffers, light);
            return;
        }
        // Names are what a board is for, so all rows get smaller before one of them is cut.
        float widest = 0;
        for (RankingSheet.Line line : sheet.lines()) {
            widest = Math.max(widest, font.width(place(line)) + NARROWEST_NAME * font.width(line.name())
                    + GAP + font.width(line.value()));
        }
        float size = Math.max(SMALLEST_ROW, Math.min(1, 2 * half / widest));
        for (RankingSheet.Line line : sheet.lines()) {
            row(line, half, y + (1 - size) * LINE / 2, size, pose, buffers, light);
            y += LINE;
        }
    }

    private static String place(RankingSheet.Line line) { return line.place() + ". "; }

    private void row(RankingSheet.Line line, float half, float y, float size, PoseStack pose,
                     MultiBufferSource buffers, int light) {
        int color = RankingText.color(line.place());
        float placeWidth = font.width(place(line)) * size;
        float valueWidth = font.width(line.value()) * size;
        float room = 2 * half - placeWidth - valueWidth - GAP * size;
        String name = line.name();
        float narrow = Math.min(size, room / font.width(name));
        if (narrow < NARROWEST_NAME * size - 0.001F) {
            narrow = NARROWEST_NAME * size;
            name = font.substrByWidth(FormattedText.of(name),
                    Math.max(0, (int) (room / narrow) - font.width("..."))).getString() + "...";
        }
        text(Component.literal(place(line)), -half, y, size, size, color, pose, buffers, light);
        text(Component.literal(name), -half + placeWidth, y, narrow, size, color, pose, buffers, light);
        text(Component.literal(line.value()), half - valueWidth, y, size, size, VALUE_COLOR, pose, buffers, light);
    }

    private void centered(Component text, float y, float size, int color, PoseStack pose, MultiBufferSource buffers,
                          int light) {
        text(text, -font.width(text) * size / 2, y, size, size, color, pose, buffers, light);
    }

    private void text(Component text, float x, float y, float width, float height, int color, PoseStack pose,
                      MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(width, height, 1);
        font.drawInBatch(text, 0, 0, 0xFF000000 | color, false, pose.last().pose(), buffers,
                Font.DisplayMode.POLYGON_OFFSET, 0, light);
        pose.popPose();
    }

    // ---- large boards ----

    private static void drawBoard(PoseStack pose, MultiBufferSource buffers, int light, int size, float bottom,
                                  float height, float back, float front) {
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        Boxes panel = new Boxes(pose.last(), buffers.getBuffer(RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS)),
                atlas.apply(PANEL), light);
        Boxes frame = new Boxes(panel.pose, panel.out, atlas.apply(FRAME), light);
        float left = -size / 2F;
        float top = bottom + height;
        // One piece for each block of its width and height, since a texture is as large as a block.
        for (int column = 0; column < size; column++) {
            float x0 = left + column;
            float x1 = x0 + 1;
            for (int row = 0; row < size; row++) {
                panel.draw(x0, bottom + row, back, x1, Math.min(top, bottom + row + 1), front);
            }
            frame.draw(x0, bottom, back, x1, bottom + FRAME_WIDTH, front + PIXEL);
            frame.draw(x0, top - FRAME_WIDTH, back, x1, top, front + PIXEL);
        }
        for (int row = 0; row < size; row++) {
            float y0 = Math.max(bottom + FRAME_WIDTH, bottom + row);
            float y1 = Math.min(top - FRAME_WIDTH, bottom + row + 1);
            frame.draw(left, y0, back, left + FRAME_WIDTH, y1, front + PIXEL);
            frame.draw(-left - FRAME_WIDTH, y0, back, -left, y1, front + PIXEL);
        }
    }

    /** Boxes of at most one block, with the texture in its natural size. */
    private record Boxes(PoseStack.Pose pose, VertexConsumer out, TextureAtlasSprite sprite, int light) {

        void draw(float x0, float y0, float z0, float x1, float y1, float z1) {
            float w = x1 - x0;
            float h = y1 - y0;
            float d = z1 - z0;
            face(w, h, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            face(w, h, 0, 0, -1, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
            face(d, h, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
            face(d, h, 1, 0, 0, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
            face(w, d, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
            face(w, d, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        }

        /** Four corners, against the clock and from the lower left. */
        private void face(float width, float height, float nx, float ny, float nz, float... at) {
            for (int i = 0; i < 4; i++) {
                float u = i == 1 || i == 2 ? width : 0;
                float v = i < 2 ? height : 0;
                out.addVertex(pose, at[3 * i], at[3 * i + 1], at[3 * i + 2]).setColor(-1)
                        .setUv(sprite.getU(u), sprite.getV(v)).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(pose, nx, ny, nz);
            }
        }
    }

    // ---- when it is drawn ----

    @Override
    public boolean shouldRenderOffScreen(RankingBoardEntity board) { return board.look().size() > 1; }

    @Override
    public int getViewDistance() { return 96; }

    @Override
    public AABB getRenderBoundingBox(RankingBoardEntity board) {
        int size = board.look().size();
        AABB block = new AABB(board.getBlockPos());
        return size == 1 ? block : block.inflate(size / 2F, 0, size / 2F).expandTowards(0, size, 0).expandTowards(0, -size / 2F, 0);
    }
}

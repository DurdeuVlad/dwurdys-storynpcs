package com.storynpcs.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.ClientboundNpcSpeechPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.joml.Matrix4f;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Speech bubbles over NPCs. They are drawn in the world rather than by the
 * entity renderer, so the last words of an NPC stay readable after it is gone.
 */
public final class NpcSpeechBubbles {

    private static final int WRAP_WIDTH = 150;
    private static final int PAD = 5;
    private static final int PAPER = 0xF0F7F3E8;
    private static final int EDGE = 0xFF3B3226;
    private static final int INK = 0xFF2A231A;
    private static final float SCALE = 0.022F;
    private static final double MAX_DISTANCE_SQR = 48 * 48;
    private static final double FACE_TO_FACE_SQR = 4.5 * 4.5;
    private static final float FULL_SIZE_DISTANCE = 6.0F;
    private static final int FADE_TICKS = 6;
    /** Bubbles are drawn after entities and name plates (order 0): first the paper, then the words. */
    private static final int PAPER_ORDER = 10;
    private static final int INK_ORDER = 11;

    private static final class Bubble {
        private final List<FormattedCharSequence> lines;
        private final int width;
        private final long start;
        private final long end;
        private Vec3 position;

        private Bubble(List<FormattedCharSequence> lines, int width, long start, long end, Vec3 position) {
            this.lines = lines;
            this.width = width;
            this.start = start;
            this.end = end;
            this.position = position;
        }
    }

    /** One bubble per NPC: a new line replaces the previous one. */
    private static final Map<Integer, Bubble> BUBBLES = new LinkedHashMap<>();

    private NpcSpeechBubbles() {}

    public static void show(ClientboundNpcSpeechPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity speaker = mc.level.getEntity(payload.entityId());
        if (speaker == null) return;
        List<FormattedCharSequence> lines = mc.font.split(FormattedText.of(payload.text()), WRAP_WIDTH);
        int width = lines.stream().mapToInt(mc.font::width).max().orElse(0);
        long now = mc.level.getGameTime();
        BUBBLES.put(payload.entityId(),
                new Bubble(lines, width, now, now + payload.ticks(), above(speaker, 1.0F)));
    }

    public static void clear() {
        BUBBLES.clear();
    }

    static boolean isTalking(Entity entity) {
        return BUBBLES.containsKey(entity.getId());
    }

    /** Up close there is no room above the name on the screen, so the bubble takes its place. */
    static boolean coversName(Entity entity) {
        return isTalking(entity) && entity.position().distanceToSqr(
                Minecraft.getInstance().gameRenderer.getMainCamera().position()) < FACE_TO_FACE_SQR;
    }

    /** The bubble sits right on the name and title. */
    private static Vec3 above(Entity speaker, float partialTick) {
        float plate = coversName(speaker) ? 0.35F
                : speaker instanceof StoryNpcEntity npc ? StoryNpcRenderer.plateTop(npc) : 0.7F;
        return speaker.getPosition(partialTick).add(0, speaker.getBbHeight() + plate, 0);
    }

    public static void onSubmitGeometry(SubmitCustomGeometryEvent event) {
        if (BUBBLES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            BUBBLES.clear();
            return;
        }
        if (com.storynpcs.client.cutscene.CutsceneView.isPlaying()) return; // the subtitles say the same
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double time = mc.level.getGameTime() + partial;
        CameraRenderState camera = event.getLevelRenderState().cameraRenderState;
        for (Iterator<Map.Entry<Integer, Bubble>> it = BUBBLES.entrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            Bubble bubble = entry.getValue();
            // A jump back in time means another world; drop what was said there.
            if (time >= bubble.end || time < bubble.start - 1) {
                it.remove();
                continue;
            }
            Entity speaker = mc.level.getEntity(entry.getKey());
            if (speaker != null && speaker.isAlive()) bubble.position = above(speaker, partial);
            if (bubble.position.distanceToSqr(camera.pos) > MAX_DISTANCE_SQR) continue;
            float grow = Mth.clamp((float) (time - bubble.start) / FADE_TICKS, 0.2F, 1.0F);
            float shrink = Mth.clamp((float) (bubble.end - time) / FADE_TICKS, 0.0F, 1.0F);
            // Face to face, a full-size bubble would leave the top of the screen.
            float near = Mth.clamp((float) bubble.position.distanceTo(camera.pos) / FULL_SIZE_DISTANCE, 0.45F, 1.0F);
            submit(bubble, Math.min(grow, shrink) * near, camera, event.getPoseStack(),
                    event.getSubmitNodeCollector(), mc.font);
        }
    }

    private static void submit(Bubble bubble, float size, CameraRenderState camera, PoseStack pose,
                               SubmitNodeCollector collector, Font font) {
        pose.pushPose();
        pose.translate(bubble.position.x - camera.pos.x, bubble.position.y - camera.pos.y,
                bubble.position.z - camera.pos.z);
        pose.mulPose(camera.orientation);
        pose.scale(SCALE * size, -SCALE * size, SCALE * size);
        int height = bubble.lines.size() * (font.lineHeight + 1) - 1;
        // The tail's tip is the anchor; the box grows upwards from it.
        int left = -bubble.width / 2 - PAD;
        int right = left + bubble.width + 2 * PAD;
        int bottom = -6;
        int top = bottom - height - 2 * PAD;
        collector.order(PAPER_ORDER).submitCustomGeometry(pose, RenderTypes.textBackground(),
                (last, fill) -> paper(last.pose(), fill, left, top, right, bottom));
        pose.translate(0.0F, 0.0F, 0.12F);
        int y = top + PAD;
        for (FormattedCharSequence line : bubble.lines) {
            collector.order(INK_ORDER).submitText(pose, -font.width(line) / 2.0F, y, line, false,
                    Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT, INK, 0, 0);
            y += font.lineHeight + 1;
        }
        pose.popPose();
    }

    private static void paper(Matrix4f matrix, VertexConsumer fill, int left, int top, int right, int bottom) {
        quad(fill, matrix, left - 1, top, right + 1, bottom, 0.0F, EDGE);
        quad(fill, matrix, left, top - 1, right, bottom + 1, 0.0F, EDGE);
        for (int row = 0; row < 4; row++) {
            quad(fill, matrix, -5 + row, bottom + 1 + row, 5 - row, bottom + 2 + row, 0.0F, EDGE);
        }
        quad(fill, matrix, left, top, right, bottom, 0.06F, PAPER);
        for (int row = 0; row < 3; row++) {
            quad(fill, matrix, -3 + row, bottom + row, 3 - row, bottom + 1 + row, 0.06F, PAPER);
        }
    }

    private static void quad(VertexConsumer buffer, Matrix4f matrix,
                             float x0, float y0, float x1, float y1, float z, int color) {
        buffer.addVertex(matrix, x0, y1, z).setColor(color).setLight(LightCoordsUtil.FULL_BRIGHT);
        buffer.addVertex(matrix, x1, y1, z).setColor(color).setLight(LightCoordsUtil.FULL_BRIGHT);
        buffer.addVertex(matrix, x1, y0, z).setColor(color).setLight(LightCoordsUtil.FULL_BRIGHT);
        buffer.addVertex(matrix, x0, y0, z).setColor(color).setLight(LightCoordsUtil.FULL_BRIGHT);
    }
}

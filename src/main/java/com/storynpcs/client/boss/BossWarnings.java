package com.storynpcs.client.boss;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.storynpcs.StoryNpcs;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.domain.boss.BossShape;
import com.storynpcs.domain.boss.MarkGeometry;
import com.storynpcs.network.ClientboundBossWarningPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Shows where an attack of a boss will land: a mark on the ground that fills up until it does. The
 * mark is exactly the place that the server asks about.
 */
public final class BossWarnings {

    private static final int FADE_TICKS = 5;
    private static final int FLASH_TICKS = 3;
    private static final double EDGE = 0.14;
    private static final double EDGE_STEP = 0.5;
    private static final int ROCK_FALL_TICKS = 14;
    private static final double ROCK_HEIGHT = 14;

    /** Lies on the ground without flickering, and shows from below as well, for a player on a slope. */
    private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "pipeline/boss_mark"))
            .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.TRIANGLES)
            .withCull(false).build();
    private static final RenderType PAINT = RenderType.create("storynpcs_boss_mark", RenderSetup.builder(PIPELINE)
            .bufferSize(65536).setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING).createRenderSetup());

    /** One block of the ground under a mark: where it is from the start of the mark, and how high. */
    private record Tile(double x, double z, float height, List<double[]> pieces) {}

    /** A short piece of the outline: two points on the edge, two further in. */
    private record Edge(float[] corners, float height) {}

    private record Mark(BossShape shape, List<Tile> tiles, List<Edge> edges) {}

    private record Warning(List<Mark> marks, long start, int ticks, int color, BlockState rock) {}

    /** By boss: it has one attack at a time. */
    private static final Map<Integer, Warning> WARNINGS = new HashMap<>();

    private BossWarnings() {}

    public static void register(RegisterRenderPipelinesEvent event) { event.registerPipeline(PIPELINE); }

    public static void show(ClientboundBossWarningPayload payload) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        if (payload.marks().isEmpty()) {
            WARNINGS.remove(payload.bossId());
            return;
        }
        List<Mark> marks = payload.marks().stream().map(shape -> onGround(level, shape)).toList();
        WARNINGS.put(payload.bossId(), new Warning(marks, level.getGameTime(), Math.max(1, payload.ticks()),
                payload.color(), payload.rock()));
    }

    public static void clear() { WARNINGS.clear(); }

    // ---- the ground, looked at once ----

    private static Mark onGround(Level level, BossShape shape) {
        List<double[]> polygons = MarkGeometry.polygons(shape);
        List<Tile> tiles = new ArrayList<>();
        Map<Long, Float> heights = new HashMap<>();
        int wide = Mth.ceil(shape.extent()) + 1;
        int middleX = Mth.floor(shape.x());
        int middleZ = Mth.floor(shape.z());
        for (int x = middleX - wide; x <= middleX + wide; x++) {
            for (int z = middleZ - wide; z <= middleZ + wide; z++) {
                List<double[]> pieces = new ArrayList<>();
                for (double[] polygon : polygons) {
                    double[] piece = MarkGeometry.cut(polygon, x - shape.x(), z - shape.z());
                    if (piece != null) pieces.add(piece);
                }
                if (pieces.isEmpty()) continue;
                float height = ground(level, x, shape.y(), z);
                if (Float.isNaN(height)) continue;
                heights.put(BlockPos.asLong(x, 0, z), height);
                tiles.add(new Tile(x - shape.x(), z - shape.z(), height, pieces));
            }
        }
        return new Mark(shape, tiles, edges(shape, heights));
    }

    private static List<Edge> edges(BossShape shape, Map<Long, Float> heights) {
        List<Edge> edges = new ArrayList<>();
        List<double[]> polygons = MarkGeometry.polygons(shape);
        double halfAngle = Math.toRadians(shape.yaw() + 90);
        // The line between the two halves of a cone is no edge.
        for (double[] polygon : polygons) {
            int points = polygon.length / 2;
            double cx = 0;
            double cz = 0;
            for (int i = 0; i < points; i++) {
                cx += polygon[2 * i] / points;
                cz += polygon[2 * i + 1] / points;
            }
            for (int i = 0; i < points; i++) {
                int next = (i + 1) % points;
                double ax = polygon[2 * i], az = polygon[2 * i + 1];
                double bx = polygon[2 * next], bz = polygon[2 * next + 1];
                if (polygons.size() > 1 && isMiddle(ax, az, halfAngle) && isMiddle(bx, bz, halfAngle)) continue;
                double long_ = Math.hypot(bx - ax, bz - az);
                if (long_ < 1.0E-4) continue;
                // Inwards, square to the edge.
                double nx = -(bz - az) / long_ * EDGE;
                double nz = (bx - ax) / long_ * EDGE;
                if (nx * (cx - ax) + nz * (cz - az) < 0) {
                    nx = -nx;
                    nz = -nz;
                }
                int parts = Math.max(1, Mth.ceil(long_ / EDGE_STEP));
                for (int part = 0; part < parts; part++) {
                    double from = (double) part / parts;
                    double to = (double) (part + 1) / parts;
                    double x0 = ax + (bx - ax) * from, z0 = az + (bz - az) * from;
                    double x1 = ax + (bx - ax) * to, z1 = az + (bz - az) * to;
                    Float height = heights.get(BlockPos.asLong(Mth.floor(shape.x() + (x0 + x1) / 2 + nx / 2), 0,
                            Mth.floor(shape.z() + (z0 + z1) / 2 + nz / 2)));
                    if (height == null) continue;
                    edges.add(new Edge(new float[] {(float) x0, (float) z0, (float) x1, (float) z1,
                            (float) (x1 + nx), (float) (z1 + nz), (float) (x0 + nx), (float) (z0 + nz)}, height));
                }
            }
        }
        return edges;
    }

    private static boolean isMiddle(double x, double z, double angle) {
        return Math.abs(Math.cos(angle) * z - Math.sin(angle) * x) < 1.0E-3 && Math.cos(angle) * x + Math.sin(angle) * z > -1.0E-3;
    }

    /** The top of the ground in this column, from the height of the mark; not a number over a drop. */
    private static float ground(Level level, int x, double y, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, Mth.floor(y + 0.01), z);
        for (int up = 0; up <= BossShape.UP && top(level, at) >= 1; up++) at.move(0, 1, 0);
        if (top(level, at) >= 1) return Float.NaN;
        for (int down = 0; down <= BossShape.DOWN + 1; down++) {
            BlockState state = level.getBlockState(at);
            double top = top(level, at);
            if (top <= 0 && (state.getBlock() instanceof SnowLayerBlock || state.getBlock() instanceof CarpetBlock)) {
                top = state.getShape(level, at).max(Direction.Axis.Y);
            }
            if (top > 0) return at.getY() + (float) Math.min(1, top);
            at.move(0, -1, 0);
        }
        return Float.NaN;
    }

    private static double top(Level level, BlockPos pos) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
    }

    // ---- every frame ----

    public static void onSubmitGeometry(SubmitCustomGeometryEvent event) {
        if (WARNINGS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            WARNINGS.clear();
            return;
        }
        double now = mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getLevelRenderState().cameraRenderState.pos;
        var collector = event.getSubmitNodeCollector();
        PoseStack pose = event.getPoseStack();
        float strength = StoryNpcsClientConfig.WARNING_STRENGTH.get().floatValue();
        for (Iterator<Warning> it = WARNINGS.values().iterator(); it.hasNext(); ) {
            Warning warning = it.next();
            double age = now - warning.start;
            // A jump back in time means another world.
            if (age > warning.ticks + FADE_TICKS || age < -1) {
                it.remove();
                continue;
            }
            float done = (float) Mth.clamp(age / warning.ticks, 0, 1);
            float left = (float) Mth.clamp(1 - (age - warning.ticks) / FADE_TICKS, 0, 1);
            boolean flash = age >= warning.ticks - FLASH_TICKS;
            int color = StoryNpcsClientConfig.WARNING_COLOR.get().or(warning.color);
            for (Mark mark : warning.marks) {
                pose.pushPose();
                pose.translate(mark.shape.x() - camera.x, -camera.y, mark.shape.z() - camera.z);
                collector.submitCustomGeometry(pose, PAINT, (at, paint) ->
                        draw(mark, at, paint, color, done, left * strength, flash));
                pose.popPose();
            }
            if (!warning.rock.isAir() && age <= warning.ticks) {
                double falling = (age - (warning.ticks - ROCK_FALL_TICKS)) / ROCK_FALL_TICKS;
                if (falling > 0) {
                    for (Mark mark : warning.marks) rock(mc.level, warning.rock, mark.shape, falling, pose, collector, camera);
                }
            }
        }
    }

    private static void draw(Mark mark, PoseStack.Pose matrix, VertexConsumer paint, int color, float done, float strength,
                             boolean flash) {
        BossShape shape = mark.shape;
        int plain = shade(color, (flash ? 0.45F : 0.2F) * strength);
        for (Tile tile : mark.tiles) {
            for (double[] piece : tile.pieces) polygon(paint, matrix, piece, tile.height + 0.02F, plain);
        }
        if (!flash && done > 0.02F) {
            int full = shade(color, 0.32F * strength);
            // It grows from the boss outwards; what is full lands now.
            boolean line = shape.kind() == BossShape.Kind.LINE;
            BossShape part = new BossShape(shape.kind(), shape.x(), shape.y(), shape.z(), shape.yaw(),
                    shape.size() * done, shape.spread());
            List<double[]> polygons = MarkGeometry.polygons(part);
            double reach = shape.size() * done;
            for (Tile tile : mark.tiles) {
                if (!line && nearest(tile) > reach) continue;
                for (double[] polygon : polygons) {
                    double[] piece = MarkGeometry.cut(polygon, tile.x, tile.z);
                    if (piece != null) polygon(paint, matrix, piece, tile.height + 0.025F, full);
                }
            }
        }
        int edge = shade(brighter(color), 0.95F * strength);
        for (Edge one : mark.edges) {
            float[] c = one.corners;
            float y = one.height + 0.03F;
            corner(paint, matrix, c[0], y, c[1], edge);
            corner(paint, matrix, c[2], y, c[3], edge);
            corner(paint, matrix, c[4], y, c[5], edge);
            corner(paint, matrix, c[0], y, c[1], edge);
            corner(paint, matrix, c[4], y, c[5], edge);
            corner(paint, matrix, c[6], y, c[7], edge);
        }
    }

    private static double nearest(Tile tile) {
        return Math.hypot(Mth.clamp(0, tile.x, tile.x + 1), Mth.clamp(0, tile.z, tile.z + 1));
    }

    private static void polygon(VertexConsumer paint, PoseStack.Pose matrix, double[] points, float y, int color) {
        for (int i = 2; i + 3 < points.length; i += 2) {
            corner(paint, matrix, (float) points[0], y, (float) points[1], color);
            corner(paint, matrix, (float) points[i], y, (float) points[i + 1], color);
            corner(paint, matrix, (float) points[i + 2], y, (float) points[i + 3], color);
        }
    }

    private static void corner(VertexConsumer paint, PoseStack.Pose matrix, float x, float y, float z, int color) {
        paint.addVertex(matrix, x, y, z).setColor(color);
    }

    private static int shade(int color, float strength) {
        return Mth.clamp((int) (strength * 255), 0, 255) << 24 | color & 0xFFFFFF;
    }

    private static int brighter(int color) {
        int red = (color >> 16 & 255) + 255 >> 1;
        int green = (color >> 8 & 255) + 255 >> 1;
        int blue = (color & 255) + 255 >> 1;
        return red << 16 | green << 8 | blue;
    }

    private static void rock(ClientLevel level, BlockState rock, BossShape mark, double falling, PoseStack pose,
                             SubmitNodeCollector collector, Vec3 camera) {
        double height = mark.y() + ROCK_HEIGHT * (1 - falling * falling);
        float size = Math.min(3, mark.size() * 0.75F);
        pose.pushPose();
        pose.translate(mark.x() - camera.x, height - camera.y + size / 2, mark.z() - camera.z);
        pose.mulPose(Axis.YP.rotationDegrees((float) (mark.x() * 57 + falling * 90)));
        pose.mulPose(Axis.XP.rotationDegrees((float) (mark.z() * 31 + falling * 140)));
        pose.scale(size, size, size);
        pose.translate(-0.5F, -0.5F, -0.5F);
        MovingBlockRenderState block = new MovingBlockRenderState();
        block.blockState = rock;
        block.blockPos = block.randomSeedPos = BlockPos.containing(mark.x(), mark.y() + 1, mark.z());
        block.biome = level.getBiome(block.blockPos);
        block.cardinalLighting = level.cardinalLighting();
        block.lightEngine = level.getLightEngine();
        collector.submitMovingBlock(pose, block);
        pose.popPose();
    }
}

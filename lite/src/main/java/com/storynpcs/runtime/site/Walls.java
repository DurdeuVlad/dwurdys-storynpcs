package com.storynpcs.runtime.site;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/** What stops a body among blocks that may not be those of the world. */
public final class Walls {
    /** Two things that touch are not inside each other. */
    private static final double TOUCH = 1.0E-7;

    private Walls() {}

    /** Every shape that could be in the way inside a box. */
    static List<VoxelShape> around(Entity entity, BlockGetter blocks, AABB box) {
        List<VoxelShape> found = new ArrayList<>();
        CollisionContext who = CollisionContext.of(entity);
        // One more below, for fences and walls.
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX - TOUCH, box.minY - TOUCH - 1, box.minZ - TOUCH),
                BlockPos.containing(box.maxX + TOUCH, box.maxY + TOUCH, box.maxZ + TOUCH))) {
            VoxelShape shape = blocks.getBlockState(pos).getCollisionShape(blocks, pos, who);
            if (!shape.isEmpty()) found.add(shape.move(pos.getX(), pos.getY(), pos.getZ()));
        }
        return found;
    }

    /** Whether a body has got into something that it was not in before. */
    public static boolean getsInto(Entity entity, BlockGetter blocks, AABB before, AABB now) {
        AABB small = now.deflate(1.0E-5);
        return around(entity, blocks, now).stream().anyMatch(shape -> meets(shape, small) && !meets(shape, before.deflate(1.0E-5)));
    }

    static boolean meets(VoxelShape shape, AABB body) {
        return !shape.isEmpty() && Shapes.joinIsNotEmpty(shape,
                Shapes.create(body), BooleanOp.AND);
    }

    /**
     * How far a body gets, as Minecraft works it out: down or up first, then the longer way, and over a step
     * when something is in the way at the feet.
     */
    public static Vec3 collide(Entity entity, BlockGetter blocks, Vec3 way) {
        AABB body = entity.getBoundingBox();
        List<VoxelShape> shapes = around(entity, blocks, body.expandTowards(way).expandTowards(0, entity.maxUpStep(), 0));
        if (shapes.isEmpty() || way.lengthSqr() == 0) return way;
        Vec3 plain = along(way, body, shapes);
        boolean isStopped = plain.x != way.x || plain.z != way.z;
        boolean onGround = entity.onGround() || plain.y != way.y && way.y < 0;
        if (!isStopped || !onGround || entity.maxUpStep() <= 0) return plain;
        double up = Shapes.collide(Direction.Axis.Y, body, shapes, entity.maxUpStep());
        AABB raised = body.move(0, up, 0);
        Vec3 over = along(new Vec3(way.x, 0, way.z), raised, shapes);
        if (over.horizontalDistanceSqr() <= plain.horizontalDistanceSqr()) return plain;
        double down = Shapes.collide(Direction.Axis.Y, raised.move(over), shapes, -up);
        return new Vec3(over.x, up + down, over.z);
    }

    private static Vec3 along(Vec3 way, AABB body, List<VoxelShape> shapes) {
        double y = step(Direction.Axis.Y, body, shapes, way.y);
        body = body.move(0, y, 0);
        boolean isXFirst = Math.abs(way.x) >= Math.abs(way.z);
        double x = 0, z = 0;
        if (isXFirst) {
            x = step(Direction.Axis.X, body, shapes, way.x);
            body = body.move(x, 0, 0);
        }
        z = step(Direction.Axis.Z, body, shapes, way.z);
        if (!isXFirst) x = step(Direction.Axis.X, body.move(0, 0, z), shapes, way.x);
        return new Vec3(x, y, z);
    }

    private static double step(Direction.Axis axis, AABB body, List<VoxelShape> shapes, double far) {
        return far == 0 ? 0 : Shapes.collide(axis, body, shapes, far);
    }
}

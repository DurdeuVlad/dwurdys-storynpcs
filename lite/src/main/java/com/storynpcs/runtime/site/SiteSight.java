package com.storynpcs.runtime.site;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What an entity runs into, stands on and swims in, by what it sees. The mod asks here from inside the game. A
 * plugin cannot do that, so {@link com.storynpcs.lite.site.Ground} asks where Paper lets it have a say, and
 * {@link com.storynpcs.lite.entity.NpcBody} for NPCs.
 */
public final class SiteSight {

    /** By player. Packets are looked at beside the server thread. */
    private static final Map<UUID, SiteView> PLAYERS = new ConcurrentHashMap<>();

    /** What one player sees. */
    record Eyes(UUID player) {
        @Nullable SiteView storynpcs$siteView() { return PLAYERS.get(player); }

        void storynpcs$setSiteView(@Nullable SiteView view) {
            if (view == null) PLAYERS.remove(player);
            else PLAYERS.put(player, view);
        }
    }

    private SiteSight() {}

    static Eyes eyes(ServerPlayer player) { return new Eyes(player.getUUID()); }

    /** Null for a player who sees the world itself. */
    public static @Nullable SiteView ofPlayer(UUID player) { return PLAYERS.get(player); }

    public static void forget(UUID player) { PLAYERS.remove(player); }

    /** Null for whoever goes by the world itself, which is nearly everybody. */
    public static @Nullable SiteView of(@Nullable Entity entity) {
        return switch (entity) {
            case null -> null;
            case ServerPlayer player -> PLAYERS.get(player.getUUID());
            case SeesSites npc -> npc.storynpcs$siteView();
            // An arrow flies where its archer sees it.
            case TraceableEntity thrown when thrown.getOwner() instanceof ServerPlayer || thrown.getOwner() instanceof SeesSites ->
                    of(thrown.getOwner());
            default -> null;
        };
    }

    /** The view of an entity that is near a place which it sees in another way than the world; null for all others. */
    public static @Nullable SiteView near(Entity entity, AABB box) {
        SiteView view = of(entity);
        if (view == null) return null;
        for (LookBlocks look : view.looks()) {
            var area = look.area();
            // A block more, because fences are higher than their blocks.
            if (box.minX <= area.x2() + 2 && box.maxX >= area.x1() - 1 && box.minZ <= area.z2() + 2 && box.maxZ >= area.z1() - 1
                    && box.minY <= area.y2() + 3 && box.maxY >= area.y1() - 1) return view;
        }
        return null;
    }

    /** The blocks around an entity as it sees them. */
    public static BlockGetter blocks(Entity entity) {
        SiteView view = of(entity);
        return view == null ? entity.level() : view.over(entity.level());
    }

    /** Whether a body would be in a block that the entity sees. */
    public static boolean collides(Entity entity, AABB body) {
        return Walls.around(entity, blocks(entity), body).stream().anyMatch(shape -> Walls.meets(shape, body));
    }

    /** Where a player looks. */
    static HitResult pick(ServerPlayer player) {
        Vec3 from = player.getEyePosition(), to = from.add(player.getViewVector(1).scale(player.blockInteractionRange()));
        return blocks(player).clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, CollisionContext.of(player)));
    }

    /** Whether a block of a look does something to those who touch it: only what burns or stings. */
    public static boolean hurts(BlockState seen) {
        Block block = seen.getBlock();
        return block instanceof BaseFireBlock || block instanceof CampfireBlock || block instanceof CactusBlock || block instanceof SweetBerryBushBlock;
    }

    /** Whether somebody has their head in a block that they see. */
    public static boolean isInWall(Entity entity, SiteView view) {
        if (entity.noPhysics) return false;
        double width = entity.getBbWidth() * 0.8F;
        AABB head = AABB.ofSize(entity.getEyePosition(), width, 1.0E-6, width);
        BlockGetter seen = view.over(entity.level());
        return BlockPos.betweenClosedStream(head).anyMatch(pos -> {
            BlockState state = seen.getBlockState(pos);
            return !state.isAir() && state.isSuffocating(seen, pos)
                    && Walls.meets(state.getCollisionShape(seen, pos).move(pos.getX(), pos.getY(), pos.getZ()), head);
        });
    }
}

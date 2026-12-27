package com.storynpcs.dungeon;

import com.storynpcs.domain.region.RegionArea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** Shows players where to go: a golden line around an area, and sparks on a block that they have to use. */
final class PlaceMarks {

    private static final ParticleOptions LINE = new DustParticleOptions(new Vector3f(1, 0.8F, 0.25F), 1.2F);
    /** Farther away nobody sees such a small thing. */
    private static final int FAR = 48;
    /** A large area gets a thinner line, not more particles. */
    private static final int MOST = 120;

    private PlaceMarks() {}

    /** The line is at the height of the feet of each player, so that stairs and slopes do not hide it. */
    static void around(ServerPlayer player, RegionArea area) {
        int width = area.x2() - area.x1() + 1, length = area.z2() - area.z1() + 1;
        double y = Mth.clamp(player.getY(), area.y1(), area.y2() + 1.0) + 0.15;
        int step = Math.max(1, 2 * (width + length) / MOST);
        for (int along = 0; along <= width; along += step) {
            dot(player, area.x1() + along, y, area.z1());
            dot(player, area.x1() + along, y, area.z2() + 1);
        }
        for (int along = step; along < length; along += step) {
            dot(player, area.x1(), y, area.z1() + along);
            dot(player, area.x2() + 1, y, area.z1() + along);
        }
    }

    private static void dot(ServerPlayer player, double x, double y, double z) {
        if (player.distanceToSqr(x, y, z) < FAR * FAR) player.serverLevel().sendParticles(player, LINE, true, x, y, z, 1, 0, 0, 0, 0);
    }

    static void on(ServerPlayer player, BlockPos block) {
        if (player.distanceToSqr(block.getX(), block.getY(), block.getZ()) > FAR * FAR) return;
        player.serverLevel().sendParticles(player, ParticleTypes.WAX_ON, true, block.getX() + 0.5, block.getY() + 0.5, block.getZ() + 0.5,
                3, 0.35, 0.35, 0.35, 0);
    }
}

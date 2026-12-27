package com.storynpcs.dungeon;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.region.RegionArea;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * A piece of land for one copy of a dungeon. It is used again and again, so the next copy only has to
 * change what is different. What is known about it stays over a restart.
 */
final class Copy {

    enum Use {
        /** Something may still stand here. */
        FREE,
        /** A party plays here. */
        PLAY,
        /** Its owner builds here. */
        EDIT
    }

    @JsonProperty
    Dungeon.Sky sky = Dungeon.Sky.NIGHT;

    @JsonProperty
    int number;

    @JsonProperty
    Use use = Use.FREE;

    /** What stands here, or stood here last. */
    @JsonProperty
    @Nullable NamespacedId dungeon;

    /** EDIT: who opened it. */
    @JsonProperty
    @Nullable UUID owner;

    /** Every block that is not air is in here, counted from the corner; null for empty land. */
    @JsonProperty
    @Nullable RegionArea built;

    @SuppressWarnings("unused") // for reading
    private Copy() {}

    Copy(Dungeon.Sky sky, int number) {
        this.sky = sky;
        this.number = number;
    }

    BlockPos corner() { return DungeonLand.corner(number); }

    /** Something was built here, by whomever. */
    void grow(BlockPos at) {
        BlockPos corner = corner();
        grow(new RegionArea(at.getX() - corner.getX(), at.getY(), at.getZ() - corner.getZ(),
                at.getX() - corner.getX(), at.getY(), at.getZ() - corner.getZ()));
    }

    void grow(@Nullable RegionArea more) {
        if (more == null) return;
        built = built == null ? more : new RegionArea(Math.min(built.x1(), more.x1()), Math.min(built.y1(), more.y1()),
                Math.min(built.z1(), more.z1()), Math.max(built.x2(), more.x2()), Math.max(built.y2(), more.y2()),
                Math.max(built.z2(), more.z2()));
    }

    // ---- places ----

    Vec3 place(double x, double y, double z) { return new Vec3(corner().getX() + x, y, corner().getZ() + z); }

    BlockPos block(double x, double y, double z) {
        return new BlockPos(corner().getX() + Mth.floor(x), Mth.floor(y), corner().getZ() + Mth.floor(z));
    }

    /** The same box in the world. */
    RegionArea inWorld(RegionArea area) {
        int x = corner().getX(), z = corner().getZ();
        return new RegionArea(area.x1() + x, area.y1(), area.z1() + z, area.x2() + x, area.y2(), area.z2() + z);
    }

    boolean isOnLand(double x, double z) { return DungeonLand.cornerNear(x, z).equals(corner()); }
}

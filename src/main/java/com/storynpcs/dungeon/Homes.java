package com.storynpcs.dungeon;

import com.fasterxml.jackson.annotation.JsonProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.PlayerRespawnLogic;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Where players were before they went into a dungeon. Nobody forgets it when the server stops. */
final class Homes {

    /** A place in the world. */
    static final class Home {
        @JsonProperty String dimension = "";
        @JsonProperty double x;
        @JsonProperty double y;
        @JsonProperty double z;
        @JsonProperty float yaw;
        @JsonProperty float pitch;
    }

    @JsonProperty
    Map<UUID, Home> players = new HashMap<>();

    /** Remembers where a player stands, unless that is in a dungeon already. */
    void remember(ServerPlayer player) {
        if (DungeonLand.isDungeon(player.level())) return;
        Home home = new Home();
        home.dimension = player.level().dimension().location().toString();
        home.x = player.getX();
        home.y = player.getY();
        home.z = player.getZ();
        home.yaw = player.getYRot();
        home.pitch = player.getXRot();
        players.put(player.getUUID(), home);
    }

    /** Back to where the player came from, or to the spawn of the world when nobody knows. */
    void bringBack(ServerPlayer player) {
        Home home = players.remove(player.getUUID());
        ResourceLocation name = home == null ? null : ResourceLocation.tryParse(home.dimension);
        ServerLevel level = name == null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, name));
        if (level == null) {
            level = player.server.overworld();
            var spawn = level.getSharedSpawnPos();
            Move.to(player, level, Vec3.atBottomCenterOf(freeSpot(player, level, spawn)), level.getSharedSpawnAngle(), 0);
        } else {
            Move.to(player, level, new Vec3(home.x, home.y, home.z), home.yaw, home.pitch);
        }
    }

    /** The spawn itself, or the ground near it when something was built there. */
    private static BlockPos freeSpot(ServerPlayer player, ServerLevel level, BlockPos spawn) {
        if (level.noCollision(player.getDimensions(player.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(spawn)))) return spawn;
        BlockPos ground = PlayerRespawnLogic.getSpawnPosInChunk(level, new ChunkPos(spawn));
        return ground != null ? ground : level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn);
    }
}

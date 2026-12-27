package com.storynpcs.dungeon;

import com.fasterxml.jackson.annotation.JsonProperty;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
        home.dimension = player.level().dimension().identifier().toString();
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
        Identifier name = home == null ? null : Identifier.tryParse(home.dimension);
        ServerLevel level = name == null ? null : player.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, name));
        if (level == null) {
            level = player.level().getServer().overworld();
            var spawn = level.getRespawnData();
            if (level.getServer().getLevel(spawn.dimension()) instanceof ServerLevel start) level = start;
            Move.to(player, level, Vec3.atBottomCenterOf(player.adjustSpawnLocation(level, spawn.pos())), spawn.yaw(), 0);
        } else {
            Move.to(player, level, new Vec3(home.x, home.y, home.z), home.yaw, home.pitch);
        }
    }
}

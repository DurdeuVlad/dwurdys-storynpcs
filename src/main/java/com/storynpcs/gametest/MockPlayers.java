package com.storynpcs.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Test players that are really logged in. The game's own ones have no channel on 1.20.1, so Forge cannot send to them. */
final class MockPlayers {

    private MockPlayers() {}

    static ServerPlayer join(GameTestHelper helper) {
        return join(helper, true);
    }

    static ServerPlayer join(GameTestHelper helper, boolean creative) {
        var server = helper.getLevel().getServer();
        // A name of its own: commands find players by name, and another test may have left one behind.
        UUID id = UUID.randomUUID();
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(),
                new GameProfile(id, "test-" + id.toString().substring(0, 8))) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return creative;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player);
        return player;
    }
}

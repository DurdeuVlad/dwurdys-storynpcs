package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAttachments;
import com.storynpcs.config.ServerSettings;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * How many coins are in the wallet of the player who gets this, and what the server calls them: the game
 * itself tells settings only to those who join.
 */
public record ClientboundWalletPayload(int coins, boolean hasWallets, String name, String nameOne) implements CustomPacketPayload {

    public static final Type<ClientboundWalletPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "wallet"));

    public static final StreamCodec<ByteBuf, ClientboundWalletPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ClientboundWalletPayload::coins,
            ByteBufCodecs.BOOL, ClientboundWalletPayload::hasWallets,
            ByteBufCodecs.STRING_UTF8, ClientboundWalletPayload::name,
            ByteBufCodecs.STRING_UTF8, ClientboundWalletPayload::nameOne,
            ClientboundWalletPayload::new);

    public static ClientboundWalletPayload of(int coins) {
        return new ClientboundWalletPayload(coins, ServerSettings.COINS_WALLET.get(),
                ServerSettings.COINS_NAME.get(), ServerSettings.COINS_NAME_ONE.get());
    }

    void accept(Player player) {
        player.setData(StoryNpcsAttachments.WALLET, coins);
        ServerSettings.followServer(ServerSettings.COINS_WALLET, hasWallets);
        ServerSettings.followServer(ServerSettings.COINS_NAME, name);
        ServerSettings.followServer(ServerSettings.COINS_NAME_ONE, nameOne);
    }

    @Override
    public Type<ClientboundWalletPayload> type() { return TYPE; }
}

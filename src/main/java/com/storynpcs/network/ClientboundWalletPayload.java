package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAttachments;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** How many coins are in the wallet of the player who gets this. */
public record ClientboundWalletPayload(int coins) implements CustomPacketPayload {

    public static final Type<ClientboundWalletPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "wallet"));

    public static final StreamCodec<ByteBuf, ClientboundWalletPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(ClientboundWalletPayload::new, ClientboundWalletPayload::coins);

    void accept(Player player) {
        player.setData(StoryNpcsAttachments.WALLET, coins);
    }

    @Override
    public Type<ClientboundWalletPayload> type() { return TYPE; }
}

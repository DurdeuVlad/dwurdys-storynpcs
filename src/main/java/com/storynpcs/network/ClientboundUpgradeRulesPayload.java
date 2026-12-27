package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.runtime.smith.UpgradeRules;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: what a level of an item is worth, after somebody changed the settings. */
public record ClientboundUpgradeRulesPayload(UpgradeRules rules) implements CustomPacketPayload {

    public static final Type<ClientboundUpgradeRulesPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "upgrade_rules"));

    public static final StreamCodec<ByteBuf, ClientboundUpgradeRulesPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, UpgradeRules::percent,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), UpgradeRules::attributes,
            ByteBufCodecs.BOOL, UpgradeRules::ranged,
            ByteBufCodecs.BOOL, UpgradeRules::mining,
            UpgradeRules::new).map(ClientboundUpgradeRulesPayload::new, ClientboundUpgradeRulesPayload::rules);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

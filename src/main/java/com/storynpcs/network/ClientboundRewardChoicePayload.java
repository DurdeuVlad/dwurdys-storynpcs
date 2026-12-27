package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/**
 * Server to client: rewards of which the player can pick one.
 *
 * @param from what gave them, such as the title of a quest
 * @param more how many other choices wait behind this one
 */
public record ClientboundRewardChoicePayload(UUID id, String from, List<Option> options, int more)
        implements CustomPacketPayload {

    private static final int MAX_OPTIONS = 64;

    /** @param isItem whether the icon is the reward itself, and not a sign for something else */
    public record Option(Component text, ItemStack icon, boolean isItem) {}

    public static final Type<ClientboundRewardChoicePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StoryNpcs.MOD_ID, "reward_choice"));

    private static final StreamCodec<RegistryFriendlyByteBuf, Option> OPTION = StreamCodec.composite(
            ComponentSerialization.TRUSTED_STREAM_CODEC, Option::text,
            ItemStack.OPTIONAL_STREAM_CODEC, Option::icon,
            ByteBufCodecs.BOOL, Option::isItem,
            Option::new);

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientboundRewardChoicePayload> STREAM_CODEC =
            StreamCodec.composite(
                    UUIDUtil.STREAM_CODEC, ClientboundRewardChoicePayload::id,
                    ByteBufCodecs.STRING_UTF8, ClientboundRewardChoicePayload::from,
                    OPTION.apply(ByteBufCodecs.list(MAX_OPTIONS)), ClientboundRewardChoicePayload::options,
                    ByteBufCodecs.VAR_INT, ClientboundRewardChoicePayload::more,
                    ClientboundRewardChoicePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import com.storynpcs.compat.net.CustomPacketPayload;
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
            new Type<>(new ResourceLocation(StoryNpcs.MOD_ID, "reward_choice"));

    private static final StreamCodec<ByteBuf, Option> OPTION = StreamCodec.composite(
            ByteBufCodecs.COMPONENT, Option::text,
            ByteBufCodecs.ITEM_STACK, Option::icon,
            ByteBufCodecs.BOOL, Option::isItem,
            Option::new);

    public static final StreamCodec<ByteBuf, ClientboundRewardChoicePayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.UUID, ClientboundRewardChoicePayload::id,
                    ByteBufCodecs.STRING_UTF8, ClientboundRewardChoicePayload::from,
                    OPTION.apply(ByteBufCodecs.list(MAX_OPTIONS)), ClientboundRewardChoicePayload::options,
                    ByteBufCodecs.VAR_INT, ClientboundRewardChoicePayload::more,
                    ClientboundRewardChoicePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

package com.storynpcs.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * How far blacksmiths have brought an item, kept on the item as {@code storynpcs:upgrade}. What a level
 * is worth is a rule of the server, see {@link com.storynpcs.runtime.smith.UpgradeRules}.
 *
 * @param failures tries that did not work since the last one that did
 */
public record GearUpgrade(int level, int failures) {

    public static final GearUpgrade NONE = new GearUpgrade(0, 0);

    /** A number out of range is brought into it: a codec that refuses it would lose the whole item. */
    public GearUpgrade {
        level = Math.clamp(level, 0, BlacksmithRole.MAX_LEVEL);
        failures = Math.clamp(failures, 0, 100);
    }

    private static final Codec<GearUpgrade> CODEC = RecordCodecBuilder.create(all -> all.group(
            Codec.INT.optionalFieldOf("level", 0).forGetter(GearUpgrade::level),
            Codec.INT.optionalFieldOf("failures", 0).forGetter(GearUpgrade::failures)).apply(all, GearUpgrade::new));

    private static final StreamCodec<ByteBuf, GearUpgrade> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GearUpgrade::level, ByteBufCodecs.VAR_INT, GearUpgrade::failures, GearUpgrade::new);

    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, StoryNpcs.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GearUpgrade>> TYPE =
            COMPONENTS.registerComponentType("upgrade", type -> type.persistent(CODEC).networkSynchronized(STREAM_CODEC));

    public static void register(IEventBus modEventBus) { COMPONENTS.register(modEventBus); }

    public static GearUpgrade of(ItemStack stack) { return stack.getOrDefault(TYPE.get(), NONE); }

    public void putOn(ItemStack stack) {
        if (equals(NONE)) stack.remove(TYPE.get());
        else stack.set(TYPE.get(), this);
    }

    public GearUpgrade failed(boolean losesLevel) {
        return new GearUpgrade(losesLevel ? level - 1 : level, failures + 1);
    }
}

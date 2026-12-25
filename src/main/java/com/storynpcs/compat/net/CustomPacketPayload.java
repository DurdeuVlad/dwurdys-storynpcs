package com.storynpcs.compat.net;

import net.minecraft.resources.ResourceLocation;

/** A packet of this mod, named by its {@link Type}. Same shape as in Minecraft 1.20.5 and later. */
public interface CustomPacketPayload {

    Type<? extends CustomPacketPayload> type();

    record Type<T extends CustomPacketPayload>(ResourceLocation id) {}
}

package com.storynpcs;

import net.neoforged.bus.api.IEventBus;

/** Replaces the mod's class of this name: Paper has no attachments, see StoryNpcsAccess and Money. */
public final class StoryNpcsAttachments {
    static final Object MOD_HANDLE = new Object();

    private StoryNpcsAttachments() {}

    public static void register(IEventBus modEventBus) {}
}

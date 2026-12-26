package com.storynpcs;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

/** Replaces the mod's class of this name, which keeps its handle on NeoForge's level attachments. */
public final class StoryNpcsAccess {
    private static StoryNpcs mod;

    private StoryNpcsAccess() {}

    /** Set while the plugin is on. */
    public static void set(StoryNpcs running) { mod = running; }

    public static StoryNpcs mod(LevelAccessor level) { return level == null ? null : mod; }

    public static StoryNpcs mod(Entity entity) { return entity == null ? null : mod; }

    public static StoryNpcs mod(MinecraftServer server) { return server == null ? null : mod; }

    public static StoryNpcs require(LevelAccessor level) { return require(mod(level)); }

    public static StoryNpcs require(MinecraftServer server) { return require(mod(server)); }

    public static StoryNpcs require(Entity entity) { return require(mod(entity)); }

    private static StoryNpcs require(StoryNpcs found) {
        if (found == null) throw new IllegalStateException("StoryNPCs is not running");
        return found;
    }
}

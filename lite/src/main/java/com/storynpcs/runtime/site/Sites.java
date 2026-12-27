package com.storynpcs.runtime.site;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.site.Look;
import com.storynpcs.history.FileHistory;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.UUID;

/**
 * Places that look different for each player need the mod: the server has to know another ground under each of
 * them, which Paper has no way for. Here everybody sees the world. The files of sites are kept, so that a zone
 * from the mod can be saved again with them.
 */
public final class Sites {
    private @Nullable SiteFiles files;

    public Sites(StoryNpcs mod) {}

    public void openFiles(Path definitionsRoot, FileHistory history) { files = new SiteFiles(definitionsRoot, history); }

    public @Nullable SiteFiles files() { return files; }

    public long revision() { return 0; }

    public boolean inUse() { return false; }

    public void reload() {}

    public void onServerTick(MinecraftServer server) {}

    public void clear() { files = null; }

    public String lookOf(UUID player, NamespacedId site) { return Look.WORLD; }

    public @Nullable SiteView viewOf(StoryNpcEntity npc, NpcDefinition definition) { return null; }
}

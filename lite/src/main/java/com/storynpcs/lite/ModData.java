package com.storynpcs.lite;

import com.storynpcs.StoryNpcs;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The mod's data files, such as its buildings and lists of names. The game reads them from a mod
 * by itself, but not from a plugin. A data pack of the server still wins, as with the mod.
 */
public final class ModData {
    /** The name NeoForge gives them, by which the mod tells its own files from those of a data pack. */
    private static final String PACK = "mod/" + StoryNpcs.MOD_ID;

    private static MultiPackResourceManager own;

    private final MinecraftServer server;

    private ModData(MinecraftServer server) {
        this.server = server;
    }

    static void open(Path pluginFile) {
        var pack = new FilePackResources.FileResourcesSupplier(pluginFile).openPrimary(
                new PackLocationInfo(PACK, Component.literal("StoryNPCs"), PackSource.BUILT_IN, Optional.empty()));
        own = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(pack));
    }

    static void close() {
        if (own != null) own.close();
        own = null;
    }

    public static ModData of(MinecraftServer server) {
        return new ModData(server);
    }

    public Map<Identifier, Resource> listResources(String folder, Predicate<Identifier> which) {
        Map<Identifier, Resource> all = new LinkedHashMap<>(own.listResources(folder, which));
        all.putAll(server.getResourceManager().listResources(folder, which));
        return all;
    }

    public Optional<Resource> getResource(Identifier id) {
        return server.getResourceManager().getResource(id).or(() -> own.getResource(id));
    }
}

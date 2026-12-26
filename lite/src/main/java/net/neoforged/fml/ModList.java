package net.neoforged.fml;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Which mods are there: StoryNPCs, and Paper in the place of the loader. */
public final class ModList {
    private static final ModList LIST = new ModList();
    private final Map<String, ModContainer> mods = new HashMap<>();

    private ModList() {}

    public static ModList get() { return LIST; }

    public void add(String id, String version) { mods.put(id, new ModContainer(version)); }

    public boolean isLoaded(String id) { return mods.containsKey(id); }

    public Optional<ModContainer> getModContainerById(String id) { return Optional.ofNullable(mods.get(id)); }
}

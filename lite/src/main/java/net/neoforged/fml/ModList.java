package net.neoforged.fml;

import net.neoforged.neoforgespi.language.IModInfo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Which mods are there: StoryNPCs, and Paper in the place of the loader. */
public final class ModList {
    private static final ModList LIST = new ModList();
    private final Map<String, ModContainer> mods = new HashMap<>();

    private ModList() {}

    public static ModList get() { return LIST; }

    public void add(ModContainer mod) { mods.put(mod.getModInfo().getModId(), mod); }

    public List<IModInfo> getMods() { return mods.values().stream().map(ModContainer::getModInfo).toList(); }

    public boolean isLoaded(String id) { return mods.containsKey(id); }

    public Optional<ModContainer> getModContainerById(String id) { return Optional.ofNullable(mods.get(id)); }
}

package com.storynpcs.runtime;

import com.storynpcs.script.api.ScriptHostApi;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What scripts remember about players and about the world as a whole. It is
 * saved with the world. What they remember about an NPC is saved with that NPC.
 */
public final class ScriptMemory extends SavedData {

    private static final String FILE = "storynpcs_script_data";

    private final CompoundTag world;
    private final Map<UUID, CompoundTag> players = new HashMap<>();

    private ScriptMemory(CompoundTag world) {
        this.world = world;
    }

    public static ScriptMemory of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(() -> new ScriptMemory(new CompoundTag()), ScriptMemory::load), FILE);
    }

    /** @param player whom it is about, or {@code null} for the world */
    @Nullable
    public Object recall(@Nullable UUID player, String key) {
        CompoundTag about = player == null ? world : players.get(player);
        return about == null ? null : read(about, key);
    }

    /** @return false when there is no room for one more key */
    public boolean remember(@Nullable UUID player, String key, @Nullable Object value) {
        CompoundTag about = player == null ? world : players.computeIfAbsent(player, id -> new CompoundTag());
        int most = player == null ? ScriptHostApi.MAX_WORLD_DATA_KEYS : ScriptHostApi.MAX_DATA_KEYS;
        if (!write(about, key, value, most)) return false;
        if (player != null && about.isEmpty()) players.remove(player);
        setDirty();
        return true;
    }

    /** Adds what is not known yet, for example from another mod; returns whether that was anything. */
    public boolean add(@Nullable UUID player, CompoundTag more) {
        boolean added = false;
        for (String key : more.getAllKeys()) {
            Object value = read(more, key);
            if (value != null && recall(player, key) == null) added |= remember(player, key, value);
        }
        return added;
    }

    // ---- values ----

    /** Text, a {@code Double}, a {@code Boolean}, or null. */
    @Nullable
    public static Object read(CompoundTag data, String key) {
        return switch (data.getTagType(key)) {
            case Tag.TAG_STRING -> data.getString(key);
            case Tag.TAG_BYTE -> data.getBoolean(key);
            case Tag.TAG_DOUBLE -> data.getDouble(key);
            default -> null;
        };
    }

    /** @return false when there is no room for one more key */
    public static boolean write(CompoundTag data, String key, @Nullable Object value, int most) {
        if (value == null) {
            data.remove(key);
        } else if (!data.contains(key) && data.size() >= most) {
            return false;
        } else if (value instanceof Double number) {
            data.putDouble(key, number);
        } else if (value instanceof Boolean yes) {
            data.putBoolean(key, yes);
        } else {
            data.putString(key, value.toString());
        }
        return true;
    }

    // ---- saving ----

    private static ScriptMemory load(CompoundTag saved, HolderLookup.Provider registries) {
        ScriptMemory memory = new ScriptMemory(saved.getCompound("world"));
        CompoundTag players = saved.getCompound("players");
        for (String player : players.getAllKeys()) {
            memory.players.put(UUID.fromString(player), players.getCompound(player));
        }
        return memory;
    }

    @Override
    public CompoundTag save(CompoundTag saved, HolderLookup.Provider registries) {
        saved.put("world", world);
        CompoundTag all = new CompoundTag();
        players.forEach((player, data) -> all.put(player.toString(), data));
        saved.put("players", all);
        return saved;
    }
}

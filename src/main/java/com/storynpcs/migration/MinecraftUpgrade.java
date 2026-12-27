package com.storynpcs.migration;

import com.mojang.datafixers.DSL;
import com.mojang.datafixers.DataFixUtils;
import com.mojang.serialization.Dynamic;
import com.storynpcs.StoryNpcs;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;

import java.util.Map;
import java.util.TreeMap;

/**
 * Brings blocks, their contents and entities that StoryNPCs keeps in files of its own to the
 * format of this Minecraft. The game does that for the world, but not for the files of mods, and
 * it reads old data without an error as something plain: a sword without its name, a potion
 * without its effect.
 */
public final class MinecraftUpgrade {

    /** The name of the number that says which Minecraft wrote a file, as the game has it in its own files. */
    public static final String DATA_VERSION = "DataVersion";
    public static final int MINECRAFT_1_20_1 = 3465;
    /** Minecraft 1.13. What is older has other names for everything, see {@code LegacyBlockTable}. */
    private static final int OLDEST = 1519;

    private MinecraftUpgrade() {}

    public static int currentVersion() {
        SharedConstants.tryDetectVersion();
        return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
    }

    /** @param version of the Minecraft that wrote it; 0 if nobody knows */
    public static boolean isOld(int version) { return version >= OLDEST && version < currentVersion(); }

    /** The conversion that the game does for its own files. */
    public static Tag update(DSL.TypeReference type, Tag old, int version) {
        return DataFixers.getDataFixer().update(type, new Dynamic<>(NbtOps.INSTANCE, old), version, currentVersion())
                .getValue();
    }

    /** @param state as a command has it, such as {@code minecraft:oak_stairs[facing=east]} */
    public static String blockState(String state, int version) {
        if (!isOld(version)) return state;
        int bracket = state.indexOf('[');
        CompoundTag old = new CompoundTag();
        old.putString("Name", bracket < 0 ? state : state.substring(0, bracket));
        if (bracket >= 0 && state.endsWith("]")) {
            CompoundTag properties = new CompoundTag();
            for (String one : state.substring(bracket + 1, state.length() - 1).split(",")) {
                int equals = one.indexOf('=');
                if (equals > 0) properties.putString(one.substring(0, equals).trim(), one.substring(equals + 1).trim());
            }
            old.put("Properties", properties);
        }
        CompoundTag current = blockState(old, version);
        if (current.equals(old)) return state;
        Map<String, String> properties = new TreeMap<>();
        CompoundTag saved = current.getCompound("Properties");
        for (String name : saved.getAllKeys()) properties.put(name, saved.getString(name));
        return current.getString("Name") + (properties.isEmpty() ? ""
                : properties.toString().replace('{', '[').replace('}', ']').replace(" ", ""));
    }

    /** @param state as the game writes it, with {@code Name} and {@code Properties} */
    public static CompoundTag blockState(CompoundTag state, int version) {
        return isOld(version) ? converted(References.BLOCK_STATE, state, version) : state;
    }

    /**
     * @param id   what kind of block entity it is, such as {@code minecraft:chest}
     * @param data what it holds, without its id and position
     */
    public static CompoundTag blockEntity(String id, CompoundTag data, int version) {
        if (!isOld(version) || !knows(References.BLOCK_ENTITY, id, version)) return data;
        CompoundTag old = data.copy();
        old.putString("id", id);
        CompoundTag current = converted(References.BLOCK_ENTITY, old, version);
        if (current == old) return data;
        current.remove("id");
        return current;
    }

    /** @param entity with its id, and with whoever rides on it */
    public static CompoundTag entity(CompoundTag entity, int version) {
        return isOld(version) && knows(References.ENTITY, entity.getString("id"), version)
                ? converted(References.ENTITY_TREE, entity, version) : entity;
    }

    /** Those of most mods stay as they are, also in the world. The conversion would only complain about each of them. */
    private static boolean knows(DSL.TypeReference type, String id, int version) {
        return DataFixers.getDataFixer().getSchema(DataFixUtils.makeKey(version)).findChoiceType(type).types().containsKey(id);
    }

    private static CompoundTag converted(DSL.TypeReference type, CompoundTag old, int version) {
        try {
            return update(type, old.copy(), version) instanceof CompoundTag current ? current : old;
        } catch (RuntimeException e) {
            StoryNpcs.LOGGER.warn("Data of an older Minecraft stays as it is: {} ({})", old, e.toString());
            return old;
        }
    }

    /**
     * For data that does not say who wrote it: whether it holds items as Minecraft had them before
     * 1.20.5, with {@code Count} and {@code tag}, and none as they are since.
     */
    public static boolean holdsOldItems(Tag data) { return holds(data, true) && !holds(data, false); }

    private static boolean holds(Tag data, boolean old) {
        if (data instanceof ListTag list) return list.stream().anyMatch(one -> holds(one, old));
        if (!(data instanceof CompoundTag compound)) return false;
        if (compound.contains("id", Tag.TAG_STRING) && (old ? compound.contains("Count", Tag.TAG_ANY_NUMERIC)
                : compound.contains("count", Tag.TAG_ANY_NUMERIC) || compound.contains("components", Tag.TAG_COMPOUND))) return true;
        return compound.getAllKeys().stream().anyMatch(key -> holds(compound.get(key), old));
    }
}

package com.storynpcs.lite.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import com.storynpcs.entity.SavedTags;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.function.Consumer;

/**
 * How an NPC is kept in a chunk: as the vanilla entity it is shown as, with everything about it
 * in the Bukkit data of that entity. So a world opens without the plugin, a Minecraft update can
 * convert the chunk, and {@link Loading} makes the NPC out of it again.
 */
public final class Saved {
    private static final String BUKKIT = "BukkitValues";
    public static final String KEY = "storynpcs:npc";

    private Saved() {}

    static void write(Entity entity, ValueOutput output, Consumer<ValueOutput> superSave) {
        TagValueOutput collected = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        superSave.accept(collected);
        CompoundTag whole = collected.buildResult();
        CompoundTag shell = whole.copy();
        whole.remove("Passengers");
        CompoundTag bukkit = new CompoundTag();
        bukkit.put(KEY, whole);
        shell.put(BUKKIT, bukkit);
        SavedTags.write(output, shell);
    }

    /** What {@link #write} kept, or the input itself when it is not from there. */
    static ValueInput unwrap(Entity entity, ValueInput input) {
        CompoundTag inside = SavedTags.read(input).getCompoundOrEmpty(BUKKIT).getCompoundOrEmpty(KEY);
        return inside.isEmpty() ? input
                : TagValueInput.create(ProblemReporter.DISCARDING, entity.registryAccess(), inside);
    }
}

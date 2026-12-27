package com.storynpcs.item;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.runtime.smith.UpgradeBonus;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;

/**
 * Replaces the mod's class of this name. There the level is an item component of its own, which a
 * client without the mod could not read. Here it is custom data, and what it is worth is written
 * on the item in Minecraft's own components, see {@link UpgradeBonus}.
 *
 * @param failures tries that did not work since the last one that did
 */
public record GearUpgrade(int level, int failures) {
    public static final String ID = StoryNpcs.MOD_ID + ":upgrade";
    public static final GearUpgrade NONE = new GearUpgrade(0, 0);

    /** As in the mod, a number out of range is brought into it. */
    public GearUpgrade {
        level = Math.clamp(level, 0, BlacksmithRole.MAX_LEVEL);
        failures = Math.clamp(failures, 0, 100);
    }

    public static void register(IEventBus modEventBus) {}

    public static GearUpgrade of(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || !data.contains(ID) ? NONE : read(data.copyTag().getCompoundOrEmpty(ID));
    }

    private static GearUpgrade read(CompoundTag tag) { return new GearUpgrade(tag.getIntOr("level", 0), tag.getIntOr("failures", 0)); }

    private CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("level", level);
        tag.putInt("failures", failures);
        return tag;
    }

    public void putOn(ItemStack stack) {
        if (equals(NONE) && of(stack).equals(NONE)) return;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> {
            if (equals(NONE)) data.remove(ID);
            else data.put(ID, write());
        });
        UpgradeBonus.renew(stack);
    }

    public GearUpgrade failed(boolean losesLevel) {
        return new GearUpgrade(losesLevel ? level - 1 : level, failures + 1);
    }

    // ---- files that name the component of the mod ----

    private static JsonObject components(String text) {
        try {
            return text != null && text.contains(ID) && JsonParser.parseString(text) instanceof JsonObject all && all.has(ID) ? all : null;
        } catch (RuntimeException notJson) {
            return null;
        }
    }

    /** The components of an item as an author wrote them, without the one that Minecraft does not know. */
    static String without(String text) {
        JsonObject all = components(text);
        if (all == null) return text;
        all.remove(ID);
        return all.toString();
    }

    /** The level in the components that an author wrote. */
    static GearUpgrade in(String text) {
        JsonObject all = components(text);
        if (all == null || !(all.get(ID) instanceof JsonObject level)) return NONE;
        return new GearUpgrade(level.has("level") ? level.get("level").getAsInt() : 0, level.has("failures") ? level.get("failures").getAsInt() : 0);
    }

    /** A saved item of the mod, with its level where Lite looks for it. */
    static CompoundTag asData(CompoundTag saved) {
        CompoundTag level = saved.getCompoundOrEmpty("components").getCompoundOrEmpty(ID);
        if (level.isEmpty()) return saved;
        CompoundTag moved = saved.copy();
        CompoundTag components = moved.getCompoundOrEmpty("components");
        components.remove(ID);
        CompoundTag data = components.getCompoundOrEmpty("minecraft:custom_data");
        data.put(ID, level);
        components.put("minecraft:custom_data", data);
        return moved;
    }
}

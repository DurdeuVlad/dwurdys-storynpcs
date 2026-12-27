package com.storynpcs.item;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * How far blacksmiths have brought an item, kept on the item as {@code storynpcs:upgrade}. What a level
 * is worth is a rule of the server, see {@link com.storynpcs.runtime.smith.UpgradeRules}.
 *
 * @param failures tries that did not work since the last one that did
 */
public record GearUpgrade(int level, int failures) {

    public static final GearUpgrade NONE = new GearUpgrade(0, 0);

    /** A number out of range is brought into it: a codec that refuses it would lose the whole item. */
    public GearUpgrade {
        level = Mth.clamp(level, 0, BlacksmithRole.MAX_LEVEL);
        failures = Mth.clamp(failures, 0, 100);
    }

    /** The same name as the component of later versions. */
    public static final String KEY = StoryNpcs.MOD_ID + ":upgrade";

    public static GearUpgrade of(ItemStack stack) {
        CompoundTag saved = stack.getTagElement(KEY);
        return saved == null ? NONE : new GearUpgrade(saved.getInt("level"), saved.getInt("failures"));
    }

    /** Without a level nothing is left on the item, so that it stacks and sells like any other. */
    public void putOn(ItemStack stack) {
        if (equals(NONE)) {
            stack.removeTagKey(KEY);
            return;
        }
        CompoundTag saved = new CompoundTag();
        saved.putInt("level", level);
        saved.putInt("failures", failures);
        stack.addTagElement(KEY, saved);
    }

    public GearUpgrade failed(boolean losesLevel) {
        return new GearUpgrade(losesLevel ? level - 1 : level, failures + 1);
    }
}

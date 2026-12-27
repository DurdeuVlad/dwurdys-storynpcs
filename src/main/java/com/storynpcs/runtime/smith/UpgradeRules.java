package com.storynpcs.runtime.smith;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.item.GearUpgrade;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;
import java.util.List;

/**
 * What a level of an item is worth on this server. The same for every item and every blacksmith,
 * so that +5 means the same everywhere.
 *
 * @param percent    how much stronger each level makes an item
 * @param attributes ids, or {@code othermod:*}
 */
public record UpgradeRules(int percent, List<String> attributes, boolean ranged, boolean mining) {

    public static final UpgradeRules NONE = new UpgradeRules(0, List.of(), false, false);

    /** Items that blacksmiths take although their level does nothing by itself, for example for a quest. */
    public static final TagKey<Item> UPGRADABLE = tag("upgradable");
    public static final TagKey<Item> NOT_UPGRADABLE = tag("not_upgradable");

    /** What tools of other mods say they can do. */
    private static final List<ToolAction> DIGGING = List.of(ToolActions.PICKAXE_DIG, ToolActions.AXE_DIG,
            ToolActions.SHOVEL_DIG, ToolActions.HOE_DIG, ToolActions.SHEARS_DIG);

    private static TagKey<Item> tag(String name) {
        return TagKey.create(Registries.ITEM, new ResourceLocation("storynpcs", name));
    }

    public UpgradeRules {
        attributes = List.copyOf(attributes);
    }

    /** Those of the settings; only while a world is open. */
    static UpgradeRules ofSettings() {
        return new UpgradeRules(ServerSettings.BLACKSMITHS_PERCENT_PER_LEVEL.get().intValue(),
                ServerSettings.BLACKSMITHS_ATTRIBUTES.get(), ServerSettings.BLACKSMITHS_RANGED_DAMAGE.get(),
                ServerSettings.BLACKSMITHS_MINING_SPEED.get());
    }

    /** What a number of an item is multiplied by. */
    public double factor(int level) { return 1 + level * percent / 100.0; }

    double factor(ItemStack stack) { return factor(GearUpgrade.of(stack).level()); }

    /** Whether levels make this number of an item higher; what holds its wearer back never grows. */
    boolean raises(Attribute attribute, AttributeModifier modifier) {
        ResourceLocation key = ForgeRegistries.ATTRIBUTES.getKey(attribute);
        if (modifier.getAmount() <= 0 || key == null) return false;
        String id = key.toString();
        return attributes.contains(id) || attributes.contains(id.substring(0, id.indexOf(':') + 1) + "*");
    }

    boolean raisesShots(ItemStack stack) {
        return ranged && shoots(stack);
    }

    static boolean shoots(ItemStack stack) {
        return stack.getItem() instanceof ProjectileWeaponItem || stack.getItem() instanceof TridentItem;
    }

    boolean raisesMining(ItemStack stack) {
        return mining && (stack.getItem() instanceof DiggerItem || stack.getItem() instanceof ShearsItem
                || DIGGING.stream().anyMatch(stack::canPerformAction));
    }

    /** Whether a blacksmith can work on it at all. */
    public boolean isGear(ItemStack stack) {
        if (stack.isEmpty() || stack.getMaxStackSize() != 1 || stack.is(NOT_UPGRADABLE)) return false;
        return stack.is(UPGRADABLE) || raisesShots(stack) || raisesMining(stack)
                || Arrays.stream(EquipmentSlot.values()).anyMatch(slot -> stack.getAttributeModifiers(slot).entries().stream()
                        .anyMatch(entry -> raises(entry.getKey(), entry.getValue())));
    }
}

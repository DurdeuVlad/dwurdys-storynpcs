package com.storynpcs.runtime.smith;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.item.GearUpgrade;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Tool;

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

    private static TagKey<Item> tag(String name) {
        return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("storynpcs", name));
    }

    public UpgradeRules {
        attributes = attributes.stream().map(UpgradeRules::nameNow).toList();
    }

    /** Settings that come from a server on Minecraft 1.21.1 say {@code minecraft:generic.armor}. */
    private static String nameNow(String attribute) {
        return attribute.replaceFirst("^minecraft:(generic|player|zombie)\\.", "minecraft:");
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
    boolean raises(ItemAttributeModifiers.Entry entry) {
        if (entry.modifier().amount() <= 0) return false;
        String id = entry.attribute().getRegisteredName();
        return attributes.contains(id) || attributes.contains(id.substring(0, id.indexOf(':') + 1) + "*");
    }

    boolean raisesShots(ItemStack stack) {
        return ranged && (stack.getItem() instanceof ProjectileWeaponItem || stack.getItem() instanceof TridentItem);
    }

    /** Swords, maces and tridents count as tools for the game too, but nobody digs with them. */
    boolean raisesMining(ItemStack stack) {
        Tool tool = stack.get(DataComponents.TOOL);
        return mining && tool != null && !tool.rules().isEmpty() && !stack.is(ItemTags.SWORDS);
    }

    /** Whether a blacksmith can work on it at all. */
    public boolean isGear(ItemStack stack) {
        if (stack.isEmpty() || stack.getMaxStackSize() != 1 || stack.is(NOT_UPGRADABLE)) return false;
        return stack.is(UPGRADABLE) || raisesShots(stack) || raisesMining(stack)
                || stack.getAttributeModifiers().modifiers().stream().anyMatch(this::raises);
    }
}

package com.storynpcs.compat;

import com.google.gson.JsonParseException;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.item.GearUpgrade;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The extra data of an item (name, enchantments, dye) as text. Minecraft
 * 1.20.1 keeps it in one NBT tag; 1.21.1 keeps it in named components. NPC
 * files made on 1.21.1 hold the components, so the common ones are translated
 * and the item keeps its name and enchantments on this version.
 */
public final class ItemData {

    private ItemData() {}

    /** The stack's data as text, empty for a plain item. */
    public static String write(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || tag.isEmpty() ? "" : tag.toString();
    }

    /** Puts {@code text} on the stack; throws when it is not readable data. */
    public static void apply(ItemStack stack, String text) {
        CompoundTag tag;
        try {
            tag = toTag(TagParser.parseTag(text));
        } catch (CommandSyntaxException malformed) {
            throw new IllegalArgumentException(malformed.getMessage(), malformed);
        }
        if (!tag.isEmpty()) {
            stack.getOrCreateTag().merge(tag);
            sameTexts(stack.getTag());
        }
    }

    /** The name in the data, or null when there is none or the text is not readable data. */
    public static Component name(String text) {
        try {
            String name = toTag(TagParser.parseTag(text)).getCompound("display").getString("Name");
            return name.isBlank() ? null : Component.Serializer.fromJson(name);
        } catch (CommandSyntaxException | RuntimeException unreadable) {
            return null;
        }
    }

    /** A stack of {@code item} with this data; blank data makes a plain one. */
    public static ItemStack stack(Item item, int count, String data) {
        ItemStack stack = new ItemStack(item, count);
        if (data != null && !data.isBlank()) apply(stack, data);
        return stack;
    }

    /** Whether {@code stack} is the item, with exactly this data unless it is blank. */
    public static boolean matches(ItemStack stack, Item item, String data) {
        if (stack.isEmpty() || stack.getItem() != item) return false;
        return data == null || data.isBlank()
                || withoutNoDamage(stack).equals(withoutNoDamage(stack(item, 1, data)));
    }

    /** The stack's data as text, without the "Damage: 0" that every new tool carries on this version. */
    public static String writeSpecial(ItemStack stack) {
        CompoundTag tag = withoutNoDamage(stack);
        return tag.isEmpty() ? "" : tag.toString();
    }

    private static CompoundTag withoutNoDamage(ItemStack stack) {
        CompoundTag tag = stack.getTag() == null ? new CompoundTag() : stack.getTag().copy();
        if (tag.contains("Damage") && tag.getInt("Damage") == 0) tag.remove("Damage");
        sameTexts(tag);
        return tag;
    }

    /** Name and lore as this version writes them: one text can be written in many ways, and only equal ones stack. */
    private static void sameTexts(CompoundTag tag) {
        if (!tag.contains("display", Tag.TAG_COMPOUND)) return;
        CompoundTag display = tag.getCompound("display");
        if (display.contains("Name", Tag.TAG_STRING)) display.putString("Name", sameText(display.getString("Name")));
        if (display.contains("Lore", Tag.TAG_LIST)) {
            ListTag lore = display.getList("Lore", Tag.TAG_STRING);
            for (int i = 0; i < lore.size(); i++) lore.set(i, StringTag.valueOf(sameText(lore.getString(i))));
        }
    }

    private static String sameText(String json) {
        try {
            Component text = Component.Serializer.fromJson(json);
            return text == null ? json : Component.Serializer.toJson(text);
        } catch (JsonParseException notAText) {
            return json;
        }
    }

    /** A stack written by {@link ItemStack#save}, or null when its item does not exist. */
    public static ItemStack read(CompoundTag saved) {
        ItemStack stack = ItemStack.of(saved);
        return stack.isEmpty() ? null : stack;
    }

    /** Keys with a namespace are 1.21 components; anything else already is a 1.20.1 tag. */
    static CompoundTag toTag(CompoundTag source) throws CommandSyntaxException {
        CompoundTag out = new CompoundTag();
        for (String key : source.getAllKeys()) {
            Tag value = source.get(key);
            if (key.startsWith("minecraft:")) {
                component(out, key.substring("minecraft:".length()), value);
            } else if (key.equals(GearUpgrade.KEY)) {
                out.put(key, value);
            } else if (key.indexOf(':') < 0 && !key.startsWith("!")) {
                out.put(key, value);
            }
        }
        return out;
    }

    private static void component(CompoundTag out, String name, Tag value) throws CommandSyntaxException {
        switch (name) {
            case "custom_name" -> child(out, "display").put("Name", value);
            case "item_name" -> { // what a datapack calls the item; the name from an anvil comes before it
                CompoundTag display = child(out, "display");
                if (!display.contains("Name")) display.put("Name", value);
            }
            case "lore" -> child(out, "display").put("Lore", value);
            case "dyed_color" -> child(out, "display").putInt("color",
                    number(value instanceof CompoundTag c ? c.get("rgb") : value));
            case "damage" -> out.putInt("Damage", number(value));
            case "repair_cost" -> out.putInt("RepairCost", number(value));
            case "custom_model_data" -> out.putInt("CustomModelData", number(value));
            case "unbreakable" -> out.putBoolean("Unbreakable", true);
            case "enchantments" -> out.put("Enchantments", enchantments(value));
            case "stored_enchantments" -> out.put("StoredEnchantments", enchantments(value));
            case "enchantment_glint_override" -> {
                // 1.20.1 has no glint switch; an empty enchantment gives the glint.
                if (number(value) != 0 && !out.contains("Enchantments")) {
                    ListTag glint = new ListTag();
                    glint.add(new CompoundTag());
                    out.put("Enchantments", glint);
                }
            }
            case "potion_contents" -> {
                if (value instanceof CompoundTag potion) {
                    if (potion.contains("potion")) out.put("Potion", potion.get("potion"));
                    if (potion.contains("custom_color")) out.put("CustomPotionColor", potion.get("custom_color"));
                } else {
                    out.put("Potion", value);
                }
            }
            case "custom_data" -> {
                if (value instanceof CompoundTag custom) out.merge(custom);
                else if (value instanceof StringTag text) out.merge(TagParser.parseTag(text.getAsString()));
            }
            default -> { }
        }
    }

    private static ListTag enchantments(Tag value) {
        ListTag list = new ListTag();
        if (value instanceof CompoundTag map) {
            CompoundTag levels = map.get("levels") instanceof CompoundTag nested ? nested : map;
            for (String id : levels.getAllKeys()) {
                if (!(levels.get(id) instanceof NumericTag level)) continue;
                CompoundTag entry = new CompoundTag();
                // Renamed in 1.20.5.
                entry.put("id", StringTag.valueOf(id.equals("minecraft:sweeping_edge") ? "minecraft:sweeping" : id));
                entry.putShort("lvl", level.getAsShort());
                list.add(entry);
            }
        }
        return list;
    }

    private static CompoundTag child(CompoundTag parent, String key) {
        if (!parent.contains(key, Tag.TAG_COMPOUND)) parent.put(key, new CompoundTag());
        return parent.getCompound(key);
    }

    private static int number(Tag value) {
        return value instanceof NumericTag n ? n.getAsInt() : 0;
    }
}

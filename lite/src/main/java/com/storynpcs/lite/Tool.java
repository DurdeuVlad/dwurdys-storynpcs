package com.storynpcs.lite;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** A tool of the mod: a vanilla item with a mark that says which one it is. */
public final class Tool {
    private static final String MARK = "storynpcs_tool";
    private static final Map<String, Tool> ALL = new LinkedHashMap<>();
    private static final Map<String, Item> SHOWN = Map.ofEntries(Map.entry("npc_wand", Items.STICK), Map.entry("npc_cloner", Items.PRISMARINE_SHARD),
            Map.entry("npc_path", Items.LEAD), Map.entry("npc_mounter", Items.SADDLE), Map.entry("npc_dialogue_wand", Items.FEATHER),
            Map.entry("nbt_book", Items.BOOK), Map.entry("npc_teleporter", Items.ENDER_PEARL), Map.entry("npc_remover", Items.SHEARS),
            Map.entry("npc_soulstone", Items.AMETHYST_SHARD), Map.entry("region_wand", Items.BREEZE_ROD),
            Map.entry("quest_board", Items.OAK_SIGN), Map.entry("ranking_board", Items.PAINTING));

    private final String id;
    private final ToolItem behavior;

    public Tool(String id, Function<ToolItem.Properties, ? extends ToolItem> maker) {
        this.id = id;
        behavior = maker.apply(new ToolItem.Properties());
        ALL.put(id, this);
    }

    public static Map<String, Tool> all() {
        com.storynpcs.item.StoryNpcsItems.register(null);
        return ALL;
    }

    /** The tool this item is, or null. */
    public static Tool of(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? null : all().get(data.copyTag().getStringOr(MARK, ""));
    }

    public static boolean isTool(ItemStack stack) { return of(stack) != null; }

    public String id() { return id; }

    public ToolItem behavior() { return behavior; }

    public boolean is(ItemStack stack) { return of(stack) == this; }

    public ItemStack toStack() {
        ItemStack stack = new ItemStack(SHOWN.get(id));
        CompoundTag mark = new CompoundTag();
        mark.putString(MARK, id);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(mark));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.ITEM_NAME, Texts.written(Component.translatable("item.storynpcs." + id).withStyle(ChatFormatting.GOLD)));
        List<Component> lines = new ArrayList<>();
        behavior.appendHoverText(stack, null, null, line -> lines.add(Texts.written(line).copy()
                .withStyle(style -> style.withItalic(false).applyTo(Style.EMPTY.withColor(ChatFormatting.GRAY)))), TooltipFlag.NORMAL);
        stack.set(DataComponents.LORE, new ItemLore(lines));
        return stack;
    }
}

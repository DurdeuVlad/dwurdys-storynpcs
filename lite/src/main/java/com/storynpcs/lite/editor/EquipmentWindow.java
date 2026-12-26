package com.storynpcs.lite.editor;

import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.editor.NpcEquipmentScreenModel;
import com.storynpcs.editor.NpcEquipmentScreenModel.Slot;
import com.storynpcs.lite.window.Chest;
import com.storynpcs.lite.window.Items;
import com.storynpcs.lite.window.Window;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What an NPC wears, holds and drops. An item of the author's own is copied, never taken. */
final class EquipmentWindow extends Chest {
    private static final String TEXT = "gui.storynpcs.npc_equipment.";
    private static final int DROPS_FROM = 2 * WIDTH;
    private static final int LOOT_MODE = 3 * WIDTH;
    private static final int AMOUNT = LOOT_MODE + 2;
    private static final int SAVE = LOOT_MODE + 6;
    private static final int BACK = LOOT_MODE + 8;

    private final NpcEditor editor;
    private final NpcEquipmentScreenModel model;

    EquipmentWindow(NpcEditor editor) {
        super(editor.desk.player, Component.translatableEscape(TEXT + "title",
                editor.session().npc().getDisplay().getName()), 4);
        this.editor = editor;
        model = new NpcEquipmentScreenModel(editor.session().npc());
    }

    @Override protected void fill() {
        ItemSlot[] worn = ItemSlot.values();
        for (int i = 0; i < worn.length; i++) {
            slot(i, Slot.of(worn[i]), Component.translatable(TEXT + "slot." + worn[i].name().toLowerCase(Locale.ROOT)));
        }
        for (int i = 0; i < NpcEquipmentScreenModel.DROP_SLOTS; i++) {
            slot(DROPS_FROM + i, Slot.ofDrop(i), Component.translatable(TEXT + "drop", i + 1));
        }
        control(LOOT_MODE, net.minecraft.world.item.Items.CHEST, Component.translatable(TEXT + "loot."
                + model.getLootMode().name().toLowerCase(Locale.ROOT)), () -> {
            model.cycleLootMode();
            redraw();
        });
        if (model.getSelected().isDrop() && model.selectedStack() != null) {
            control(AMOUNT, net.minecraft.world.item.Items.COMPARATOR, Component.translatable("gui.storynpcs.lite.drop_amount"), this::askAmount);
        }
        control(SAVE, net.minecraft.world.item.Items.LIME_DYE, Component.translatable(TEXT + "save"), () -> {
            editor.trySave();
            leave();
        });
        control(BACK, net.minecraft.world.item.Items.ARROW, Component.translatable(TEXT + "back"), this::leave);
    }

    private void leave() {
        player.getBukkitEntity().closeInventory();
        editor.again();
    }

    private void control(int place, Item item, Component name, Runnable action) {
        put(place, picture(new ItemStack(item), name, List.of()), action);
    }

    private void slot(int place, Slot slot, Component name) {
        NpcItemStack held = model.stackIn(slot);
        boolean selected = slot.equals(model.getSelected());
        List<Component> lines = new ArrayList<>();
        ItemStack item;
        if (held == null) {
            item = new ItemStack(selected ? net.minecraft.world.item.Items.LIME_STAINED_GLASS_PANE
                    : net.minecraft.world.item.Items.LIGHT_GRAY_STAINED_GLASS_PANE);
        } else {
            item = Items.icon(player, held.itemId().toString(), held.count(), held.components());
            lines.add(name.copy().withStyle(ChatFormatting.GRAY));
            if (slot.isDrop()) {
                lines.add(Component.translatable("gui.storynpcs.lite.drop_chance",
                        editor.session().npc().getInventory().getDrops().get(slot.drop()).getChancePercent())
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (selected) {
            lines.add(Component.translatable("gui.storynpcs.lite.click_to_copy").withStyle(ChatFormatting.YELLOW));
            item.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        put(place, picture(item, held == null ? name : null, lines), () -> {
            model.select(slot);
            redraw();
        });
        onRightClick(place, () -> {
            model.select(slot);
            model.clear(slot);
            redraw();
        });
    }

    @Override protected void ownItem(int slot) {
        ItemStack own = player.getInventory().getItem(slot);
        if (own.isEmpty()) return;
        model.put(NpcItemStack.of(Lists.idOf(own), own.getCount(), Lists.data(player, own).orElseGet(() -> {
            player.displayClientMessage(Component.translatable(TEXT + "details_lost").withStyle(ChatFormatting.YELLOW), false);
            return "";
        })));
        redraw();
    }

    private void askAmount() {
        player.getBukkitEntity().closeInventory();
        new Window(player, Component.translatable(TEXT + "drop", model.getSelected().drop() + 1))
                .line("count", Component.translatable(TEXT + "count"), String.valueOf(model.selectedStack().count()), 2)
                .line("chance", Component.translatable("gui.storynpcs.lite.drop_chance_label"), String.valueOf(model.chance()), 3)
                .button(Component.translatable(TEXT + "save"), null, answer -> {
                    boolean good = model.setCount(answer.getText("count")) & model.setChance(answer.getText("chance"));
                    if (good) {
                        Window.close(player);
                        open();
                    } else {
                        askAmount();
                    }
                })
                .exit(Component.translatable(TEXT + "back"), () -> {
                    Window.close(player);
                    open();
                }).open();
    }
}

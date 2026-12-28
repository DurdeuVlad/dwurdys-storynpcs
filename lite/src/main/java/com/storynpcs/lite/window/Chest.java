package com.storynpcs.lite.window;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.item.Payment;
import com.storynpcs.lite.Texts;
import net.kyori.adventure.text.format.TextDecoration;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.TooltipDisplay;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A chest window whose items are pictures and buttons: nothing can be put in or taken out by hand. */
public abstract class Chest implements InventoryHolder {
    protected static final int WIDTH = 9;
    /** Longer ones would go on beside the window, dark on dark. */
    private static final int TITLE_WIDTH = 162;

    protected final ServerPlayer player;
    private final Inventory shown;
    private final Map<Integer, Runnable> actions = new HashMap<>();
    private final Map<Integer, Runnable> rightActions = new HashMap<>();

    protected Chest(ServerPlayer player, Component title, int rows) {
        this.player = player;
        shown = Bukkit.createInventory(this, rows * WIDTH, TextWidth.cut(Texts.render(player, title), TITLE_WIDTH));
    }

    @Override public Inventory getInventory() { return shown; }

    /** Puts in everything there is to see, with {@link #put}. */
    protected abstract void fill();

    /** A click on an item of the player, by its place in the inventory. */
    protected void ownItem(int slot) {}

    public void redraw() {
        shown.clear();
        actions.clear();
        rightActions.clear();
        fill();
    }

    public void open() {
        redraw();
        player.getBukkitEntity().openInventory(shown);
    }

    /** The chest this player looks at right now, when it is of that kind. */
    public static <C extends Chest> C open(ServerPlayer player, Class<C> kind) {
        InventoryHolder holder = player.getBukkitEntity().getOpenInventory().getTopInventory().getHolder(false);
        return kind.isInstance(holder) ? kind.cast(holder) : null;
    }

    protected void put(int slot, ItemStack item, Runnable action) {
        shown.setItem(slot, CraftItemStack.asBukkitCopy(item));
        if (action != null) actions.put(slot, action);
    }

    /** What the right button does there instead. */
    protected void onRightClick(int slot, Runnable action) { rightActions.put(slot, action); }

    /** An item that only stands for something: what a weapon does or a disc plays would mislead. */
    protected static ItemStack plain(ItemStack item) {
        ItemStack plain = item.copy();
        TooltipDisplay display = TooltipDisplay.DEFAULT;
        for (var component : List.of(DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.JUKEBOX_PLAYABLE,
                DataComponents.BUNDLE_CONTENTS, DataComponents.CONTAINER, DataComponents.POTION_CONTENTS)) {
            display = display.withHidden(component, true);
        }
        plain.set(DataComponents.TOOLTIP_DISPLAY, display);
        return plain;
    }

    /** A text as this player reads it, for what needs plain words. */
    protected String words(Component text) { return Texts.vanilla(player, text).getString(); }

    /** An item with lines of the mod under it. A null name keeps that of the item. */
    protected ItemStack picture(ItemStack item, Component name, List<Component> lines) {
        var picture = CraftItemStack.asBukkitCopy(item);
        picture.editMeta(meta -> {
            if (name != null) meta.itemName(Texts.render(player, name));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            if (meta.lore() != null) lore.addAll(meta.lore());
            for (Component line : lines) {
                lore.add(Texts.render(player, line).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
            }
            meta.lore(lore);
        });
        return CraftItemStack.asNMSCopy(picture);
    }

    // ---- words and buttons that many of them need ----

    /** "Click: Take". */
    protected static Component does(String button, Component what) {
        return Component.translatable("gui.storynpcs.lite." + button, what.copy().withStyle(style -> style.applyTo(
                Style.EMPTY.withColor(ChatFormatting.YELLOW)))).withStyle(ChatFormatting.GRAY);
    }

    /** "2 h 5 min", "45 s": the two largest parts. */
    protected static Component time(int seconds) {
        String key = "gui.storynpcs.board.time.";
        int days = seconds / 86_400, hours = seconds / 3600 % 24, minutes = seconds / 60 % 60;
        if (days > 0) return Component.translatable(key + "days", days, hours);
        if (hours > 0) return Component.translatable(key + "hours", hours, minutes);
        return minutes > 0 ? Component.translatable(key + "minutes", minutes) : Component.translatable(key + "seconds", seconds);
    }

    /** A sentence in lines that fit under an item. */
    protected List<Component> wrapped(Component text, ChatFormatting color) { return TextWrap.lines(words(text), color); }

    protected void putClose(int slot) {
        put(slot, picture(new ItemStack(Items.BARRIER), Component.translatable("gui.storynpcs.close").withStyle(ChatFormatting.WHITE),
                List.of()), () -> player.getBukkitEntity().closeInventory());
    }

    /** What the player can pay with. */
    protected Component purse(ItemKind money) {
        return Component.translatable("gui.storynpcs.coins.you_have",
                com.storynpcs.lite.window.Items.price(player, money, Payment.held(player, money))).withStyle(ChatFormatting.GOLD);
    }

    /** The player looks at something else now. */
    protected void closed() {}

    /** Keeps the items where they are. */
    static final class Clicks implements Listener {
        @EventHandler(ignoreCancelled = true) public void on(InventoryDragEvent event) {
            if (event.getView().getTopInventory().getHolder(false) instanceof Chest) event.setCancelled(true);
        }

        @EventHandler public void on(InventoryClickEvent event) {
            if (!(event.getView().getTopInventory().getHolder(false) instanceof Chest chest)) return;
            event.setCancelled(true);
            if (!event.isLeftClick() && !event.isRightClick()) return;
            if (event.getClickedInventory() == event.getView().getTopInventory()) {
                Runnable usual = chest.actions.get(event.getSlot());
                Runnable action = event.isRightClick() ? chest.rightActions.getOrDefault(event.getSlot(), usual) : usual;
                if (action != null) later(chest, action);
            } else if (event.getClickedInventory() != null) {
                int slot = event.getSlot();
                later(chest, () -> chest.ownItem(slot));
            }
        }

        @EventHandler public void on(InventoryCloseEvent event) {
            if (event.getInventory().getHolder(false) instanceof Chest chest) chest.closed();
        }

        /** Bukkit forbids changing inventories while it is telling about a click in one. */
        private static void later(Chest chest, Runnable action) {
            Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(Chest.class), () -> {
                if (!chest.player.hasDisconnected() && open(chest.player, Chest.class) == chest) action.run();
            });
        }
    }
}

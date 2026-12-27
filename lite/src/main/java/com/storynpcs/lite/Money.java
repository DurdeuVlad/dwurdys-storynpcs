package com.storynpcs.lite;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.item.StoryNpcsItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The coin and the coin pouch: a vanilla item with a mark, that looks like another one. The item
 * below it is one that nothing in Minecraft takes: no recipe, no villager, no piglin and no composter.
 */
public final class Money {
    private static final Item BELOW = Items.POISONOUS_POTATO;
    private static final String MARK = "storynpcs_money";
    private static final String WALLET = "wallet";

    private final String id;
    private final Item looks;
    private final int stacksTo;
    private final ToolItem behavior;

    public Money(String id, Item looks, int stacksTo, Function<ToolItem.Properties, ? extends ToolItem> maker) {
        this.id = id;
        this.looks = looks;
        this.stacksTo = stacksTo;
        behavior = maker.apply(new ToolItem.Properties());
    }

    private String fullId() { return StoryNpcs.MOD_ID + ":" + id; }

    public boolean is(ItemStack stack) {
        if (stack.getItem() != BELOW) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && id.equals(data.copyTag().getStringOr(MARK, ""));
    }

    public ItemStack toStack() { return toStack(1); }

    public ItemStack toStack(int count) {
        ItemStack stack = new ItemStack(BELOW, count);
        CompoundTag mark = new CompoundTag();
        mark.putString(MARK, id);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(mark));
        stack.remove(DataComponents.FOOD);
        stack.remove(DataComponents.CONSUMABLE);
        stack.set(DataComponents.MAX_STACK_SIZE, stacksTo);
        stack.set(DataComponents.RARITY, Rarity.COMMON);
        stack.set(DataComponents.ITEM_MODEL, looks.components().get(DataComponents.ITEM_MODEL));
        describe(stack);
        return stack;
    }

    /** Writes on it what it is called and what can be done with it. A pouch also says how much is in it. */
    public void describe(ItemStack stack) {
        stack.set(DataComponents.ITEM_NAME, Component.translatable("item.storynpcs." + id));
        stack.set(DataComponents.ITEM_NAME, Texts.written(behavior.getName(stack)));
        List<Component> lines = new ArrayList<>();
        behavior.appendHoverText(stack, null, null, line -> lines.add(Texts.written(line).copy()
                .withStyle(style -> style.withItalic(false))), TooltipFlag.NORMAL);
        stack.set(DataComponents.LORE, new ItemLore(lines));
    }

    // ---- where files name a coin ----

    /** What is below the coin with this id; empty for every other id. */
    public static Optional<Item> item(Identifier id) {
        return of(id) == null ? Optional.empty() : Optional.of(BELOW);
    }

    private static Money of(Object id) {
        String name = String.valueOf(id);
        for (Money one : List.of(StoryNpcsItems.COIN, StoryNpcsItems.COIN_POUCH)) if (one.fullId().equals(name)) return one;
        return null;
    }

    /** @return as many coins, when the id is theirs, otherwise the stack */
    public static ItemStack orCoins(Object id, ItemStack stack) {
        Money money = of(id);
        return money == null ? stack : money.toStack(stack.getCount());
    }

    /** The id of the coin or pouch in the hand of somebody who fills in a form; empty for anything else. */
    public static Optional<String> idOf(ItemStack stack) {
        return Stream.of(StoryNpcsItems.COIN, StoryNpcsItems.COIN_POUCH).filter(money -> money.is(stack)).map(Money::fullId).findFirst();
    }

    /** Whether these are coins, which no shop or quest may take for what is below them. */
    public static boolean isMoney(ItemStack stack) { return idOf(stack).isPresent(); }

    // ---- the wallet ----

    public static boolean hasWallet(Player player) { return Paper.data(player).contains(WALLET); }

    public static int wallet(Player player) { return Paper.data(player).getIntOr(WALLET, 0); }

    public static void setWallet(Player player, int coins) { Paper.data(player).putInt(WALLET, coins); }

    /** A click with coins in the hand, unless the block that was clicked does something itself. */
    static final class Clicks implements Listener {
        @EventHandler(priority = EventPriority.HIGH) public void on(PlayerInteractEvent event) {
            if (!event.getAction().isRightClick() || event.getHand() == null) return;
            var player = ((CraftPlayer) event.getPlayer()).getHandle();
            InteractionHand hand = event.getHand() == EquipmentSlot.OFF_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack stack = player.getItemInHand(hand);
            Money money = StoryNpcsItems.COIN.is(stack) ? StoryNpcsItems.COIN : StoryNpcsItems.COIN_POUCH.is(stack) ? StoryNpcsItems.COIN_POUCH : null;
            if (money == null || event.getAction() == Action.RIGHT_CLICK_BLOCK && !player.isSecondaryUseActive()
                    && event.getClickedBlock().getType().isInteractable()) return;
            event.setCancelled(true);
            money.behavior.use(player.level(), player, hand);
        }
    }
}

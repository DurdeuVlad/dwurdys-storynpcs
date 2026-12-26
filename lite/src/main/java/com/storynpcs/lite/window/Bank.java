package com.storynpcs.lite.window;

import com.storynpcs.domain.role.RoleSerde;
import com.storynpcs.domain.role.banker.BankVault;
import com.storynpcs.domain.role.banker.BankerRole;
import com.storynpcs.network.ClientboundBankOpenPayload;
import com.storynpcs.network.ServerboundBankActionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** A bank vault. Clicks move whole stacks: from the vault to the player, or the other way round. */
final class Bank extends Chest {
    private static final int ROWS = 6;
    private static final int ON_PAGE = (ROWS - 1) * WIDTH;

    private final Answers answers;
    private ClientboundBankOpenPayload bank;
    private BankerRole banker;
    private BankVault vault;
    private int tab;
    private int page;

    private Bank(ServerPlayer player, Answers answers, ClientboundBankOpenPayload bank, BankerRole banker, BankVault vault) {
        super(player, Component.literal(banker.getBankName()), ROWS);
        this.answers = answers;
        take(bank, banker, vault);
    }

    static void show(ServerPlayer player, Answers answers, ClientboundBankOpenPayload bank) {
        BankerRole banker = RoleSerde.bankerFromJson(bank.bankerJson()).orElseThrow();
        BankVault vault = RoleSerde.vaultFromJson(bank.vaultJson()).orElseThrow();
        Bank open = open(player, Bank.class);
        if (open != null && open.bank.npcId().equals(bank.npcId())) {
            open.take(bank, banker, vault);
            open.redraw();
        } else {
            new Bank(player, answers, bank, banker, vault).open();
        }
    }

    private void take(ClientboundBankOpenPayload bank, BankerRole banker, BankVault vault) {
        this.bank = bank;
        this.banker = banker;
        this.vault = vault;
    }

    @Override protected void fill() {
        int tabs = Math.max(1, vault.getUnlockedTabs());
        tab = Math.clamp(tab, 0, tabs - 1);
        List<BankVault.VaultItem> items = vault.getTabItems(tab).stream()
                .sorted(Comparator.comparingInt(BankVault.VaultItem::getSlot)).toList();
        int pages = Math.max(1, (items.size() + ON_PAGE - 1) / ON_PAGE);
        page = Math.clamp(page, 0, pages - 1);
        for (int i = 0; i < ON_PAGE && page * ON_PAGE + i < items.size(); i++) {
            var item = items.get(page * ON_PAGE + i);
            put(i, picture(com.storynpcs.lite.window.Items.banked(player, item), null, List.of(
                            Component.translatable("gui.storynpcs.npc_bank.withdraw").withStyle(ChatFormatting.GREEN))),
                    () -> act("withdraw", tab, item.getSlot()));
        }

        button(0, tab > 0 || page > 0, Items.ARROW, Component.literal("<"), () -> turn(-1, 0));
        button(1, true, Items.CHEST, Component.translatable("gui.storynpcs.npc_bank.tab_item_s", tab + 1, tabs, items.size()), null);
        button(2, tab < tabs - 1 || page < pages - 1, Items.ARROW, Component.literal(">"), () -> turn(1, pages - 1));
        button(4, true, Items.HOPPER, Component.translatable("gui.storynpcs.lite.click_to_store"), null);
        int cost = Math.max(0, banker.getTabUpgradeCost());
        button(6, tabs < banker.getMaxTabs(), Items.TRIPWIRE_HOOK, cost == 0
                ? Component.translatable("gui.storynpcs.npc_bank.unlock_tab_free")
                : Component.translatable("gui.storynpcs.npc_bank.unlock_tab_price",
                        com.storynpcs.lite.window.Items.price(player, banker.getTabUpgradeItem(), cost)),
                () -> act("unlock_tab", 0, 0));
        button(8, true, Items.BARRIER, Component.translatable("gui.storynpcs.npc_bank.close"),
                () -> player.getBukkitEntity().closeInventory());
    }

    private void button(int column, boolean there, net.minecraft.world.item.Item item, Component name, Runnable action) {
        if (there) put(ON_PAGE + column, picture(new ItemStack(item), name, List.of()), action);
    }

    /** To the next page of this tab, or to the next tab after the last page. */
    private void turn(int by, int lastPage) {
        if (by > 0 && page < lastPage || by < 0 && page > 0) {
            page += by;
        } else {
            tab += by;
            page = 0;
        }
        redraw();
    }

    /** The mod stores what is in the hand, so the clicked stack is there for that moment. */
    @Override protected void ownItem(int slot) {
        var inventory = player.getInventory();
        if (slot < 0 || slot >= inventory.getNonEquipmentItems().size() || inventory.getItem(slot).isEmpty()) return;
        int hand = inventory.getSelectedSlot();
        swap(slot, hand);
        try {
            act("deposit_held", tab, 0);
        } finally {
            swap(slot, hand);
        }
    }

    private void swap(int one, int other) {
        if (one == other) return;
        var inventory = player.getInventory();
        ItemStack kept = inventory.getItem(one);
        inventory.setItem(one, inventory.getItem(other));
        inventory.setItem(other, kept);
    }

    private void act(String action, int tab, int slot) {
        answers.send(player, new ServerboundBankActionPayload(bank.npcId(), action, tab, slot,
                bank.sessionId(), UUID.randomUUID()));
    }
}

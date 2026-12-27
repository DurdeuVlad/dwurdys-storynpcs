package com.storynpcs.lite.window;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.role.banker.BankVault;
import com.storynpcs.item.Payment;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.lite.Money;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/** Items that definitions keep as text, as real ones to show, and prices in words. */
public final class Items {
    private static final int TICKS_PER_DAY = 24_000;
    private static final int TICKS_PER_MINUTE = 1_200;

    private Items() {}

    /** The item to draw; a barrier for one that this server does not have. */
    public static ItemStack icon(ServerPlayer player, String itemId, int count, String data) {
        Identifier id = Identifier.tryParse(itemId == null ? "" : itemId);
        var item = id == null ? null : SavedItemData.item(id).orElse(null);
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            return new ItemStack(net.minecraft.world.item.Items.BARRIER);
        }
        ItemStack stack = Money.orCoins(id, new ItemStack(item, Math.max(1, count)));
        if (data != null && !data.isBlank()) {
            try {
                SavedItemData.apply(player.registryAccess(), stack, data);
            } catch (RuntimeException malformed) {
                // The plain item is still the right picture; the check of the files reports the text.
            }
        }
        return stack;
    }

    static ItemStack banked(ServerPlayer player, BankVault.VaultItem item) {
        String saved = item.getTag();
        if (saved != null && !saved.isBlank()) {
            try {
                var stack = SavedItemData.readStack(player.registryAccess(),
                        net.minecraft.nbt.TagParser.parseCompoundFully(saved));
                if (stack.isPresent() && !stack.get().isEmpty()) return stack.get().copyWithCount(item.getCount());
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException unreadable) {
                // The plain item is still the right picture.
            }
        }
        return icon(player, item.getItemId(), item.getCount(), "");
    }

    static Component price(ServerPlayer player, ItemKind item, int count) {
        return Payment.amount(player.registryAccess(), ItemKind.orEmerald(item), count);
    }

    /** "3 x Emerald a day". */
    static Component wage(ServerPlayer player, ItemKind item, int amount, int everyTicks) {
        if (amount <= 0 || everyTicks <= 0) return Component.translatable("gui.storynpcs.wage.free");
        Component price = price(player, item, amount);
        if (everyTicks == TICKS_PER_DAY) return Component.translatable("gui.storynpcs.wage.daily", price);
        if (everyTicks % TICKS_PER_DAY == 0) {
            return Component.translatable("gui.storynpcs.wage.per_day", price, everyTicks / TICKS_PER_DAY);
        }
        return Component.translatable("gui.storynpcs.wage.per_minutes", price,
                String.format(Locale.ROOT, "%.1f", everyTicks / (double) TICKS_PER_MINUTE));
    }
}

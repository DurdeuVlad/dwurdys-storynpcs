package com.storynpcs.item;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.network.ClientboundWalletPayload;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.storynpcs.compat.net.PacketDistributor;

import java.util.Locale;

/**
 * The coins of a player: in the wallet, as items, and in pouches. All of them count when something
 * is paid, and what a player earns goes into the wallet. A server without wallets
 * ({@code coins.wallet}) has only the items.
 */
public final class Coins {

    private static final String POUCH = "storynpcs_coins";
    private static final String WALLET = "storynpcs_wallet";

    private Coins() {}

    // ---- what a player has ----

    public static int inWallet(Player player) {
        return ServerSettings.COINS_WALLET.get() ? saved(player).getInt(WALLET) : 0;
    }

    /** Everything the player can pay with. */
    public static int held(Player player) {
        long all = inWallet(player);
        for (ItemStack slot : player.getInventory().items) all += in(slot);
        return (int) Math.min(all, Integer.MAX_VALUE);
    }

    /** How many coins these are; none for any other item. */
    public static int in(ItemStack stack) {
        if (stack.is(StoryNpcsItems.COIN.get())) return stack.getCount();
        if (!stack.is(StoryNpcsItems.COIN_POUCH.get())) return 0;
        int each = stack.hasTag() ? Math.max(0, stack.getTag().getInt(POUCH)) : 0;
        return (int) Math.min((long) each * stack.getCount(), ItemKind.MOST_COINS);
    }

    // ---- paying and earning ----

    /** Takes coins, first from the wallet. The caller has checked {@link #held}. */
    public static void take(ServerPlayer player, int amount) {
        if (amount <= 0) return;
        if (held(player) < amount) throw new IllegalStateException("the player had less than the price");
        int fromWallet = Math.min(inWallet(player), amount);
        if (fromWallet > 0) setWallet(player, inWallet(player) - fromWallet);
        int left = amount - fromWallet;
        var items = player.getInventory().items;
        for (ItemStack slot : items) {
            if (left > 0 && slot.is(StoryNpcsItems.COIN.get())) {
                int taken = Math.min(slot.getCount(), left);
                slot.shrink(taken);
                left -= taken;
            }
        }
        for (int i = 0; i < items.size() && left > 0; i++) {
            if (!items.get(i).is(StoryNpcsItems.COIN_POUCH.get())) continue;
            int inside = in(items.get(i));
            int taken = Math.min(inside, left);
            left -= taken;
            items.set(i, inside == taken ? ItemStack.EMPTY : pouch(inside - taken));
        }
    }

    /** Into the wallet. What does not fit there comes as items. */
    public static void give(ServerPlayer player, int amount) {
        if (amount <= 0) return;
        int rest = amount - intoWallet(player, amount);
        if (rest > 0) hand(player, stack(rest));
    }

    private static int intoWallet(ServerPlayer player, int amount) {
        if (!ServerSettings.COINS_WALLET.get()) return 0;
        int has = inWallet(player);
        int fits = (int) Math.max(0, Math.min(ServerSettings.COINS_MOST.get() - has, amount));
        if (fits > 0) setWallet(player, has + fits);
        return fits;
    }

    /**
     * Puts coins that are about to go into the inventory into the wallet instead, and takes them out
     * of the stack.
     *
     * @return how many
     */
    public static int absorb(ServerPlayer player, ItemStack stack) {
        int amount = in(stack);
        if (amount == 0) return 0;
        int put = intoWallet(player, amount);
        if (put == amount) {
            stack.setCount(0);
        } else if (put > 0) {
            if (stack.is(StoryNpcsItems.COIN.get())) {
                stack.shrink(put);
            } else {
                stack.setCount(1);
                fill(stack, amount - put);
            }
        }
        return put;
    }

    /** Takes coins out of the wallet, as an item to put into a chest or give away. */
    public static void withdraw(ServerPlayer player, int amount) {
        if (amount <= 0 || inWallet(player) < amount) throw new IllegalStateException("the wallet has less");
        setWallet(player, inWallet(player) - amount);
        hand(player, stack(amount));
    }

    static void hand(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    public static void setWallet(ServerPlayer player, int amount) {
        put(player, amount);
        tell(player);
    }

    /** Whether the player was here before, perhaps with an empty wallet. */
    public static boolean hasWallet(Player player) { return saved(player).contains(WALLET); }

    /** Only the number, which the game of the player keeps too. */
    public static void put(Player player, int amount) {
        CompoundTag saved = saved(player);
        saved.putInt(WALLET, Math.max(0, amount));
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
    }

    /** As NeoForge 1.21.1 keeps the wallet; nothing here reads it. */
    public static void saveForLaterVersions(Player player, CompoundTag playerData) {
        if (!hasWallet(player)) return;
        CompoundTag attachments = playerData.getCompound("neoforge:attachments");
        CompoundTag wallet = new CompoundTag();
        wallet.putInt("coins", saved(player).getInt(WALLET));
        attachments.put("storynpcs:wallet", wallet);
        playerData.put("neoforge:attachments", attachments);
    }

    /**
     * What Forge saves with the player and keeps when they die, so a crash can't separate the coins from the
     * inventory that they were spent for.
     */
    private static CompoundTag saved(Player player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    /** Brings the game of the player up to date, whose screens show what they have. */
    public static void tell(ServerPlayer player) {
        if (player.connection != null && PacketDistributor.canReceive(player)) {
            PacketDistributor.sendToPlayer(player, ClientboundWalletPayload.of(inWallet(player)));
        }
    }

    // ---- as items ----

    /** One stack with this many: loose coins, or a pouch when they are too many. */
    public static ItemStack stack(int amount) {
        ItemStack loose = new ItemStack(StoryNpcsItems.COIN.get());
        return amount <= loose.getMaxStackSize() ? loose.copyWithCount(amount) : pouch(amount);
    }

    public static ItemStack pouch(int amount) {
        ItemStack pouch = new ItemStack(StoryNpcsItems.COIN_POUCH.get());
        fill(pouch, amount);
        return pouch;
    }

    private static void fill(ItemStack pouch, int amount) {
        pouch.getOrCreateTag().putInt(POUCH, amount);
    }

    // ---- words ----

    /** "1 Coin" or "2,500 Coins", in the words of the server. */
    public static MutableComponent amount(long amount) {
        String number = String.format(Locale.ROOT, "%,d", amount);
        String own = ownName(amount == 1);
        return own.isEmpty() ? Component.translatable(amount == 1 ? "gui.storynpcs.coin" : "gui.storynpcs.coins", number)
                : Component.literal(number + " " + own);
    }

    /** What the server calls one coin or several; blank for the usual word. */
    static String ownName(boolean one) {
        String several = ServerSettings.COINS_NAME.get();
        String single = ServerSettings.COINS_NAME_ONE.get();
        return one && !single.isEmpty() ? single : several;
    }
}

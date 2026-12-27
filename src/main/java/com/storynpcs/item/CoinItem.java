package com.storynpcs.item;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/** Coins, loose or in a pouch. A click puts them into the wallet. */
public final class CoinItem extends Item {

    /** Without wallets a pouch is emptied by this many stacks a click. */
    private static final int STACKS_AT_ONCE = 8;

    private final boolean pouch;

    public CoinItem(Properties properties, boolean pouch) {
        super(properties);
        this.pouch = pouch;
    }

    @Override
    public Component getName(ItemStack stack) {
        String own = pouch ? "" : Coins.ownName(true);
        return own.isEmpty() ? super.getName(stack) : Component.literal(own);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        boolean wallet = ServerSettings.COINS_WALLET.get();
        if (Coins.in(stack) == 0 || !wallet && !pouch) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server) {
            if (wallet) {
                int put = Coins.absorb(server, stack);
                server.sendSystemMessage(put == 0
                        ? PlayerText.of("message.storynpcs.coins.wallet_full").withStyle(ChatFormatting.RED)
                        : PlayerText.of("message.storynpcs.coins.put_in", Coins.amount(put),
                                Coins.amount(Coins.inWallet(server))), true);
            } else {
                open(server, stack);
            }
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE,
                    SoundSource.PLAYERS, 0.5F, 1.8F);
        }
        return InteractionResult.SUCCESS;
    }

    private static void open(ServerPlayer player, ItemStack stack) {
        ItemStack loose = new ItemStack(StoryNpcsItems.COIN.get());
        int inside = Coins.in(stack);
        int out = Math.min(inside, STACKS_AT_ONCE * loose.getMaxStackSize());
        stack.shrink(1);
        if (inside > out) Coins.hand(player, Coins.stack(inside - out));
        for (int left = out; left > 0; left -= loose.getMaxStackSize()) {
            Coins.hand(player, loose.copyWithCount(Math.min(left, loose.getMaxStackSize())));
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> lines, TooltipFlag flag) {
        if (pouch) lines.accept(Coins.amount(Coins.in(stack)).withStyle(ChatFormatting.GOLD));
        if (ServerSettings.COINS_WALLET.get()) {
            lines.accept(Component.translatable("item.storynpcs.coin.tip").withStyle(ChatFormatting.GRAY));
        }
    }
}

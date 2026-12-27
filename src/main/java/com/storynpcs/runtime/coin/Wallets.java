package com.storynpcs.runtime.coin;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAttachments;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.item.Coins;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.io.IOException;
import java.util.UUID;

/** What happens to wallets by itself: joining, picking coins up, dying, and earning while away. */
public final class Wallets {

    private final StoryNpcs mod;

    public Wallets(StoryNpcs mod) {
        this.mod = mod;
    }

    public void register(IEventBus events) {
        events.addListener(this::onPickup);
        events.addListener(EventPriority.HIGHEST, this::onDeathDrops);
        events.addListener((PlayerEvent.PlayerRespawnEvent event) -> tell(event));
        events.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> tell(event));
    }

    /** The game of a player begins with a new, empty player after each of these. */
    private static void tell(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Coins.tell(player);
    }

    /** Called once the record of the player is there. */
    public void onJoin(ServerPlayer player) {
        if (!player.hasData(StoryNpcsAttachments.WALLET)) {
            Coins.setWallet(player, ServerSettings.COINS_WALLET.get() ? ServerSettings.COINS_STARTING.get().intValue() : 0);
        }
        Coins.tell(player);
        collectWaiting(player);
    }

    private void collectWaiting(ServerPlayer player) {
        var progressions = mod.getProgressionRepository();
        if (progressions == null || progressions.isUnavailable(player.getUUID())) return;
        long waiting = progressions.getOrCreate(player.getUUID()).getWaitingCoins();
        if (waiting <= 0) return;
        int now = (int) Math.min(waiting, Integer.MAX_VALUE);
        try {
            progressions.withProgression(player.getUUID(), progress -> {
                progress.setWaitingCoins(waiting - now);
                try {
                    progressions.save(player.getUUID(), progress);
                } catch (IOException notSaved) {
                    progress.setWaitingCoins(waiting);
                    throw notSaved;
                }
            });
        } catch (IOException notSaved) {
            StoryNpcs.LOGGER.error("The coins {} earned while away stay where they are", player.getScoreboardName(), notSaved);
            return;
        }
        Coins.give(player, now);
        savePlayer(player);
        player.sendSystemMessage(PlayerText.of("message.storynpcs.coins.earned_away", Coins.amount(now)));
    }

    /** Pays a player who may be away; then they get it when they come back. */
    public void pay(MinecraftServer server, UUID playerId, int amount) throws IOException {
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player != null) {
            Coins.give(player, amount);
            return;
        }
        var progressions = mod.getProgressionRepository();
        progressions.withProgression(playerId, progress -> {
            long before = progress.getWaitingCoins();
            progress.setWaitingCoins(before + amount);
            try {
                progressions.save(playerId, progress);
            } catch (IOException notSaved) {
                progress.setWaitingCoins(before);
                throw notSaved;
            }
        });
    }

    /**
     * Writes the player to the disk now instead of at the next autosave, after something that was
     * saved elsewhere at once.
     */
    public static void savePlayer(ServerPlayer player) {
        if (!(player instanceof FakePlayer)) player.server.playerDataStorage.save(player);
    }

    private void onPickup(ItemEntityPickupEvent.Pre event) {
        ItemEntity entity = event.getItemEntity();
        if (!(event.getPlayer() instanceof ServerPlayer player) || player instanceof FakePlayer
                || Coins.in(entity.getItem()) == 0 || entity.hasPickUpDelay()
                || entity.target != null && !entity.target.equals(player.getUUID())) return;
        int items = entity.getItem().getCount();
        Item item = entity.getItem().getItem();
        var rest = entity.getItem().copy();
        int coins = Coins.absorb(player, rest);
        if (coins == 0) return;
        event.setCanPickup(TriState.FALSE);
        int gone = rest.isEmpty() ? items : Math.max(1, items - rest.getCount());
        player.take(entity, gone);
        player.awardStat(Stats.ITEM_PICKED_UP.get(item), gone);
        mod.getBossLog().pickedUp(player, entity, gone);
        if (rest.isEmpty()) entity.discard();
        else entity.setItem(rest);
        player.displayClientMessage(PlayerText.of("message.storynpcs.coins.picked_up", Coins.amount(coins),
                Coins.amount(Coins.inWallet(player))).withStyle(ChatFormatting.GOLD), true);
    }

    /** As one of the drops, so that mods which keep the things of the dead in a grave keep the coins too. */
    private void onDeathDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
        int has = Coins.inWallet(player);
        int lost = (int) (has * ServerSettings.COINS_DEATH_LOSS_PERCENT.get() / 100);
        if (lost <= 0) return;
        Coins.setWallet(player, has - lost);
        ItemEntity dropped = new ItemEntity(player.level(), player.getX(), player.getY() + 0.5, player.getZ(), Coins.stack(lost));
        dropped.setDefaultPickUpDelay();
        event.getDrops().add(dropped);
        player.sendSystemMessage(PlayerText.of("message.storynpcs.coins.lost", Coins.amount(lost)));
    }
}

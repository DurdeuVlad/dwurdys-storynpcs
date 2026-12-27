package com.storynpcs.runtime.auction;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.auction.AuctionBook;
import com.storynpcs.domain.auction.AuctionListing;
import com.storynpcs.domain.auction.AuctionListing.State;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.role.auction.AuctioneerRole;
import com.storynpcs.item.Payment;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.network.ClientboundAuctionPayload;
import com.storynpcs.network.ServerboundAuctionPayload;
import com.storynpcs.network.ServerboundAuctionPayload.Action;
import com.storynpcs.persistence.AuctionStore;
import com.storynpcs.runtime.PlayerSound;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.coin.Wallets;
import com.storynpcs.runtime.interaction.PlayerService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Players sell things to each other at auctioneers, for a price and a time that they choose.
 *
 * <p>Whatever changes hands is written down first, see {@link AuctionBook}, and the inventory of the
 * player is saved right after it. So a crash finds a thing on the market or with its owner, not in both places.
 */
public final class Auctions {

    /** Somebody who walked away can't use the auctioneer any more. */
    private static final double REACH = 16;
    private static final int TICKS = 20;
    private static final int EXPIRED_AT_ONCE = 20;
    /** Items with books full of text would make everybody wait who opens the window. */
    private static final int MAX_ITEM_TEXT = 32_768;
    private static final int PART_ENTRIES = 200;
    private static final int PART_TEXT = 400_000;
    private static final int SALES_NAMED = 5;
    private static final long HOUR = 3_600_000L;
    private static final String KEY = "message.storynpcs.auction.";

    private record Opened(String name, AuctioneerRole role, ResourceKey<Level> level, Vec3 at) {

        boolean isNear(ServerPlayer player) {
            return player.level().dimension() == level && player.position().closerThan(at, REACH);
        }

        int saleFee() {
            return role.getSaleFeePercent() == AuctioneerRole.SERVER_FEE
                    ? ServerSettings.AUCTIONS_SALE_FEE_PERCENT.get().intValue() : role.getSaleFeePercent();
        }

        int listingFee() {
            return role.getListingFeePercent() == AuctioneerRole.SERVER_FEE
                    ? ServerSettings.AUCTIONS_LISTING_FEE_PERCENT.get().intValue() : role.getListingFeePercent();
        }
    }

    private final StoryNpcs mod;
    private final Map<UUID, Opened> opened = new HashMap<>();
    /** What was read once does not need to be read again for everybody who looks. */
    private final Map<UUID, ItemStack> stacks = new HashMap<>();
    /** Null while no world is open, and when its files can't be read. */
    private AuctionBook book;

    public Auctions(StoryNpcs mod) { this.mod = mod; }

    // ---- the world ----

    public void open(Path directory) {
        clear();
        AuctionStore store = new AuctionStore(directory);
        try {
            book = new AuctionBook(store, store.open((id, damaged) ->
                    StoryNpcs.LOGGER.error("The auction {} can't be read, its file stays where it is: {}", id, damaged.toString())));
        } catch (IOException | RuntimeException e) {
            StoryNpcs.LOGGER.error("Auctions stay closed, {} can't be read: {}", directory, e.toString());
        }
    }

    public void clear() {
        opened.clear();
        stacks.clear();
        book = null;
    }

    public void forget(UUID player) { opened.remove(player); }

    public void onServerTick(MinecraftServer server) {
        if (book == null || server.getTickCount() % TICKS != 0) return;
        try {
            for (AuctionListing back : book.expire(System.currentTimeMillis(), EXPIRED_AT_ONCE)) {
                changed(server, back);
                ServerPlayer seller = server.getPlayerList().getPlayer(back.seller());
                if (seller != null) seller.sendSystemMessage(text("not_sold", what(server.registryAccess(), back)).withStyle(ChatFormatting.YELLOW));
            }
        } catch (IOException e) {
            StoryNpcs.LOGGER.error("An auction that is over could not be saved: {}", e.toString());
        }
    }

    /** Tells a player who was away what happened, and hands over the coins. */
    public void onJoin(ServerPlayer player) {
        if (book == null) return;
        List<AuctionListing> sold = book.of(player.getUUID()).stream().filter(listing -> listing.state() == State.SOLD).toList();
        int named = 0;
        for (AuctionListing listing : sold) {
            Component news = sold(player, listing);
            if (listing.priceItem().isCoins() && !pay(player, listing)) continue;
            if (named++ < SALES_NAMED) player.sendSystemMessage(news);
        }
        if (named > SALES_NAMED) player.sendSystemMessage(text("sold_more", named - SALES_NAMED).withStyle(ChatFormatting.GREEN));
        long waiting = waiting(player.getUUID()).size();
        if (waiting > 0) player.sendSystemMessage(text("waiting", waiting).withStyle(ChatFormatting.YELLOW));
    }

    private List<AuctionListing> waiting(UUID player) {
        return book.of(player).stream().filter(listing -> listing.state() != State.OPEN).toList();
    }

    public Collection<AuctionListing> all() { return book == null ? List.of() : book.all(); }

    // ---- looking ----

    /** @return whether the player sees the window now; otherwise they are told why not */
    public boolean open(ServerPlayer player, String name, AuctioneerRole role) {
        if (book == null) return refuse(player, "damaged");
        // What was sold before the server turned auctions off still belongs to somebody.
        if (book.of(player.getUUID()).isEmpty() && PlayerService.AUCTIONS.refused(player)) return false;
        Opened window = new Opened(name, role, player.level().dimension(), player.position());
        opened.put(player.getUUID(), window);
        show(player, window);
        return true;
    }

    private void show(ServerPlayer player, Opened window) {
        List<AuctionListing> listings = new ArrayList<>(book.onSale(window.role().getMarket(), System.currentTimeMillis()));
        for (AuctionListing own : book.of(player.getUUID())) {
            if (!listings.contains(own)) listings.add(own);
        }
        Optional<AuctionView.Rules> rules = Optional.of(rules(window));
        List<AuctionView.Entry> part = new ArrayList<>();
        int text = 0;
        for (AuctionListing listing : listings) {
            var entry = entry(player, window, listing).orElse(null);
            if (entry == null) continue;
            if (part.size() == PART_ENTRIES || text + listing.item().length() > PART_TEXT) {
                send(player, new ClientboundAuctionPayload(rules, List.copyOf(part), List.of()));
                rules = Optional.empty();
                part.clear();
                text = 0;
            }
            part.add(entry);
            text += listing.item().length();
        }
        send(player, new ClientboundAuctionPayload(rules, part, List.of()));
    }

    private static AuctionView.Rules rules(Opened window) {
        int maxHours = ServerSettings.AUCTIONS_MAX_HOURS.get().intValue();
        return new AuctionView.Rules(window.name(), PlayerService.AUCTIONS.enabled(), window.role().getPriceItem(),
                window.saleFee(), window.listingFee(), ServerSettings.AUCTIONS_MIN_PRICE.get().intValue(),
                ServerSettings.AUCTIONS_MAX_PRICE.get().intValue(),
                Math.min(maxHours, ServerSettings.AUCTIONS_DEFAULT_HOURS.get().intValue()), maxHours,
                ServerSettings.AUCTIONS_LISTINGS_PER_PLAYER.get().intValue(), window.role().getAccepts(),
                ServerSettings.AUCTIONS_BLOCKED_ITEMS.get());
    }

    /** Empty for an item of a mod that is not here now. */
    private Optional<AuctionView.Entry> entry(ServerPlayer player, Opened window, AuctionListing listing) {
        ItemStack stack = stack(player.registryAccess(), listing);
        if (stack.isEmpty()) return Optional.empty();
        boolean own = listing.seller().equals(player.getUUID());
        String person = own ? listing.buyer() : listing.sellerName();
        long left = Math.max(0, listing.endsAt() - System.currentTimeMillis()) / 1000;
        return Optional.of(new AuctionView.Entry(listing.id(), stack, listing.priceItem(), listing.price(), listing.proceeds(),
                person == null ? "" : person, (int) Math.min(left, Integer.MAX_VALUE),
                listing.state() == State.OPEN && listing.market().equals(window.role().getMarket()), own, listing.state()));
    }

    private ItemStack stack(HolderLookup.Provider registries, AuctionListing listing) {
        return stacks.computeIfAbsent(listing.id(), id -> {
            try {
                return SavedItemData.readStack(registries, TagParser.parseCompoundFully(listing.item())).orElse(ItemStack.EMPTY);
            } catch (CommandSyntaxException | RuntimeException unreadable) {
                StoryNpcs.LOGGER.warn("Nobody can buy or collect the {} of auction {} now: {}", listing.itemId(), id, unreadable.toString());
                return ItemStack.EMPTY;
            }
        });
    }

    /** Brings the windows up to date in which this can be seen. */
    private void changed(MinecraftServer server, AuctionListing listing) {
        opened.forEach((id, window) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) return;
            boolean isSeen = book.get(listing.id()).isPresent() && (listing.seller().equals(id)
                    || listing.state() == State.OPEN && listing.market().equals(window.role().getMarket()));
            var entry = isSeen ? entry(player, window, listing) : Optional.<AuctionView.Entry>empty();
            if (entry.isPresent()) send(player, new ClientboundAuctionPayload(Optional.empty(), List.of(entry.get()), List.of()));
            else if (listing.seller().equals(id) || listing.market().equals(window.role().getMarket())) {
                send(player, new ClientboundAuctionPayload(Optional.empty(), List.of(), List.of(listing.id())));
            }
        });
        if (book.get(listing.id()).isEmpty()) stacks.remove(listing.id());
    }

    private static void send(ServerPlayer player, ClientboundAuctionPayload payload) {
        if (player.connection != null && player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
    }

    // ---- doing ----

    /** Something that the player pressed in the window. */
    public void act(ServerPlayer player, ServerboundAuctionPayload pressed) {
        if (pressed.action() == Action.CLOSE) {
            forget(player.getUUID());
            return;
        }
        Opened window = opened.get(player.getUUID());
        if (book == null || window == null || !player.isAlive() || player.isSpectator()) return;
        if (!window.isNear(player)) {
            refuse(player, "too_far");
            return;
        }
        try {
            switch (pressed.action()) {
                case BUY -> buy(player, window, pressed.id());
                case SELL -> sell(player, window, pressed);
                case CANCEL -> cancel(player, pressed.id());
                case COLLECT -> collect(player, book.get(pressed.id()).stream()
                        .filter(listing -> listing.seller().equals(player.getUUID()) && listing.state() != State.OPEN).toList());
                case COLLECT_ALL -> collect(player, waiting(player.getUUID()));
                case CLOSE -> { }
            }
        } catch (IOException notSaved) {
            StoryNpcs.LOGGER.error("What {} did at an auctioneer could not be saved, so nothing changed", player.getScoreboardName(), notSaved);
            refuse(player, "not_saved");
        }
    }

    private void sell(ServerPlayer player, Opened window, ServerboundAuctionPayload offer) throws IOException {
        if (PlayerService.AUCTIONS.refused(player)) return;
        var items = player.getInventory().getNonEquipmentItems();
        ItemStack held = offer.slot() >= 0 && offer.slot() < items.size() ? items.get(offer.slot()) : ItemStack.EMPTY;
        if (held.isEmpty() || offer.count() < 1 || held.getCount() < offer.count()
                || !AuctionGoods.id(held).equals(offer.item())) {
            refuse(player, "moved");
            return;
        }
        ItemKind priceItem = window.role().getPriceItem();
        var refusal = AuctionGoods.refusal(held, priceItem, window.role().getAccepts(), ServerSettings.AUCTIONS_BLOCKED_ITEMS.get());
        if (refusal.isPresent()) {
            refuse(player, refusal.get());
            return;
        }
        int least = ServerSettings.AUCTIONS_MIN_PRICE.get().intValue();
        int most = Math.max(least, ServerSettings.AUCTIONS_MAX_PRICE.get().intValue());
        if (offer.price() < least || offer.price() > most) {
            refuse(player, "price", least, most);
            return;
        }
        int hours = ServerSettings.AUCTIONS_MAX_HOURS.get().intValue();
        if (offer.hours() < 1 || offer.hours() > hours) {
            refuse(player, "hours", hours);
            return;
        }
        int places = ServerSettings.AUCTIONS_LISTINGS_PER_PLAYER.get().intValue();
        if (book.placesTaken(player.getUUID()) >= places) {
            refuse(player, "no_place", places);
            return;
        }
        if (book.openCount() >= ServerSettings.AUCTIONS_MOST_LISTINGS.get()) {
            refuse(player, "full");
            return;
        }
        ItemStack offered = held.copyWithCount(offer.count());
        String saved = SavedItemData.write(player.registryAccess(), offered).toString();
        if (saved.length() > MAX_ITEM_TEXT) {
            refuse(player, "too_much_inside");
            return;
        }
        int fee = AuctionListing.fee(offer.price(), window.listingFee());
        Optional<MutableComponent> missing = Payment.missing(player, priceItem, fee);
        if (missing.isPresent()) {
            tell(player, missing.get());
            return;
        }
        long now = System.currentTimeMillis();
        AuctionListing listing = new AuctionListing(UUID.randomUUID(), window.role().getMarket(), player.getUUID(),
                player.getScoreboardName(), saved, offer.item(), offer.count(), priceItem, offer.price(), window.saleFee(),
                now, now + offer.hours() * HOUR, State.OPEN, null);
        book.offer(listing);
        held.shrink(offer.count());
        if (fee > 0) Payment.take(player, priceItem, fee);
        Wallets.savePlayer(player);
        changed(player.level().getServer(), listing);
        ring(player);
        player.sendSystemMessage(text("offered", what(player.registryAccess(), listing), price(player, listing.priceItem(), listing.price()))
                .withStyle(ChatFormatting.GREEN), true);
    }

    private void buy(ServerPlayer player, Opened window, UUID id) throws IOException {
        if (PlayerService.AUCTIONS.refused(player)) return;
        AuctionListing listing = book.get(id).filter(one -> one.market().equals(window.role().getMarket())).orElse(null);
        long now = System.currentTimeMillis();
        if (listing == null || listing.state() != State.OPEN || listing.isOver(now)) {
            refuse(player, "gone");
            send(player, new ClientboundAuctionPayload(Optional.empty(), List.of(), List.of(id)));
            return;
        }
        if (listing.seller().equals(player.getUUID())) {
            refuse(player, "own");
            return;
        }
        ItemStack stack = stack(player.registryAccess(), listing);
        if (stack.isEmpty()) {
            refuse(player, "unknown_item");
            return;
        }
        Optional<MutableComponent> missing = Payment.missing(player, listing.priceItem(), listing.price());
        if (missing.isPresent()) {
            tell(player, missing.get());
            return;
        }
        // A price in an item that no installed mod has.
        if (Payment.held(player, listing.priceItem()) < listing.price()) {
            refuse(player, "unknown_item");
            return;
        }
        if (!hasRoom(player, stack)) {
            refuse(player, "no_room");
            return;
        }
        AuctionListing sold = book.sell(id, player.getScoreboardName(), now).orElse(null);
        if (sold == null) {
            refuse(player, "gone");
            return;
        }
        Payment.take(player, sold.priceItem(), sold.price());
        hand(player, stack.copy());
        Wallets.savePlayer(player);
        ring(player);
        player.sendSystemMessage(text("bought", what(player.registryAccess(), sold), price(player, sold.priceItem(), sold.price()))
                .withStyle(ChatFormatting.GREEN), true);
        ServerPlayer seller = player.level().getServer().getPlayerList().getPlayer(sold.seller());
        if (seller != null) {
            Component news = sold(seller, sold);
            if (!sold.priceItem().isCoins() || pay(seller, sold)) seller.sendSystemMessage(news);
        }
        changed(player.level().getServer(), sold);
    }

    /** Coins go into the wallet by themselves. */
    private boolean pay(ServerPlayer seller, AuctionListing sold) {
        try {
            if (book.remove(sold.id()).isEmpty()) return false;
        } catch (IOException notSaved) {
            StoryNpcs.LOGGER.error("{} gets the coins for auction {} later", seller.getScoreboardName(), sold.id(), notSaved);
            return false;
        }
        if (sold.proceeds() > 0) Payment.give(seller, sold.priceItem(), sold.proceeds());
        Wallets.savePlayer(seller);
        stacks.remove(sold.id());
        return true;
    }

    private void cancel(ServerPlayer player, UUID id) throws IOException {
        AuctionListing listing = book.get(id).filter(one -> one.seller().equals(player.getUUID())).orElse(null);
        if (listing == null || listing.state() == State.SOLD) {
            refuse(player, "gone");
            return;
        }
        collect(player, List.of(listing));
    }

    /** Hands over what belongs to the player: the price of what was sold, or the thing itself. */
    private void collect(ServerPlayer player, List<AuctionListing> listings) throws IOException {
        int got = 0;
        String problem = "nothing_waits";
        for (AuctionListing listing : listings) {
            boolean isSold = listing.state() == State.SOLD;
            ItemStack stack = isSold ? Payment.stack(player.registryAccess(), listing.priceItem(), 1).orElse(ItemStack.EMPTY)
                    : stack(player.registryAccess(), listing);
            if (stack.isEmpty()) {
                problem = "unknown_item";
                continue;
            }
            if (!isSold && !hasRoom(player, stack)) {
                problem = "no_room";
                continue;
            }
            if (book.remove(listing.id()).isEmpty()) continue;
            if (!isSold) hand(player, stack.copy());
            else if (listing.proceeds() > 0) Payment.give(player, listing.priceItem(), listing.proceeds());
            got++;
            changed(player.level().getServer(), listing);
        }
        if (got > 0) {
            Wallets.savePlayer(player);
            ring(player);
        }
        if (got < listings.size() || got == 0) refuse(player, problem);
    }

    // ---- for the staff ----

    /** Takes something off the market; its owner can collect it. Empty when it is not on sale. */
    public Optional<AuctionListing> giveBack(MinecraftServer server, UUID id) throws IOException {
        if (book == null) return Optional.empty();
        Optional<AuctionListing> back = book.giveBack(id);
        back.ifPresent(listing -> changed(server, listing));
        return back;
    }

    // ---- helpers ----

    private static boolean hasRoom(ServerPlayer player, ItemStack stack) {
        if (player.getInventory().getFreeSlot() >= 0) return true;
        int room = 0;
        for (ItemStack slot : player.getInventory().getNonEquipmentItems()) {
            if (ItemStack.isSameItemSameComponents(slot, stack)) room += slot.getMaxStackSize() - slot.getCount();
        }
        return room >= stack.getCount();
    }

    private static void hand(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    private static void ring(ServerPlayer player) {
        PlayerSound.play(player, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.5F, 1.4F);
    }

    /** "3 x Diamond", with the name that somebody gave it. */
    public Component what(HolderLookup.Provider registries, AuctionListing listing) {
        ItemStack stack = stack(registries, listing);
        Component name = stack.isEmpty() ? Component.literal(listing.itemId()) : stack.getHoverName();
        return listing.count() == 1 ? name : Component.translatable("gui.storynpcs.price", listing.count(), name);
    }

    private static Component price(ServerPlayer player, ItemKind item, int amount) {
        return Payment.amount(player.registryAccess(), item, amount);
    }

    private MutableComponent sold(ServerPlayer seller, AuctionListing listing) {
        return text(listing.priceItem().isCoins() ? "sold" : "sold_collect", listing.buyer(),
                what(seller.registryAccess(), listing), price(seller, listing.priceItem(), listing.proceeds())).withStyle(ChatFormatting.GREEN);
    }

    private static MutableComponent text(String key, Object... args) { return PlayerText.of(KEY + key, args); }

    private static boolean refuse(ServerPlayer player, String key, Object... args) {
        tell(player, text(key, args));
        return false;
    }

    private static void tell(ServerPlayer player, MutableComponent problem) {
        player.sendSystemMessage(problem.withStyle(ChatFormatting.RED), true);
    }
}

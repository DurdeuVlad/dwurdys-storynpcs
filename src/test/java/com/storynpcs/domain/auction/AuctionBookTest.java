package com.storynpcs.domain.auction;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.auction.AuctionListing.State;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.role.auction.AuctioneerRole;
import com.storynpcs.persistence.AuctionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuctionBookTest {

    private static final UUID ANA = UUID.randomUUID();
    private static final long HOUR = 3_600_000;

    private boolean broken;
    private final AuctionBook.Files memory = new AuctionBook.Files() {
        @Override
        public void save(AuctionListing listing) throws IOException { check(); }

        @Override
        public void delete(UUID listing) throws IOException { check(); }

        private void check() throws IOException {
            if (broken) throw new IOException("the disk is full");
        }
    };
    private final AuctionBook book = new AuctionBook(memory, List.of());

    private static AuctionListing offer(String market, long now, int price, int fee) {
        return new AuctionListing(UUID.randomUUID(), market, ANA, "Ana", "{id:\"minecraft:diamond\",count:3}", "minecraft:diamond", 3,
                ItemKind.COIN, price, fee, now, now + HOUR, State.OPEN, null);
    }

    @Test
    void somethingCanBeBoughtOnce() throws IOException {
        var listing = offer("main", 0, 50, 5);
        book.offer(listing);
        assertThat(book.onSale("main", 1)).containsExactly(listing);
        assertThat(book.onSale("harbour", 1)).isEmpty();

        var sold = book.sell(listing.id(), "Ben", 1).orElseThrow();
        assertThat(sold.state()).isEqualTo(State.SOLD);
        assertThat(sold.buyer()).isEqualTo("Ben");
        assertThat(sold.proceeds()).as("5% of 50 is 2.5, and the seller gets the half").isEqualTo(48);
        assertThat(book.sell(listing.id(), "Cleo", 1)).isEmpty();
        assertThat(book.giveBack(listing.id())).isEmpty();
        assertThat(book.onSale("main", 1)).isEmpty();
        assertThat(book.of(ANA)).containsExactly(sold);
        assertThat(book.placesTaken(ANA)).isZero();
    }

    @Test
    void afterTheTimeNobodyCanBuyItEvenBeforeItGoesBack() throws IOException {
        var listing = offer("main", 0, 50, 5);
        book.offer(listing);
        assertThat(book.expire(HOUR - 1, 10)).isEmpty();
        assertThat(book.onSale("main", HOUR)).isEmpty();
        assertThat(book.sell(listing.id(), "Ben", HOUR)).isEmpty();
        assertThat(book.expire(HOUR, 10)).singleElement().extracting(AuctionListing::state).isEqualTo(State.RETURNED);
        assertThat(book.placesTaken(ANA)).as("an auctioneer is no free chest").isEqualTo(1);
        assertThat(book.remove(listing.id())).isPresent();
        assertThat(book.remove(listing.id())).as("collected only once").isEmpty();
    }

    @Test
    void onlySoManyGoBackAtOnce() throws IOException {
        for (int i = 0; i < 5; i++) book.offer(offer("main", i, 1, 0));
        assertThat(book.expire(2 * HOUR, 3)).hasSize(3);
        assertThat(book.expire(2 * HOUR, 3)).hasSize(2);
    }

    @Test
    void whatCannotBeSavedDoesNotHappen() throws IOException {
        var listing = offer("main", 0, 50, 5);
        book.offer(listing);
        broken = true;
        assertThatThrownBy(() -> book.sell(listing.id(), "Ben", 1)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> book.giveBack(listing.id())).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> book.remove(listing.id())).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> book.offer(offer("main", 0, 1, 0))).isInstanceOf(IOException.class);
        assertThat(book.all()).containsExactly(listing);
    }

    @Test
    void feesDoNotOverflow() {
        assertThat(AuctionListing.fee(ItemKind.MOST_COINS, 100)).isEqualTo(ItemKind.MOST_COINS);
        assertThat(AuctionListing.fee(19, 5)).as("less than one coin is nothing").isZero();
    }

    @Test
    void theFilesHoldEverythingAndADamagedOneStaysAlone(@TempDir Path folder) throws IOException {
        var store = new AuctionStore(folder);
        store.open((id, damaged) -> { });
        var written = new AuctionBook(store, List.of());
        var first = offer("main", 5, 50, 5);
        var second = offer("harbour", 3, 7, 0);
        written.offer(first);
        written.offer(second);
        written.sell(first.id(), "Ben", 6);
        var third = offer("main", 9, 9, 0);
        written.offer(third);
        written.remove(third.id());

        var read = new AuctionBook(store, new AuctionStore(folder).open((id, damaged) -> { }));
        assertThat(read.all()).as("the oldest first").containsExactly(second, written.get(first.id()).orElseThrow());

        try (var files = Files.list(folder)) {
            for (Path file : files.filter(file -> file.getFileName().toString().startsWith("record-" + second.id().toString().substring(0, 20))).toList()) {
                Files.writeString(file, "{ not json");
            }
        }
        assertThat(new AuctionStore(folder).open((id, damaged) -> { })).extracting(AuctionListing::id).containsExactly(first.id());
    }

    @Test
    void listsOfItemsTakeIdsTagsAndMods() {
        var list = ItemFilter.parse("minecraft:diamond, #minecraft:swords othermod:*").orElseThrow();
        assertThat(ItemFilter.covers(list, "minecraft:diamond", tag -> false)).isTrue();
        assertThat(ItemFilter.covers(list, "minecraft:diamond_axe", tag -> false)).isFalse();
        assertThat(ItemFilter.covers(list, "minecraft:iron_sword", "minecraft:swords"::equals)).isTrue();
        assertThat(ItemFilter.covers(list, "othermod:thing", tag -> false)).isTrue();
        assertThat(ItemFilter.covers(list, "othermods:thing", tag -> false)).isFalse();
        assertThat(ItemFilter.parse("diamond")).isEmpty();
        assertThat(ItemFilter.parse("#othermod:*")).isEmpty();
        assertThat(ItemFilter.parse(" ")).contains(List.of());
    }

    @Test
    void theFileOfAnAuctioneerIsShort() throws IOException {
        var json = new ObjectMapper();
        var role = new AuctioneerRole();
        assertThat(json.writeValueAsString(role)).isEqualTo("{\"market\":\"main\",\"priceItem\":\"storynpcs:coin\"}");
        role.setSaleFeePercent(0);
        role.setAccepts(List.of("#minecraft:swords"));
        role.setPriceItem(ItemKind.EMERALD);
        var read = json.readValue(json.writeValueAsString(role), AuctioneerRole.class);
        assertThat(read.getSaleFeePercent()).isZero();
        assertThat(read.getListingFeePercent()).isEqualTo(AuctioneerRole.SERVER_FEE);
        assertThat(read.getAccepts()).containsExactly("#minecraft:swords");
        assertThat(read.getPriceItem()).isEqualTo(ItemKind.EMERALD);
        assertThatThrownBy(() -> role.setMarket("The Harbour")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> role.setSaleFeePercent(101)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> role.setAccepts(List.of("swords"))).hasMessageContaining("swords");
    }
}

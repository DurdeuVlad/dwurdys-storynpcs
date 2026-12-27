package com.storynpcs.domain.auction;

import com.storynpcs.domain.auction.AuctionListing.State;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Everything that is on sale or waits for its owner. Each change is on the disk before it counts:
 * when {@link Files} throws, the book stays as it was, and the caller hands nothing over.
 */
public final class AuctionBook {

    public interface Files {
        void save(AuctionListing listing) throws IOException;

        void delete(UUID listing) throws IOException;
    }

    private final Files files;
    private final Map<UUID, AuctionListing> listings = new LinkedHashMap<>();

    /** @param saved what the files hold */
    public AuctionBook(Files files, Collection<AuctionListing> saved) {
        this.files = files;
        saved.stream().sorted(Comparator.comparingLong(AuctionListing::listedAt))
                .forEach(listing -> listings.put(listing.id(), listing));
    }

    public Optional<AuctionListing> get(UUID id) { return Optional.ofNullable(listings.get(id)); }

    public Collection<AuctionListing> all() { return List.copyOf(listings.values()); }

    /** What can be bought in a market now, the oldest first. */
    public List<AuctionListing> onSale(String market, long now) {
        return listings.values().stream().filter(listing -> listing.state() == State.OPEN && !listing.isOver(now)
                && listing.market().equals(market)).toList();
    }

    public List<AuctionListing> of(UUID seller) {
        return listings.values().stream().filter(listing -> listing.seller().equals(seller)).toList();
    }

    /** What takes one of the places that a player has. Things that came back do too, or an auctioneer would be a free chest. */
    public int placesTaken(UUID seller) {
        return (int) of(seller).stream().filter(listing -> listing.state() != State.SOLD).count();
    }

    public int openCount() {
        return (int) listings.values().stream().filter(listing -> listing.state() == State.OPEN).count();
    }

    public void offer(AuctionListing listing) throws IOException {
        if (listing.state() != State.OPEN) throw new IllegalArgumentException("only something new can be offered");
        put(listing);
    }

    /** From now on the price waits for the seller. Empty when somebody else was faster or the time is over. */
    public Optional<AuctionListing> sell(UUID id, String buyer, long now) throws IOException {
        AuctionListing listing = listings.get(id);
        if (listing == null || listing.state() != State.OPEN || listing.isOver(now)) return Optional.empty();
        AuctionListing sold = listing.with(State.SOLD, buyer);
        put(sold);
        return Optional.of(sold);
    }

    /** Takes it off the market; from now on the item waits for the seller. */
    public Optional<AuctionListing> giveBack(UUID id) throws IOException {
        AuctionListing listing = listings.get(id);
        if (listing == null || listing.state() != State.OPEN) return Optional.empty();
        AuctionListing back = listing.with(State.RETURNED, null);
        put(back);
        return Optional.of(back);
    }

    /**
     * What nobody bought in time goes back to its sellers.
     *
     * @param most how many at once; the others come next time, and nobody can buy them until then
     */
    public List<AuctionListing> expire(long now, int most) throws IOException {
        List<AuctionListing> over = new ArrayList<>();
        for (AuctionListing listing : all()) {
            if (over.size() == most) break;
            if (listing.isOver(now)) giveBack(listing.id()).ifPresent(over::add);
        }
        return over;
    }

    /** Its owner gets everything now. */
    public Optional<AuctionListing> remove(UUID id) throws IOException {
        AuctionListing listing = listings.get(id);
        if (listing == null) return Optional.empty();
        files.delete(id);
        listings.remove(id);
        return Optional.of(listing);
    }

    private void put(AuctionListing listing) throws IOException {
        files.save(listing);
        listings.put(listing.id(), listing);
    }
}

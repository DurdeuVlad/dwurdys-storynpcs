package com.storynpcs.persistence;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.auction.AuctionBook;
import com.storynpcs.domain.auction.AuctionListing;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/** What players sell at auctioneers, one file for each thing. */
public final class AuctionStore implements AuctionBook.Files {

    private final IndexedRecordStore store;

    public AuctionStore(Path directory) {
        // One of a later version may know more.
        this.store = new IndexedRecordStore(directory,
                new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false));
    }

    /** @param unreadable gets the id of each file that is damaged; it stays where it is */
    public List<AuctionListing> open(BiConsumer<String, Exception> unreadable) throws IOException {
        store.open();
        List<AuctionListing> listings = new ArrayList<>();
        for (String id : store.listIds()) {
            try {
                store.read(id, AuctionListing.class).ifPresent(listings::add);
            } catch (IOException | RuntimeException damaged) {
                unreadable.accept(id, damaged);
            }
        }
        return listings;
    }

    @Override
    public void save(AuctionListing listing) throws IOException { store.write(listing.id().toString(), listing); }

    @Override
    public void delete(UUID listing) throws IOException { store.delete(listing.toString()); }
}

package com.storynpcs.persistence;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.worldevent.EventState;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** What is going on in each world event, one file for each, so that it survives restarts. */
public final class WorldEventStore {

    private final IndexedRecordStore store;

    public WorldEventStore(Path directory) {
        // One of a later version may know more.
        this.store = new IndexedRecordStore(directory,
                new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false));
    }

    public void open() throws IOException { store.open(); }

    public Optional<EventState> load(String eventId) throws IOException { return store.read(eventId, EventState.class); }

    public void save(NamespacedId eventId, EventState state) throws IOException { store.write(eventId.toString(), state); }

    public boolean delete(String eventId) throws IOException { return store.delete(eventId); }

    public List<String> listIds() { return store.listIds(); }
}

package com.storynpcs.persistence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TradeStateRepositoryTest {

    @Test
    @DisplayName("Listing uses reserve durably and survive repository reload")
    void testReserveAndReload(@TempDir Path tempDir) throws IOException {
        Path tradeDir = tempDir.resolve("trade");
        String listingId = "bread-for-wheat";
        TradeStateRepository repository = new TradeStateRepository(tradeDir);

        assertEquals(0, repository.getUses("storynpcs:merchant", listingId));
        assertTrue(repository.reserveUse("storynpcs:merchant", listingId, 0, 3));
        assertFalse(repository.reserveUse("storynpcs:merchant", listingId, 0, 3));
        assertEquals(1, repository.getUses("storynpcs:merchant", listingId));

        TradeStateRepository reloaded = new TradeStateRepository(tradeDir);
        assertEquals(1, reloaded.getUses("storynpcs:merchant", listingId));
        assertTrue(reloaded.rollbackUse("storynpcs:merchant", listingId, 1, 0));
        assertEquals(0, reloaded.getUses("storynpcs:merchant", listingId));
    }

    @Test
    @DisplayName("What an NPC made again can be sold again, but never more than was sold")
    void givesBack(@TempDir Path tempDir) throws IOException {
        TradeStateRepository repository = new TradeStateRepository(tempDir);
        for (int sold = 0; sold < 3; sold++) repository.reserveUse("storynpcs:inn", "soup", sold, 8);
        assertEquals(2, repository.giveBack("storynpcs:inn", "soup", 2));
        assertEquals(1, new TradeStateRepository(tempDir).getUses("storynpcs:inn", "soup"));
        assertEquals(1, repository.giveBack("storynpcs:inn", "soup", 5));
        assertEquals(0, repository.giveBack("storynpcs:inn", "soup", 5));
        assertEquals(0, repository.getUses("storynpcs:inn", "soup"));
    }

    @Test
    @DisplayName("Listing use reservation enforces max uses and rejects invalid keys")
    void testBounds(@TempDir Path tempDir) throws IOException {
        TradeStateRepository repository = new TradeStateRepository(tempDir.resolve("trade"));

        assertTrue(repository.reserveUse("storynpcs:merchant", "listing-a", 0, 1));
        assertFalse(repository.reserveUse("storynpcs:merchant", "listing-a", 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> repository.getUses("storynpcs:merchant", "bad id"));
    }

    @Test
    @DisplayName("Semantically corrupt listing-use state fails closed")
    void testCorruptNegativeUsesFailClosed(@TempDir Path tempDir) throws IOException {
        Path tradeDir = tempDir.resolve("trade");
        Files.createDirectories(tradeDir);
        Files.writeString(tradeDir.resolve("state.json"), """
                {"schemaVersion":1,"data":{"uses":{"storynpcs:merchant#0":-1}}}
                """);

        TradeStateRepository repository = new TradeStateRepository(tradeDir);
        assertThrows(IOException.class, () -> repository.getUses("storynpcs:merchant", "listing-a"));
        assertThrows(IOException.class, () -> repository.getUses("storynpcs:merchant", "listing-a"),
                "A repository that observed invalid state must remain unavailable");
    }

    @Test
    @DisplayName("Legacy use counts migrate to split listing identities without losing the alias")
    void legacyUseCountsMigrateToSplitListingIdentities(@TempDir Path tempDir) throws IOException {
        String npcId = "storynpcs:merchant";
        TradeStateRepository repository = new TradeStateRepository(tempDir.resolve("trade"));
        assertTrue(repository.reserveUse(npcId, "legacy-base", 0, 4));

        assertEquals(1, repository.getUsesOrMigrateLegacy(npcId, "legacy-coal", "legacy-base"));
        assertTrue(repository.reserveUse(npcId, "legacy-coal", 1, 4));
        assertEquals(1, repository.getUsesOrMigrateLegacy(npcId, "legacy-iron", "legacy-base"));

        assertEquals(2, repository.getUses(npcId, "legacy-coal"));
        assertEquals(1, repository.getUses(npcId, "legacy-iron"));
        assertEquals(1, repository.getUses(npcId, "legacy-base"));

        TradeStateRepository reloaded = new TradeStateRepository(tempDir.resolve("trade"));
        assertEquals(2, reloaded.getUses(npcId, "legacy-coal"));
        assertEquals(1, reloaded.getUses(npcId, "legacy-iron"));
        assertEquals(1, reloaded.getUses(npcId, "legacy-base"));
    }

    @Test
    @DisplayName("Different stable listing identities never share usage state")
    void testListingIdentityIsolation(@TempDir Path tempDir) throws IOException {
        TradeStateRepository repository = new TradeStateRepository(tempDir.resolve("trade"));
        assertTrue(repository.reserveUse("storynpcs:merchant", "bread", 0, 1));
        assertEquals(1, repository.getUses("storynpcs:merchant", "bread"));
        assertEquals(0, repository.getUses("storynpcs:merchant", "sword"));
    }

    @Test
    @DisplayName("Unrecoverable state.json fails closed instead of resetting listing uses")
    void testUnrecoverableStateFailsClosed(@TempDir Path tempDir) throws IOException {
        Path tradeDir = tempDir.resolve("trade");
        Files.createDirectories(tradeDir);
        Files.writeString(tradeDir.resolve("state.json"), "{ not json");

        TradeStateRepository repository = new TradeStateRepository(tradeDir);
        assertThrows(IOException.class, () -> repository.getUses("storynpcs:merchant", "listing-a"));
        // Quarantined bytes survive — durable evidence is preserved.
        try (var stream = Files.list(tradeDir)) {
            assertTrue(stream.anyMatch(p -> p.getFileName().toString().contains(".corrupted.")));
        }
        // Every subsequent access stays fail-closed; no silent reset of use counts.
        assertThrows(IOException.class,
                () -> repository.reserveUse("storynpcs:merchant", "listing-a", 0, 3));
    }

    @Test
    @DisplayName("Future-schema state.json fails closed")
    void testFutureSchemaStateFailsClosed(@TempDir Path tempDir) throws IOException {
        Path tradeDir = tempDir.resolve("trade");
        Files.createDirectories(tradeDir);
        Files.writeString(tradeDir.resolve("state.json"),
                "{\"schemaVersion\":999,\"data\":{\"uses\":{}}}");

        TradeStateRepository repository = new TradeStateRepository(tradeDir);
        assertThrows(IOException.class, () -> repository.getUses("storynpcs:merchant", "listing-a"));
    }

    @Test
    @DisplayName("Quarantined listing-use artifacts alone block empty state")
    void testQuarantinedArtifactsFailClosed(@TempDir Path tempDir) throws IOException {
        Path tradeDir = tempDir.resolve("trade");
        Files.createDirectories(tradeDir);
        Files.writeString(tradeDir.resolve("state.json.corrupted.1"), "garbage");

        TradeStateRepository repository = new TradeStateRepository(tradeDir);
        assertThrows(IOException.class, () -> repository.getUses("storynpcs:merchant", "listing-a"));
        assertThrows(IOException.class,
                () -> repository.reserveUse("storynpcs:merchant", "listing-a", 0, 3));
    }
}

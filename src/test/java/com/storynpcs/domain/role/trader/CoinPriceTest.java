package com.storynpcs.domain.role.trader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.progression.PlayerProgression;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CoinPriceTest {

    private static final String COIN = "storynpcs:coin";
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void aPriceInCoinsCanBeMoreThanAStack() {
        new TradeListing("minecraft:diamond", 1, COIN, 2_500).validate();
        new TradeListing(COIN, 40, "minecraft:diamond", 1).validate();
        assertThatThrownBy(new TradeListing("minecraft:diamond", 1, "minecraft:emerald", 65)::validate)
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(new TradeListing("minecraft:diamond", 1, COIN, ItemKind.MOST_COINS + 1)::validate)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theOrderInAFileMakesNoDifference() throws Exception {
        var listing = json.readValue("""
                {"offerItemId":"minecraft:diamond","offerCount":1,"priceCount":9,"priceItemId":"minecraft:emerald",
                 "secondaryPriceCount":300,"secondaryPriceItemId":"storynpcs:coin"}""", TradeListing.class);
        listing.validate();
        assertThat(listing.getSecondaryPriceCount()).isEqualTo(300);
    }

    @Test
    void npcsKeepTheirCoinsAndTheirOldFiles() throws Exception {
        var loot = new NpcInventory();
        assertThat(json.writeValueAsString(loot)).as("an NPC without coins").doesNotContain("Coins");
        loot.setMinCoins(5);
        loot.setMaxCoins(20_000);
        var read = json.readValue(json.writeValueAsString(loot), NpcInventory.class);
        assertThat(read.getMinCoins()).isEqualTo(5);
        assertThat(read.getMaxCoins()).isEqualTo(20_000);
        assertThatThrownBy(() -> json.readValue("{\"minCoins\":-1}", NpcInventory.class)).hasMessageContaining("minCoins");
    }

    @Test
    void coinsEarnedAwayAreKeptWithThePlayer() {
        var progress = new PlayerProgression(UUID.randomUUID());
        progress.setLastCoins(30);
        progress.setWaitingCoins(12);
        var copy = progress.copy();
        progress.setWaitingCoins(0);
        assertThat(copy.getWaitingCoins()).isEqualTo(12);
        progress.restoreFrom(copy);
        assertThat(progress.getWaitingCoins()).isEqualTo(12);
        assertThat(progress.getLastCoins()).isEqualTo(30);
    }
}

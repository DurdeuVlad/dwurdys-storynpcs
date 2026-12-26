package com.storynpcs.editor;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.banker.BankerRole;
import com.storynpcs.domain.role.trader.TradeListing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link TraderBankerAdminScreenModel} — the client-side builder
 * behind the trade/bank admin editor (issue #44).
 */
class TraderBankerAdminScreenModelTest {

    private NpcDefinition newNpc() {
        return new NpcDefinition(NamespacedId.of("storynpcs:test_merchant"), "Test Merchant");
    }

    @Test
    void newNpcWithNoTraderRoleHasEmptyListings() {
        var model = new TraderBankerAdminScreenModel(newNpc());
        assertThat(model.getListings()).isEmpty();
    }

    @Test
    void removeListingRejectsOutOfRangeIndex() {
        var model = new TraderBankerAdminScreenModel(newNpc());
        String err = model.removeListing(0);
        assertThat(err).isNotNull();
        assertThat(err).contains("out of range");
    }

    @Test
    void newNpcDefaultsBankerFieldsForDisplayWithoutCreatingRole() {
        var npc = newNpc();
        var model = new TraderBankerAdminScreenModel(npc);
        assertThat(npc.getBanker()).isNull();
        assertThat(model.getBankNameField()).isEqualTo("Standard Vault");
        assertThat(model.getMaxTabsField()).isEqualTo("4");
        assertThat(model.getTabUpgradeCostField()).isEqualTo("1000");
    }

    @Test
    void savingBankerConfigCreatesRoleOnDemandAndAppliesFields() {
        var npc = newNpc();
        var model = new TraderBankerAdminScreenModel(npc);
        model.setBankNameField("Iron Vault");
        model.setMaxTabsField("6");
        model.setTabUpgradeCostField("2500");

        String err = model.commitBankerConfig();

        assertThat(err).isNull();
        BankerRole banker = npc.getBanker();
        assertThat(banker).isNotNull();
        assertThat(banker.getBankName()).isEqualTo("Iron Vault");
        assertThat(banker.getMaxTabs()).isEqualTo(6);
        assertThat(banker.getTabUpgradeCost()).isEqualTo(2500);
    }

    @Test
    void bankerConfigLoadsExistingRoleFields() {
        var npc = newNpc();
        BankerRole existing = new BankerRole("Old Vault");
        existing.setMaxTabs(2);
        existing.setTabUpgradeCost(500);
        npc.setBanker(existing);

        var model = new TraderBankerAdminScreenModel(npc);
        assertThat(model.getBankNameField()).isEqualTo("Old Vault");
        assertThat(model.getMaxTabsField()).isEqualTo("2");
        assertThat(model.getTabUpgradeCostField()).isEqualTo("500");
    }

    @Test
    void blankBankNameIsRejected() {
        var model = new TraderBankerAdminScreenModel(newNpc());
        model.setBankNameField("   ");
        String err = model.commitBankerConfig();
        assertThat(err).isNotNull();
        assertThat(err).contains("Bank name");
    }

    @Test
    void maxTabsOutOfBoundsIsRejected() {
        var model = new TraderBankerAdminScreenModel(newNpc());
        model.setMaxTabsField("0"); // below MIN_TABS
        String err = model.commitBankerConfig();
        assertThat(err).isNotNull();
        assertThat(err).contains("max tabs");

        model.setMaxTabsField(Integer.toString(TraderBankerAdminScreenModel.MAX_TABS + 1));
        err = model.commitBankerConfig();
        assertThat(err).isNotNull();
        assertThat(err).contains("max tabs");
    }

    @Test
    void negativeTabUpgradeCostIsRejected() {
        var model = new TraderBankerAdminScreenModel(newNpc());
        model.setTabUpgradeCostField("-1");
        String err = model.commitBankerConfig();
        assertThat(err).isNotNull();
        assertThat(err).contains("tab upgrade cost");
    }

    @Test
    void offersArePutReplacedAndRemoved() {
        var npc = newNpc();
        var model = new TraderBankerAdminScreenModel(npc);
        model.putListing(-1, new TradeListing("minecraft:bread", 6, "minecraft:emerald", 1));
        model.putListing(-1, new TradeListing("minecraft:apple", 1, "minecraft:emerald", 1));
        model.putListing(0, new TradeListing("minecraft:cake", 1, "minecraft:emerald", 9));
        assertThat(npc.getTrader()).isNotNull();
        assertThat(model.getListings()).extracting(TradeListing::getOfferItemId)
                .containsExactly("minecraft:cake", "minecraft:apple");
        assertThat(model.describeListing(model.getListings().get(0))).isEqualTo("1x minecraft:cake for 9x minecraft:emerald");

        assertThat(model.removeListing(0)).isNull();
        assertThat(model.getListings()).hasSize(1);
    }

    @Test
    void switchingTabsClearsTheStatus() {
        var model = new TraderBankerAdminScreenModel(newNpc());
        model.setStatus("some error", true);
        model.setTab(TraderBankerAdminScreenModel.Tab.BANKER);
        assertThat(model.getStatusMessage()).isEmpty();
        assertThat(model.getTab()).isEqualTo(TraderBankerAdminScreenModel.Tab.BANKER);
    }
}

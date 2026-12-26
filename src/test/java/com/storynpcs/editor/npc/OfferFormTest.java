package com.storynpcs.editor.npc;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.FormTexts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OfferFormTest {

    private static final String SWORD = "minecraft:iron_sword{\"minecraft:custom_name\":\"\\\"Oath\\\"\"}";

    private static FormField row(OfferForm form, String id) {
        return form.fields(true).stream().filter(row -> row.id().equals("offer." + id)).findFirst().orElseThrow();
    }

    private static boolean set(OfferForm form, String id, String value) { return form.set(row(form, id), value); }

    private static String problem(OfferForm form) {
        var problem = form.problem();
        return problem == null ? null : problem.text().key();
    }

    @Test
    @DisplayName("A new offer asks for one emerald and only needs an item to sell")
    void newOffer() {
        OfferForm form = new OfferForm(null, EditorCatalog.EMPTY);
        assertThat(form.problem().field().id()).isEqualTo("offer.gives");
        set(form, "gives", "minecraft:bread");
        assertThat(form.problem()).isNull();
        TradeListing offer = form.result();
        offer.validate();
        assertThat(offer.getPriceItemId()).isEqualTo("minecraft:emerald");
        assertThat(offer.getPriceCount()).isEqualTo(1);
        assertThat(offer.getListingId()).isNotBlank();
    }

    @Test
    @DisplayName("An item keeps its name and enchantments, and loses them with another item")
    void itemData() {
        OfferForm form = new OfferForm(null, EditorCatalog.EMPTY);
        set(form, "gives", SWORD);
        assertThat(form.result().getOfferItemId()).isEqualTo("minecraft:iron_sword");
        assertThat(form.result().getOfferItemData()).contains("Oath");
        assertThat(form.value(row(form, "gives"))).isEqualTo(SWORD);
        set(form, "gives", "minecraft:bread");
        assertThat(form.result().getOfferItemData()).isEmpty();
    }

    @Test
    @DisplayName("Changing an offer keeps everything else and does not touch the original before saving")
    void changesACopy() {
        TradeListing saved = new TradeListing("minecraft:bread", 2, "minecraft:diamond", 1, "minecraft:stick", 4);
        saved.setListingId("bread");
        saved.setMaxUses(5);
        saved.setUses(3);
        saved.setPage(2);
        saved.setRestockIntervalTicks(12_000);
        saved.setRequiredFaction(NamespacedId.of("storynpcs:townsfolk"));
        saved.setRequiredFactionPoints(50);
        OfferForm form = new OfferForm(saved, EditorCatalog.EMPTY);
        set(form, "gives_count", "4");
        assertThat(saved.getOfferCount()).isEqualTo(2);
        TradeListing changed = form.result();
        assertThat(changed).usingRecursiveComparison().ignoringFields("offerCount").isEqualTo(saved);
        assertThat(changed.getOfferCount()).isEqualTo(4);
        assertThat(form.value(row(form, "restock"))).isEqualTo("600");
    }

    @Test
    @DisplayName("A second price comes with an amount and goes with it")
    void secondPrice() {
        OfferForm form = new OfferForm(null, EditorCatalog.EMPTY);
        set(form, "gives", "minecraft:bread");
        set(form, "also", "minecraft:stick");
        assertThat(form.result().getSecondaryPriceCount()).isEqualTo(1);
        set(form, "also_count", "999");
        assertThat(problem(form)).endsWith("error.range");
        set(form, "also", "");
        assertThat(form.problem()).isNull();
        assertThat(form.result().hasTwoInputs()).isFalse();
        form.result().validate();
        set(form, "also", "minecraft:emerald");
        assertThat(problem(form)).endsWith("offer.error.same_item");
    }

    @Test
    @DisplayName("Every row has an English text that fits")
    void everyTextExists() throws IOException {
        Map<String, String> english = new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
        var texts = new FormTexts(english);
        OfferForm form = new OfferForm(null, EditorCatalog.EMPTY);
        set(form, "also", "minecraft:stick");
        set(form, "stock", "3");
        set(form, "faction", "storynpcs:townsfolk");
        var ids = new HashSet<String>();
        for (FormField field : form.fields(true)) {
            assertThat(ids.add(field.id())).as("one row called " + field.id()).isTrue();
            texts.check(field, 120);
        }
        texts.exists(FormText.of("offer.sold"));
        texts.exists(FormText.of("offer.error.same_item"));
        assertThat(texts.missing()).isEmpty();
        assertThat(texts.tooWide()).isEmpty();
    }
}

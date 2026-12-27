package com.storynpcs.editor.npc;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** One offer of a shop: what the NPC gives and what it asks for it. Works on its own copy of the offer. */
public final class OfferForm extends FormInput {

    private static final int MAX_RESTOCK_TICKS = 1_000_000_000;
    private static final int TICKS_PER_SECOND = 20;

    private final TradeListing offer;
    private final EditorCatalog catalog;

    /** @param offer the offer to change, or null for a new one */
    public OfferForm(TradeListing offer, EditorCatalog catalog) {
        this.offer = offer == null ? new TradeListing("", 1, ItemKind.EMERALD.toString(), 1) : copy(offer);
        this.catalog = catalog == null ? EditorCatalog.EMPTY : catalog;
    }

    public EditorCatalog catalog() { return catalog; }

    private static TradeListing copy(TradeListing from) {
        TradeListing copy = new TradeListing(from.getOfferItemId(), from.getOfferCount(),
                from.getPriceItemId(), from.getPriceCount(),
                from.getSecondaryPriceItemId(), from.getSecondaryPriceCount());
        copy.setOfferItemData(from.getOfferItemData());
        copy.setPriceItemData(from.getPriceItemData());
        copy.setSecondaryPriceItemData(from.getSecondaryPriceItemData());
        copy.setListingId(from.getListingId());
        copy.setMaxUses(from.getMaxUses());
        copy.setUses(from.getUses());
        copy.setPage(from.getPage());
        copy.setRestockIntervalTicks(from.getRestockIntervalTicks());
        copy.setRequiredFaction(from.getRequiredFaction());
        copy.setRequiredFactionPoints(from.getRequiredFactionPoints());
        return copy;
    }

    /** The offer as it is now, with an id. Only complete when {@link #problem()} is null. */
    public TradeListing result() {
        TradeListing result = copy(offer);
        result.ensureStableId();
        return result;
    }

    public List<FormField> fields(boolean all) {
        List<FormField> rows = new Rows().build();
        return all ? rows : rows.stream().filter(row -> !row.isAdvanced()).toList();
    }

    /** What keeps the offer from being saved; without a field it is not about one row. */
    public record Problem(FormField field, FormText text) {}

    /** The first thing that is missing or wrong, or null. */
    public Problem problem() {
        for (FormField field : fields(true)) {
            FormText error = problemOf(field);
            if (error != null) return new Problem(field, error);
        }
        // The shop would ask for the same item twice and take it only once.
        if (offer.hasTwoInputs() && offer.getSecondaryPriceItemId().equals(offer.getPriceItemId())) {
            return new Problem(null, FormText.of("offer.error.same_item"));
        }
        return null;
    }

    private final class Rows extends RowBuilder {
        Rows() { super(OfferForm.this); }

        List<FormField> build() {
            item("offer.gives", kind(offer::getOfferItemId, offer::getOfferItemData), kind -> {
                offer.setOfferItemId(idOf(kind));
                offer.setOfferItemData(dataOf(kind));
            }).required();
            whole("offer.gives_count", 1, TradeListing.mostOf(offer.getOfferItemId()), offer::getOfferCount, offer::setOfferCount);
            item("offer.price", kind(offer::getPriceItemId, offer::getPriceItemData), kind -> {
                offer.setPriceItemId(idOf(kind));
                offer.setPriceItemData(dataOf(kind));
            }).required();
            whole("offer.price_count", 1, TradeListing.mostOf(offer.getPriceItemId()), offer::getPriceCount, offer::setPriceCount);
            item("offer.also", kind(offer::getSecondaryPriceItemId, offer::getSecondaryPriceItemData), this::setSecond)
                    .whenEmpty(FormText.of("offer.also.empty")).hint(FormText.of("offer.also.hint"));
            if (!blank(offer.getSecondaryPriceItemId())) {
                whole("offer.also_count", 1, TradeListing.mostOf(offer.getSecondaryPriceItemId()), offer::getSecondaryPriceCount, offer::setSecondaryPriceCount);
            }
            unlimited("offer.stock", 1_000_000, 1, offer::getMaxUses, offer::setMaxUses);
            if (offer.getMaxUses() > 0) {
                unlimited("offer.restock", MAX_RESTOCK_TICKS / TICKS_PER_SECOND, TICKS_PER_SECOND,
                        () -> (int) Math.min(MAX_RESTOCK_TICKS, offer.getRestockIntervalTicks()),
                        offer::setRestockIntervalTicks).unit("seconds");
                if (offer.getUses() > 0) note("offer.sold", offer.getUses());
            }
            advanced = offer.getRequiredFaction() == null;
            hinted(pick("offer.faction", Source.FACTION, () -> text(offer.getRequiredFaction()),
                    value -> offer.setRequiredFaction(id(value))))
                    .whenEmpty(FormText.of("offer.faction.empty"));
            if (offer.getRequiredFaction() != null) {
                hinted(whole("offer.points", -100_000, 100_000,
                        offer::getRequiredFactionPoints, offer::setRequiredFactionPoints));
            }
            advanced = true;
            hinted(text("offer.id", 128, offer::getListingId, offer::setListingId))
                    .whenEmpty(FormText.of("offer.id.empty"));
            return rows();
        }

        /** A whole number that is left empty, and not 0, when it does not count. */
        private FormField unlimited(String id, int max, int factor, IntSupplier read, IntConsumer write) {
            return hinted(add(id, FormField.Kind.NUMBER)).whenEmpty(FormText.of(id + ".empty"))
                    .bind(() -> read.getAsInt() == 0 ? "" : plain(read.getAsInt() / (double) factor), value ->
                            write.accept(value.isBlank() ? 0 : number(value, 0, max, factor == 1).multiply(
                                    BigDecimal.valueOf(factor)).intValue()));
        }

        private void setSecond(ItemKind kind) {
            offer.setSecondaryPriceItemId(kind == null ? null : idOf(kind));
            offer.setSecondaryPriceItemData(dataOf(kind));
            if (kind == null) {
                offer.setSecondaryPriceCount(0);
                forget("offer.also_count");
            } else if (offer.getSecondaryPriceCount() == 0) {
                offer.setSecondaryPriceCount(1);
            }
        }
    }

    private static Supplier<ItemKind> kind(Supplier<String> id, Supplier<String> data) {
        return () -> {
            if (blank(id.get())) return null;
            ItemKind plain = ItemKind.of(id.get());
            return new ItemKind(plain.itemId(), data.get());
        };
    }

    private static boolean blank(String text) { return text == null || text.isBlank(); }
    private static String idOf(ItemKind kind) { return kind == null ? "" : kind.itemId().toString(); }
    private static String dataOf(ItemKind kind) { return kind == null ? "" : kind.data(); }
}

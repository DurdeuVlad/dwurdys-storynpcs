package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
import static com.storynpcs.client.ui.UiText.tr;

import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FieldValidator;
import com.storynpcs.client.ui.widgets.FormRow;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.banker.BankerRole;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.npc.NpcEditSession;
import com.storynpcs.editor.TraderBankerAdminScreenModel;
import com.storynpcs.item.Payment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Admin trader/banker configuration editor (issue #44) — reachable from
 * {@link NpcEditorScreen}. Distinct from the player-facing {@link NpcTradeScreen}
 * / {@link NpcBankScreen}. Mutations go through the same whole-definition save
 * payload -&gt; saveNpc path as {@link NpcRulesScreen}, so server-side
 * validation is identical to the command/editor path.
 *
 * <p>Migrated onto the shared chrome (#207): Trader/Banker tabs inside the
 * bounded panel, the listing table is a {@link SelectableList} with footer
 * actions (armed Remove), and the add/edit form uses {@link FormRow} with
 * per-field inline validation.
 */
public class TraderBankerAdminScreen extends UiScreen {

    private final TraderBankerAdminScreenModel model;
    private final SelectionModel<Integer> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();
    private final List<FormRow> fieldRows = new ArrayList<>();
    private SelectableList<ListingRow, Integer> listingList;
    /** Armed remove is bound to the selected listing index. */
    private int armedListing = -1;
    private final NpcEditSession session;
    private String lastEchoed;

    /** Selection identity is the absolute listing index. */
    private record ListingRow(int index, String label) {}

    public TraderBankerAdminScreen(NpcEditSession session) {
        super(Component.translatable("gui.storynpcs.trader_banker_admin.trade_bank_admin",
                    session.npc().getDisplay().getName()));
        this.model = new TraderBankerAdminScreenModel(session.npc());
        this.session = session;
    }

    public TraderBankerAdminScreenModel getModel() { return model; }

    public void onSaveResult(UUID requestId, boolean success, String message, long revision) {
        if (!session.onResult(requestId, success, revision)) return;
        model.setStatus(message, !success);
        syncStatus();
    }

    @Override
    protected void onStatusExpired() {
        lastEchoed = null; // identical later results may echo again
    }

    private void syncStatus() {
        String msg = model.getStatusMessage();
        if (!msg.isEmpty() && !msg.equals(lastEchoed)) {
            lastEchoed = msg;
            echo(Component.literal(msg)
                    .withStyle(UiCompat.color(model.isStatusError() ? UiTheme.DANGER : UiTheme.TEXT)), 4000);
        }
    }

    @Override
    protected void initContent() {
        fieldRows.clear();
        if (model.isEditingListing()) {
            initListingEdit();
        } else if (model.getTab() == TraderBankerAdminScreenModel.Tab.TRADER) {
            initTabBar();
            initTraderList();
        } else {
            initTabBar();
            initBanker();
        }
    }

    // ── Tab bar (shared by both non-edit modes) ─────────────────────────────

    private void initTabBar() {
        boolean trader = model.getTab() == TraderBankerAdminScreenModel.Tab.TRADER;
        int tabW = 90;
        Button traderBtn = FlatButton.builder(Component.translatable("gui.storynpcs.trader_banker_admin.trader"), b -> {
            armedListing = -1; // armed-remove must not survive a tab switch
            model.setTab(TraderBankerAdminScreenModel.Tab.TRADER);
            rebuildWidgets();
        }).bounds(contentLeft(), contentTop(), tabW, UiTheme.BUTTON_H).build();
        traderBtn.active = !trader;
        addRenderableWidget(traderBtn);
        Button bankerBtn = FlatButton.builder(Component.translatable("gui.storynpcs.trader_banker_admin.banker"), b -> {
            armedListing = -1;
            model.setTab(TraderBankerAdminScreenModel.Tab.BANKER);
            rebuildWidgets();
        }).bounds(contentLeft() + tabW + UiTheme.PAD_S, contentTop(), tabW,
                UiTheme.BUTTON_H).build();
        bankerBtn.active = trader;
        addRenderableWidget(bankerBtn);
    }

    // ── Trader tab: listing list ─────────────────────────────────────────────

    private void initTraderList() {
        int listTop = contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_M;
        listingList = new SelectableList<>(contentLeft(), listTop, contentWidth(),
                Math.max(1, contentBottom() - listTop), UiTheme.ROW_H,
                ListingRow::index,
                r -> Component.literal("§7[" + (r.index() + 1) + "] §f" + r.label()),
                selection, scroll);
        addRenderableWidget(listingList);
        refreshListings();

        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.add_listing"), b -> {
            model.beginAddListing();
            armedListing = -1;
            rebuildWidgets();
        });
        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.edit"), b -> {
            ListingRow row = listingList.selectedRow();
            if (row == null) {
                echo(Component.translatable("gui.storynpcs.trader_banker_admin.select_a_listing_first"), 1600);
                return;
            }
            armedListing = -1;
            model.beginEditListing(row.index());
            rebuildWidgets();
        });
        addFooterAction(Component.literal(armedListing >= 0 ? tr("gui.storynpcs.trader_banker_admin.sure") : tr("gui.storynpcs.trader_banker_admin.remove")), b -> {
            ListingRow row = listingList.selectedRow();
            if (row == null) {
                if (armedListing >= 0) {
                    armedListing = -1;
                    rebuildWidgets();
                }
                echo(Component.translatable("gui.storynpcs.trader_banker_admin.select_a_listing_first"), 1600);
                return;
            }
            if (armedListing != row.index()) {
                armedListing = row.index();
                rebuildWidgets();
                return;
            }
            armedListing = -1;
            String err = model.removeListing(row.index());
            if (err == null) {
                sendSave(tr("gui.storynpcs.trader_banker_admin.removing_listing"));
            }
            // Rebuild first — init() clears the status slot before the echo.
            rebuildWidgets();
            syncStatus();
        });
        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.back"), b ->
                minecraft.setScreen(new NpcEditorScreen(session).openedFrom(openedFrom())));
        setStatus(Component.translatable("gui.storynpcs.trader_banker_admin.select_a_listing_edit_or_remove")
                .withStyle(UiCompat.color(UiTheme.TEXT_MUTED)));
        syncStatus();
    }

    private void refreshListings() {
        List<TradeListing> listings = model.getListings();
        List<ListingRow> rows = new ArrayList<>(listings.size());
        for (int i = 0; i < listings.size(); i++) {
            rows.add(new ListingRow(i, model.describeListing(listings.get(i),
                    id -> PickLists.label(FormField.Source.ITEM, id, com.storynpcs.editor.form.EditorCatalog.EMPTY))));
        }
        listingList.setRows(rows);
    }

    // ── Add / edit a listing ────────────────────────────────────────────────

    private void initListingEdit() {
        int labelW = Math.min(72, contentWidth() / 4);
        int colW = Math.max(60, (contentWidth() - UiTheme.PAD_L) / 2);
        int leftX = contentLeft();
        int rightX = contentLeft() + colW + UiTheme.PAD_L;
        int y = contentTop();

        // Bounds mirror the model's commitListing parseInt/parseLong ranges so
        // inline errors match what a commit would accept or reject.
        FieldValidator nsId = FieldValidator.namespacedOrBare();
        FieldValidator optionalNsId = v -> v == null || v.isBlank() ? null : nsId.validate(v);
        FieldValidator requiredNsId = FieldValidator.all(FieldValidator.required(tr("gui.storynpcs.trader_banker_admin.item_id")), nsId);

        // Left column
        y = argRow(leftX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.listing_id"), "optional",
                model::getListingIdField, model::setListingIdField, null);
        y = argRow(leftX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.offer_item"), "e.g. minecraft:emerald",
                model::getOfferItemIdField, model::setOfferItemIdField, requiredNsId);
        y = argRow(leftX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.offer_count"), "1-64",
                model::getOfferCountField, model::setOfferCountField,
                wholeNumber(1, 64));
        y = argRow(leftX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.price_item"), "e.g. minecraft:diamond",
                model::getPriceItemIdField, model::setPriceItemIdField, requiredNsId);
        y = argRow(leftX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.price_count"), "1-64",
                model::getPriceCountField, model::setPriceCountField,
                wholeNumber(1, 64));
        argRow(leftX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.max_uses"), "0 = unlimited",
                model::getMaxUsesField, model::setMaxUsesField,
                wholeNumber(0, 1_000_000));

        // Right column
        y = contentTop();
        y = argRow(rightX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.2nd_item"), tr("gui.storynpcs.trader_banker_admin.optional_second_input"),
                model::getSecondaryPriceItemIdField, model::setSecondaryPriceItemIdField,
                optionalNsId);
        y = argRow(rightX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.2nd_count"), "0",
                model::getSecondaryPriceCountField, model::setSecondaryPriceCountField,
                wholeNumber(0, 64));
        y = argRow(rightX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.page"), "0-99",
                model::getPageField, model::setPageField, wholeNumber(0, 99));
        y = argRow(rightX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.restock_ticks"), tr("gui.storynpcs.trader_banker_admin.0_role_default"),
                model::getRestockIntervalField, model::setRestockIntervalField,
                wholeNumber(0, 1_000_000_000L));
        y = argRow(rightX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.req_faction"), "optional",
                model::getRequiredFactionField, model::setRequiredFactionField, optionalNsId);
        argRow(rightX, y, colW, labelW, tr("gui.storynpcs.trader_banker_admin.req_points"), tr("gui.storynpcs.trader_banker_admin.min_points"),
                model::getRequiredFactionPointsField, model::setRequiredFactionPointsField,
                wholeNumber(-100_000, 100_000));

        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.save_listing"), b -> {
            boolean invalid = false;
            for (FormRow row : fieldRows) {
                if (!row.validate()) invalid = true;
            }
            if (invalid) {
                echo(Component.translatable("gui.storynpcs.trader_banker_admin.fix_the_highlighted_field_s")
                        .withStyle(UiCompat.color(UiTheme.DANGER)), 3000);
                return;
            }
            String err = model.commitListing();
            if (err == null) {
                sendSave(tr("gui.storynpcs.trader_banker_admin.saving_listing"));
            }
            rebuildWidgets();
            syncStatus();
        });
        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.cancel"), b -> {
            model.cancelEditListing();
            rebuildWidgets();
        });
        setStatus(Component.literal(model.isAddingListing()
                        ? tr("gui.storynpcs.trader_banker_admin.new_listing_offer_on_the_left")
                        : tr("gui.storynpcs.trader_banker_admin.editing_listing_uses_counter_is_preserved"))
                .withStyle(UiCompat.color(UiTheme.TEXT_MUTED)));
        syncStatus();
    }

    /** Why the text names no item that exists here, or null. */
    private static String itemProblem(String text) {
        try {
            var registries = net.minecraft.client.Minecraft.getInstance().level.registryAccess();
            if (Payment.stack(registries, ItemKind.of(text), 1).isPresent()) return null;
        } catch (IllegalArgumentException malformed) {
            // the same answer as for an item that does not exist
        }
        return tr("gui.storynpcs.trader_banker_admin.no_such_item");
    }

    private int argRow(int x, int y, int w, int labelW, String label, String hint,
                       java.util.function.Supplier<String> seed,
                       java.util.function.Consumer<String> responder,
                       FieldValidator check) {
        return argRow(x, y, w, labelW, label, hint, 96, seed, responder, check);
    }

    private int argRow(int x, int y, int w, int labelW, String label, String hint, int maxLength,
                       java.util.function.Supplier<String> seed,
                       java.util.function.Consumer<String> responder,
                       FieldValidator check) {
        FormRow row = new FormRow(this.font, Component.literal(label), Component.literal(hint));
        row.editBox().setMaxLength(maxLength);
        // Seed first: FormRow#setValidator validates immediately, and an
        // un-seeded row would push "" back into the model on every rebuild.
        row.setValue(seed.get());
        row.editBox().moveCursorToStart(); // long values show how they begin
        FieldValidator validator = check == null ? v -> null : check;
        row.setValidator(v -> { responder.accept(v); return validator.validate(v); });
        int nextY = row.layout(x, y, w, labelW);
        addRenderableWidget(row.editBox());
        fieldRows.add(row);
        return nextY;
    }

    private static FieldValidator wholeNumber(long min, long max) {
        return v -> {
            if (v == null || v.isBlank()) {
                return tr("gui.storynpcs.trader_banker_admin.number_required");
            }
            try {
                long n = Long.parseLong(v.trim());
                return n < min || n > max ? tr("gui.storynpcs.trader_banker_admin.must_be", min, max) : null;
            } catch (NumberFormatException e) {
                return tr("gui.storynpcs.trader_banker_admin.not_a_whole_number");
            }
        };
    }

    // ── Banker tab ───────────────────────────────────────────────────────────

    private void initBanker() {
        int labelW = Math.min(90, contentWidth() / 4);
        int w = Math.min(280, contentWidth());
        int y = contentTop() + UiTheme.BUTTON_H + UiTheme.PAD_M;

        y = argRow(contentLeft(), y, w, labelW, tr("gui.storynpcs.trader_banker_admin.bank_name"), tr("gui.storynpcs.trader_banker_admin.bank_name_2"),
                model::getBankNameField, model::setBankNameField,
                FieldValidator.required(tr("gui.storynpcs.trader_banker_admin.bank_name_2")));
        y = argRow(contentLeft(), y, w, labelW, tr("gui.storynpcs.trader_banker_admin.max_tabs"),
                "1-" + TraderBankerAdminScreenModel.MAX_TABS,
                model::getMaxTabsField, model::setMaxTabsField,
                wholeNumber(BankerRole.MIN_TABS, TraderBankerAdminScreenModel.MAX_TABS));
        y = argRow(contentLeft(), y, w, labelW, tr("gui.storynpcs.trader_banker_admin.tab_upgrade_cost"), "0+",
                model::getTabUpgradeCostField, model::setTabUpgradeCostField,
                wholeNumber(0, 1_000_000));
        argRow(contentLeft(), y, w, labelW, tr("gui.storynpcs.trader_banker_admin.tab_upgrade_item"), "minecraft:emerald",
                ItemKind.MAX_LENGTH, model::getTabUpgradeItemField, model::setTabUpgradeItemField,
                TraderBankerAdminScreen::itemProblem);

        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.use_held_item"), b ->
                HeldItem.kind().ifPresentOrElse(item -> {
                    model.setTabUpgradeItemField(item.toString());
                    rebuildWidgets();
                }, () -> echo(Component.translatable("gui.storynpcs.npc_form.held.empty").withStyle(UiCompat.color(UiTheme.WARNING)), 5000)));

        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.save"), b -> {
            boolean invalid = false;
            for (FormRow row : fieldRows) {
                if (!row.validate()) invalid = true;
            }
            if (invalid) {
                echo(Component.translatable("gui.storynpcs.trader_banker_admin.fix_the_highlighted_field_s")
                        .withStyle(UiCompat.color(UiTheme.DANGER)), 3000);
                return;
            }
            String err = model.commitBankerConfig();
            if (err == null) {
                sendSave(tr("gui.storynpcs.trader_banker_admin.saving_bank_config"));
            }
            rebuildWidgets();
            syncStatus();
        });
        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.back"), b ->
                minecraft.setScreen(new NpcEditorScreen(session).openedFrom(openedFrom())));
        setStatus(Component.translatable("gui.storynpcs.trader_banker_admin.bank_tab_config_save_persists_via")
                .withStyle(UiCompat.color(UiTheme.TEXT_MUTED)));
        syncStatus();
    }

    // ── Save plumbing (same payload as the NPC editor — saveNpc path) ───────

    private void sendSave(String pendingMessage) {
        NpcDefinition def = model.getNpc();
        if (def.getId() == null) {
            model.setStatus(tr("gui.storynpcs.trader_banker_admin.cannot_save_npc_has_no_id"), true);
            return;
        }
        model.setStatus(pendingMessage, false);
        NpcEditorScreen.send(session);
    }

    // ── Rendering ───────────────────────────────────────────────────────────

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // FormRow draws its label + error line here — the EditBox itself is a
        // widget and already rendered.
        for (FormRow row : fieldRows) {
            row.render(g, mouseX, mouseY);
        }
        if (model.isEditingListing()) {
            if (!model.isAddingListing()) {
                g.drawString(this.font, tr("gui.storynpcs.trader_banker_admin.uses_read_only", model.currentUsesForEditingListing()),
                        contentLeft(), contentBottom() - 8, UiTheme.TEXT_MUTED);
            }
            return;
        }
        if (model.getTab() == TraderBankerAdminScreenModel.Tab.TRADER
                && model.getListings().isEmpty()) {
            renderEmpty(g, tr("gui.storynpcs.trader_banker_admin.no_trade_listings_add_one_below"));
        }
    }

    @Override
    public boolean isPauseScreen() { return true; }

    /** Escape goes back to the editor, like the Back button, so nothing typed here is lost. */
    @Override
    public void onClose() { minecraft.setScreen(new NpcEditorScreen(session).openedFrom(openedFrom())); }
}

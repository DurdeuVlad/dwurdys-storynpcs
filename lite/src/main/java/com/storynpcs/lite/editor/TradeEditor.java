package com.storynpcs.lite.editor;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.editor.TraderBankerAdminScreenModel;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.npc.OfferForm;
import com.storynpcs.item.Payment;
import com.storynpcs.lite.window.Window;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;

/** What an NPC sells, with a form for each offer, and its bank. */
final class TradeEditor {
    private static final String TEXT = "gui.storynpcs.trader_banker_admin.";
    private static final int MAX_COST = 1_000_000;

    private final NpcEditor npc;
    private final Desk desk;
    private final TraderBankerAdminScreenModel model;

    TradeEditor(NpcEditor npc) {
        this.npc = npc;
        desk = npc.desk;
        model = new TraderBankerAdminScreenModel(npc.session().npc());
    }

    void show() {
        Window window = new Window(desk.player, Component.translatableEscape(TEXT + "trade_bank_admin",
                npc.session().npc().getDisplay().getName()));
        npc.sayStatus(window);
        List<TradeListing> offers = model.getListings();
        if (offers.isEmpty()) window.say(Component.translatable(TEXT + "no_trade_listings_add_one_below"));
        window.button(Component.translatable(TEXT + "add_listing").withStyle(ChatFormatting.GREEN), () -> new Offer(-1).show());
        window.button(Component.translatable(TEXT + "banker"), () -> new Bank().show());
        for (int i = 0; i < offers.size(); i++) {
            int index = i;
            window.button(Component.literal(model.describeListing(offers.get(i),
                    id -> Lists.label(desk.player, Source.ITEM, id, EditorCatalog.EMPTY))), () -> new Offer(index).show());
        }
        window.exit(Component.translatable(TEXT + "back"), npc::again).open();
    }

    /** One offer of the shop. */
    private final class Offer extends FormWindow {
        private final int index;
        private final OfferForm form;
        private final String before;
        private boolean done;

        Offer(int index) {
            super(TradeEditor.this.desk);
            this.index = index;
            form = new OfferForm(index < 0 ? null : model.getListings().get(index), npc.catalog());
            before = values();
        }

        private String values() {
            StringBuilder all = new StringBuilder();
            for (FormField row : form.fields(true)) all.append(row.id()).append('=').append(form.value(row)).append('\n');
            return all.toString();
        }

        @Override Component title() { return Component.translatable("gui.storynpcs.offer." + (index < 0 ? "new" : "edit")); }
        @Override FormInput input() { return form; }
        @Override EditorCatalog catalog() { return form.catalog(); }
        @Override List<FormField> rows(boolean all) { return form.fields(all); }
        @Override boolean isDirty() { return !values().equals(before); }
        @Override boolean isDone() { return done; }
        @Override Component saveLabel() { return Component.translatable(TEXT + "save_listing"); }
        @Override Component closeLabel() { return Component.translatable(TEXT + "cancel"); }
        @Override void closed() { TradeEditor.this.show(); }

        @Override void save() {
            OfferForm.Problem problem = form.problem();
            if (problem != null) {
                sayProblem(problem.field(), problem.text(), 1);
                return;
            }
            model.putListing(index, form.result());
            finish();
        }

        @Override void buttons(Window window, Buttons add) {
            if (index < 0) return;
            add.add(Component.translatable(TEXT + "remove").withStyle(ChatFormatting.RED), null, () -> {
                model.removeListing(index);
                finish();
            });
        }

        private void finish() {
            done = true;
            npc.trySave();
            TradeEditor.this.show();
        }
    }

    /** The bank of the NPC. */
    private final class Bank extends FormWindow {
        private final Fields.Input input = new Fields.Input();
        private boolean changed;
        private boolean done;

        Bank() { super(TradeEditor.this.desk); }

        @Override Component title() { return Component.translatable(TEXT + "banker"); }
        @Override FormInput input() { return input; }
        @Override EditorCatalog catalog() { return npc.catalog(); }
        @Override boolean isDirty() { return changed; }
        @Override boolean isDone() { return done; }
        @Override Component closeLabel() { return Component.translatable(TEXT + "back"); }
        @Override void closed() { TradeEditor.this.show(); }

        @Override List<FormField> rows(boolean all) {
            Fields rows = new Fields(TEXT);
            rows.note(Fields.key(TEXT + "bank_tab_config_save_persists_via"));
            rows.text("bank_name", 96, model::getBankNameField, value -> {
                model.setBankNameField(value);
                changed = true;
            }).required();
            rows.whole("max_tabs", TraderBankerAdminScreenModel.MIN_TABS, TraderBankerAdminScreenModel.MAX_TABS,
                    () -> Integer.parseInt(model.getMaxTabsField()), value -> {
                        model.setMaxTabsField(String.valueOf(value));
                        changed = true;
                    });
            rows.whole("tab_upgrade_cost", 0, MAX_COST, () -> Integer.parseInt(model.getTabUpgradeCostField()), value -> {
                model.setTabUpgradeCostField(String.valueOf(value));
                changed = true;
            });
            rows.pick("tab_upgrade_item", Source.ITEM, model::getTabUpgradeItemField, value -> {
                if (!exists(value)) throw new FormField.FormException(Fields.key(TEXT + "no_such_item"));
                model.setTabUpgradeItemField(value);
                changed = true;
            }).required().itemData();
            return rows.rows();
        }

        private boolean exists(String item) {
            try {
                return Payment.stack(desk.player.registryAccess(), ItemKind.of(item), 1).isPresent();
            } catch (IllegalArgumentException malformed) {
                return false;
            }
        }

        @Override void save() {
            String problem = input.isClean(rows(true)) ? model.commitBankerConfig() : "";
            if (problem != null) {
                say(problem.isEmpty() ? Component.translatable(TEXT + "fix_the_highlighted_field_s")
                        : Component.literal(problem), ChatFormatting.RED);
                return;
            }
            done = true;
            npc.trySave();
            TradeEditor.this.show();
        }
    }
}

package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.npc.OfferForm;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

/** One offer of an NPC's shop, opened from the list of offers. */
final class OfferScreen extends FormScreen implements ChildScreen {

    private final Screen parent;
    private final OfferForm form;
    private final Consumer<TradeListing> onSave;
    private boolean dirty;

    /** @param offer the offer to change, or null for a new one */
    OfferScreen(Screen parent, TradeListing offer, EditorCatalog catalog, Consumer<TradeListing> onSave) {
        super(Component.translatable(offer == null ? "gui.storynpcs.offer.new" : "gui.storynpcs.offer.edit"));
        this.parent = parent;
        this.form = new OfferForm(offer, catalog);
        this.onSave = onSave;
    }

    @Override public Screen parent() { return parent; }
    @Override protected FormInput input() { return form; }
    @Override protected EditorCatalog catalog() { return form.catalog(); }
    @Override protected List<FormField> buildRows(boolean all) { return form.fields(all); }
    @Override protected boolean isDirty() { return dirty; }
    @Override protected boolean isSaving() { return false; }
    @Override protected void act(FormField.Action action) {}
    @Override protected void changed() { dirty = true; }

    @Override
    protected void initContent() {
        placeForm(contentLeft(), contentWidth());
        rebuildRows();
        addFooterAction(Component.translatable(showsAll() ? "gui.storynpcs.npc_form.show_simple"
                : "gui.storynpcs.npc_form.show_all"), b -> {
            showAll(!showsAll());
            rebuildWidgets();
        });
        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.save_listing"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.trader_banker_admin.cancel"), b -> onClose());
        refreshStatus();
    }

    @Override
    protected void save() {
        OfferForm.Problem problem = form.problem();
        if (problem != null) {
            showProblem(problem.field(), problem.text(), 1);
            return;
        }
        minecraft.setScreen(parent);
        onSave.accept(form.result());
    }

    @Override
    protected void closed() { minecraft.setScreen(parent); }
}

package com.storynpcs.lite.editor;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.faction.FactionSerde;
import com.storynpcs.editor.EditorRevisions;
import com.storynpcs.editor.FactionEditorScreenModel;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.lite.window.Window;
import com.storynpcs.network.ClientboundFactionEditorOpenPayload;
import com.storynpcs.network.ClientboundFactionSaveResultPayload;
import com.storynpcs.network.ServerboundFactionDeletePayload;
import com.storynpcs.network.ServerboundFactionSavePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;

/** The faction editor: the list of factions, and a form for one of them. */
final class FactionEditor extends FormWindow {
    private static final String TEXT = "gui.storynpcs.faction_editor.";
    private static final int MAX_POINTS = 1_000_000;

    private final FactionEditorScreenModel model = new FactionEditorScreenModel();
    private final PayloadBoundRequestId requestIds = new PayloadBoundRequestId();
    private final Runnable back;
    private final boolean single;
    private Fields.Input input = new Fields.Input();

    private FactionEditor(Desk desk, ClientboundFactionEditorOpenPayload payload) {
        super(desk);
        back = desk.wayBack();
        model.loadFactions(FactionSerde.fromJsonList(payload.factionsJson()));
        model.loadExpectedRevisions(EditorRevisions.parse(payload.revisionsJson()));
        model.recordRevisionHint(payload.factionId(), payload.revision());
        single = !payload.factionId().isBlank() && model.beginEdit(NamespacedId.of(payload.factionId()));
    }

    static void open(Desk desk, ClientboundFactionEditorOpenPayload payload) {
        desk.factions = new FactionEditor(desk, payload);
        desk.factions.show();
    }

    void onResult(ClientboundFactionSaveResultPayload result) {
        if (!requestIds.matchesCurrent(result.requestId())) return;
        requestIds.acknowledge(result.requestId());
        Faction edited = model.getEditing();
        model.onSaveResult(result.success(), result.message(), FactionSerde.fromJsonList(result.factionsJson()));
        if (edited != null) model.recordCommittedRevision(edited.getId().toString(), result.revision());
        saved(result.success(), result.message());
    }

    @Override void show() {
        if (model.getMode() == FactionEditorScreenModel.Mode.EDIT) super.show();
        else list();
    }

    private void list() {
        Window window = new Window(desk.player, Component.translatable(TEXT + "faction_editor")).columns(2);
        sayStatus(window);
        List<Faction> factions = model.getFilteredFactions();
        if (factions.isEmpty()) {
            window.say(Component.translatable(TEXT + (model.factionCount() == 0 ? "no_factions_defined_yet_create_one"
                    : "no_factions_match_the_filter")));
        }
        window.line("filter", Component.translatable(KEY + "picker.search"), model.getListFilter(), 64);
        window.line("name", Component.translatable("gui.storynpcs.lite.new_faction"), "", 64);
        window.button(Component.translatable(KEY + "picker.search"), null, answer -> {
            model.setListFilter(answer.getText("filter"));
            list();
        });
        window.button(Component.translatable(TEXT + "new"), null, answer -> {
            create(answer.getText("name").trim());
            show();
        });
        for (Faction faction : factions) {
            window.button(Component.literal(faction.getName()), Component.literal(faction.getId().toString()), answer -> {
                model.beginEdit(faction.getId());
                input = new Fields.Input();
                show();
            });
        }
        window.exit(Component.translatable(TEXT + "close"), this::closed).open();
    }

    private void create(String name) {
        NamespacedId id = name.isEmpty() ? null : EntryIds.forName(name, "faction", taken -> model.getFactions().stream()
                .anyMatch(faction -> taken.equals(faction.getId())));
        if (!model.beginNew(id, name)) say(Component.literal(model.getStatusMessage()), ChatFormatting.RED);
        input = new Fields.Input();
    }

    // ---- one faction ----

    @Override Component title() { return Component.literal(model.getEditing().getName()); }
    @Override FormInput input() { return input; }
    @Override EditorCatalog catalog() { return EditorCatalog.EMPTY; }
    @Override boolean isDirty() { return model.isDirty(); }

    @Override Component closeLabel() {
        return single ? super.closeLabel() : Component.translatable(TEXT + "back");
    }

    @Override void closed() {
        if (!single && model.getMode() == FactionEditorScreenModel.Mode.EDIT) {
            model.backToList();
            list();
            return;
        }
        desk.factions = null;
        back.run();
    }

    @Override List<FormField> rows(boolean all) {
        Faction faction = model.getEditing();
        Fields rows = new Fields(TEXT);
        rows.note(FormText.literal(faction.getId().toString()));
        rows.note(Fields.key(TEXT + "below_hostile_attacked_on_sight_at"));
        rows.text("name", 64, faction::getName, model::setName).required();
        rows.whole("default_points", 0, MAX_POINTS, faction::getDefaultPoints, model::setDefaultPoints);
        rows.whole("hostile_below", 0, MAX_POINTS, faction::getHostileThreshold, model::setHostileThreshold);
        rows.whole("friendly_at_above", 0, MAX_POINTS, faction::getFriendlyThreshold, model::setFriendlyThreshold);
        return rows.rows();
    }

    @Override void buttons(Window window, Buttons add) {
        if (model.isEditingNew()) return;
        add.add(Component.translatable(TEXT + (model.isDeleteArmed() ? "sure" : "delete")).withStyle(ChatFormatting.RED),
                null, this::delete);
    }

    @Override void save() {
        if (!input.isClean(rows(true))) {
            say(Component.translatable(TEXT + "fix_the_highlighted_field_s"), ChatFormatting.RED);
            return;
        }
        String problem = model.validateForSave();
        if (problem != null) {
            say(Component.literal(problem), ChatFormatting.RED);
            return;
        }
        String json = model.saveJson();
        desk.send(new ServerboundFactionSavePayload(json, model.expectedRevision(), requestIds.forPayload(json)));
    }

    private void delete() {
        if (model.confirmDeleteClick()) {
            String id = model.getEditing().getId().toString();
            desk.send(new ServerboundFactionDeletePayload(id, model.expectedRevision(), requestIds.forPayload("delete " + id)));
            if (single && model.getMode() == FactionEditorScreenModel.Mode.LIST) {
                closed();
                return;
            }
        }
        show();
    }
}

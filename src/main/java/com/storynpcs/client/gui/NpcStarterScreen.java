package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.npc.NpcEditSession;
import com.storynpcs.editor.npc.NpcStarter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * First screen for an NPC that was just placed: what should it be? The choice
 * fills in the definition, is saved at once, and opens the editor. Closing the
 * screen leaves a plain NPC standing there, as before.
 */
public final class NpcStarterScreen extends UiScreen {

    private static final int ENTRY_H = 24;

    private final String npcJson;
    private final long revision;
    private final EditorCatalog catalog;
    private final String name;
    private final NpcPreview preview = new NpcPreview();
    private final SelectionModel<NpcStarter> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();
    private NpcStarter chosen = NpcStarter.VILLAGER;

    public NpcStarterScreen(NpcDefinition npc, long revision, EditorCatalog catalog) {
        super(Component.translatable("gui.storynpcs.npc_form.starter"));
        this.npcJson = NpcDefinitionSerde.toJson(npc);
        this.revision = revision;
        this.catalog = catalog;
        this.name = catalog.names().isEmpty() ? null : catalog.names().get(0);
        this.selection.setItems(List.of(NpcStarter.values()));
        this.selection.select(chosen);
    }

    @Override
    protected void initContent() {
        boolean wide = contentWidth() >= 280;
        int listW = contentWidth() - (wide ? NpcPreview.WIDTH + UiTheme.PAD_M : 0);
        var list = new SelectableList<NpcStarter, NpcStarter>(contentLeft(), contentTop(), listW,
                contentBottom() - contentTop(), ENTRY_H, starter -> starter,
                starter -> PickLists.text(starter.label()), selection, scroll);
        list.setDetailRenderer(starter -> PickLists.text(starter.description()));
        list.setRows(List.of(NpcStarter.values()));
        list.setOnSelect(starter -> {
            chosen = starter;
            preview.show(started());
        });
        list.setOnActivate(starter -> start());
        addRenderableWidget(list);
        if (wide) {
            preview.setRectangle(NpcPreview.WIDTH, contentBottom() - contentTop(),
                    contentRight() - NpcPreview.WIDTH, contentTop());
            addRenderableWidget(preview);
        }
        preview.show(started());
        setInitialFocus(list);
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.starter.use"), b -> start());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.close"), b -> onClose());
        setStatus(Component.translatable("gui.storynpcs.npc_form.starter.changeable"));
    }

    private NpcDefinition started() {
        NpcDefinition npc = NpcDefinitionSerde.fromJson(npcJson).orElseThrow();
        chosen.applyTo(npc, catalog, text -> PickLists.text(text).getString(), name);
        return npc;
    }

    private void start() {
        NpcEditSession session = chosen == NpcStarter.BLANK
                ? new NpcEditSession(started(), revision, catalog)
                : NpcEditSession.started(started(), revision, catalog);
        session.openAt(chosen.opensAt());
        minecraft.setScreen(new NpcEditorScreen(session).openedFrom(openedFrom()));
        if (session.isDirty()) NpcEditorScreen.send(session);
    }

    @Override
    public void tick() { preview.tick(); }

    @Override
    protected void renderContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}
}

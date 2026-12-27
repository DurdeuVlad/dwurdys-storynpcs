package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.gui.animation.AnimationsScreen;
import com.storynpcs.client.render.PaintedSkins;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.npc.FormSection;
import com.storynpcs.editor.npc.NpcEditSession;
import com.storynpcs.editor.npc.NpcForm;
import com.storynpcs.network.ServerboundNpcSavePayload;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.PacketDistributor;

import java.util.List;
import java.util.UUID;

/**
 * The NPC editor: sections on the left, the rows of the open section in the
 * middle, and the NPC itself on the right. The rows come from {@link NpcForm}.
 * Common options show at once, the rest after a click on "All".
 */
public class NpcEditorScreen extends FormScreen {

    private static final int SIDEBAR_W = 78;
    /** Below this width the form needs the room more than the preview does. */
    private static final int MIN_WIDTH_FOR_PREVIEW = 360;

    private final NpcEditSession session;
    private final NpcForm form;
    private final NpcPreview preview = new NpcPreview();
    private long removeArmedUntilMs;

    public NpcEditorScreen(NpcEditSession session) {
        super(Component.literal(session.npc().getDisplay().getName()));
        this.session = session;
        this.form = session.form();
        form.setHere(WorldFormScreen.HERE);
    }

    /** Sends the session's NPC to the server; the open screen gets the answer. */
    static void send(NpcEditSession session) {
        NpcEditSession.Submission save = session.submit();
        PacketDistributor.sendToServer(new ServerboundNpcSavePayload(
                save.npcId(), save.json(), save.expectedRevision(), save.requestId(), "", save.skin()));
    }

    public void onSaveResult(UUID requestId, boolean success, String message, long revision) {
        if (session.onResult(requestId, success, revision)) showSaveResult(success, message);
    }

    @Override protected FormInput input() { return form; }
    @Override protected EditorCatalog catalog() { return form.catalog(); }
    @Override protected List<FormField> buildRows(boolean all) { return form.fields(session.section(), all); }
    @Override protected boolean isDirty() { return session.isDirty(); }
    @Override protected boolean isSaving() { return session.isSaving(); }
    @Override protected void changed() { preview.show(session.npc()); }

    // ---- layout ----

    @Override
    protected void initContent() {
        initSidebar();
        PaintedSkins.showDraft(session.npc().getId(), session.skin());
        boolean showPreview = contentWidth() >= MIN_WIDTH_FOR_PREVIEW;
        int formX = contentLeft() + SIDEBAR_W + UiTheme.PAD_M;
        placeForm(formX, contentRight() - formX - (showPreview ? NpcPreview.WIDTH + UiTheme.PAD_M : 0));
        if (showPreview) {
            preview.place(NpcPreview.WIDTH, Math.min(190, contentBottom() - contentTop()),
                    contentRight() - NpcPreview.WIDTH, contentTop());
            addRenderableWidget(preview);
        }
        preview.show(session.npc());
        rebuildRows();
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.remove"), b -> remove());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.save"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.close"), b -> onClose());
        refreshStatus();
    }

    private void initSidebar() {
        FormSection[] sections = FormSection.values();
        for (int i = 0; i < sections.length; i++) {
            FormSection section = sections[i];
            addRenderableWidget(FlatButton.of(PickLists.text(section.label()), contentLeft(),
                    contentTop() + i * ROW_H, SIDEBAR_W, () -> openSection(section))
                    .leftAligned().chosen(section == session.section()));
        }
        addDetailSwitch(contentLeft(), SIDEBAR_W);
    }

    private void openSection(FormSection section) {
        session.openAt(section);
        scroll.scrollTo(0);
        rebuildWidgets();
    }

    // ---- input ----

    @Override
    protected void act(FormField.Action action) {
        switch (action) {
            case OPEN_SKIN -> minecraft.setScreen(new SkinEditorScreen(session).openedFrom(openedFrom()));
            case OPEN_ITEMS -> minecraft.setScreen(new NpcEquipmentScreen(session).openedFrom(openedFrom()));
            case OPEN_TRADE -> minecraft.setScreen(new TraderBankerAdminScreen(session).openedFrom(openedFrom()));
            case OPEN_RULES -> minecraft.setScreen(new NpcRulesScreen(session).openedFrom(openedFrom()));
            case CREATE_DIALOGUE -> createDialogue();
            case EDIT_DIALOGUE -> {
                if (session.isDirty() && !trySave()) return;
                command("storynpcs dialogue edit " + session.npc().getDialogueId());
            }
            case OPEN_ANIMATIONS -> minecraft.setScreen(new AnimationsScreen(this, session.npc()));
            default -> { }
        }
    }

    NpcDefinition npc() { return session.npc(); }

    void knowDialogue(String id, String title) { form.knowDialogue(id, title); }

    /** Makes an empty conversation for this NPC, saves the link, and lets the server open its editor. */
    private void createDialogue() {
        if (!form.problems().isEmpty()) {
            save();
            return;
        }
        NpcDefinition npc = session.npc();
        String base = npc.getId().getPath() + "_dialogue";
        NamespacedId id = NamespacedId.of(npc.getId().getNamespace(), base);
        for (int i = 2; form.catalog().has(FormField.Source.DIALOGUE, id.toString()); i++) {
            id = NamespacedId.of(npc.getId().getNamespace(), base + "_" + i);
        }
        // In this order: the server only accepts a link to a conversation that exists.
        command("storynpcs dialogue create " + id + " " + npc.getDisplay().getName());
        npc.setDialogueId(id);
        send(session);
    }

    /** Takes the NPC out of the world on the second click; its definition stays and can be spawned again. */
    private void remove() {
        if (System.currentTimeMillis() >= removeArmedUntilMs) {
            removeArmedUntilMs = System.currentTimeMillis() + 5000;
            echo(Component.translatable("gui.storynpcs.npc_form.remove_again").withStyle(UiCompat.color(UiTheme.WARNING)), 5000);
            return;
        }
        command("storynpcs npc despawn " + session.npc().getId());
        closed();
    }

    @Override
    protected void save() { trySave(); }

    /** @return whether the NPC is on its way to the server */
    private boolean trySave() {
        List<NpcForm.Problem> problems = form.problems();
        if (!problems.isEmpty()) {
            session.openAt(problems.get(0).section());
            showProblem(problems.get(0).field(), problems.get(0).text(), problems.size());
            return false;
        }
        send(session);
        showSaving();
        return true;
    }

    @Override
    public void tick() { preview.tick(); }
}

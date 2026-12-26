package com.storynpcs.lite.editor;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.npc.FormSection;
import com.storynpcs.editor.npc.NpcEditSession;
import com.storynpcs.editor.npc.NpcForm;
import com.storynpcs.editor.npc.NpcStarter;
import com.storynpcs.lite.window.Window;
import com.storynpcs.network.ClientboundNpcEditorOpenPayload;
import com.storynpcs.network.ClientboundNpcSaveResultPayload;
import com.storynpcs.network.ServerboundNpcSavePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.regex.Pattern;

/** The NPC editor: a window with the sections, and one for each of them. */
final class NpcEditor extends FormWindow {
    /** Movements, painting and body parts that a client without the mod cannot show. */
    private static final Pattern NOT_SHOWN = Pattern.compile("look\\.(header\\.(animations|proportions|parts)"
            + "|animation\\..*|open_animations|paint|skin_painted|limb\\..*|part\\..*|glow.*|breathing|tint|pose|mob_texture)");
    private static final String PAINTED = "painted";

    private final NpcEditSession session;
    private final Runnable back;
    private boolean inSection;
    private boolean removing;

    private NpcEditor(Desk desk, NpcEditSession session, Runnable back) {
        super(desk);
        this.session = session;
        this.back = back;
    }

    static void open(Desk desk, ClientboundNpcEditorOpenPayload payload) {
        NpcDefinition npc = NpcDefinitionSerde.fromJson(payload.npcJson()).orElseThrow();
        EditorCatalog catalog = EditorCatalog.fromJson(payload.catalogJson());
        Runnable back = desk.wayBack();
        if (payload.created()) {
            chooseStarter(desk, payload, catalog, back);
            return;
        }
        desk.npc = new NpcEditor(desk, new NpcEditSession(npc, payload.revision(), catalog), back);
        desk.npc.overview();
    }

    /** First window for an NPC that was just placed: what should it be? */
    private static void chooseStarter(Desk desk, ClientboundNpcEditorOpenPayload payload, EditorCatalog catalog, Runnable back) {
        Window window = new Window(desk.player, Component.translatable(KEY + "starter"))
                .say(Component.translatable(KEY + "starter.changeable"));
        String name = catalog.names().isEmpty() ? null : catalog.names().get(0);
        for (NpcStarter starter : NpcStarter.values()) {
            window.button(Lists.text(starter.label()), Lists.text(starter.description()), answer -> {
                NpcDefinition npc = NpcDefinitionSerde.fromJson(payload.npcJson()).orElseThrow();
                starter.applyTo(npc, catalog, text -> desk.words(Lists.text(text)), name);
                desk.npc = new NpcEditor(desk, starter == NpcStarter.BLANK
                        ? new NpcEditSession(npc, payload.revision(), catalog)
                        : NpcEditSession.started(npc, payload.revision(), catalog), back);
                if (desk.npc.isDirty()) desk.npc.send();
                desk.npc.openSection(starter.opensAt());
            });
        }
        window.open();
    }

    NpcEditSession session() { return session; }

    /** Shows the window that was open last. */
    void again() {
        if (inSection) show();
        else overview();
    }

    private void overview() {
        inSection = false;
        Window window = new Window(desk.player, title()).columns(2);
        sayStatus(window);
        for (FormSection section : FormSection.values()) {
            window.button(Lists.text(section.label()), () -> openSection(section));
        }
        window.button(saveLabel(), () -> {
            save();
            again();
        });
        window.button(Component.translatable(KEY + (removing ? "remove_again" : "remove")).withStyle(ChatFormatting.RED), this::remove);
        window.exit(Component.translatable(KEY + "close"), super::close).open();
    }

    private void openSection(FormSection section) {
        removing = false;
        inSection = true;
        session.openAt(section);
        show();
    }

    // ---- the open section ----

    @Override Component title() {
        Component name = Component.literal(session.npc().getDisplay().getName());
        return inSection ? name.copy().append(" - ").append(Lists.text(session.section().label())) : name;
    }

    @Override FormInput input() { return session.form(); }
    @Override EditorCatalog catalog() { return session.form().catalog(); }
    @Override boolean isDirty() { return session.isDirty(); }
    @Override Component closeLabel() { return Component.translatable(KEY + "back"); }

    @Override List<FormField> rows(boolean all) {
        List<FormField> rows = session.form().fields(session.section(), all).stream()
                .filter(row -> !NOT_SHOWN.matcher(row.id()).matches()).toList();
        for (FormField row : rows) {
            if (!row.id().equals("look.skin_from")) continue;
            row.options(row.options().stream().filter(option -> !option.value().equalsIgnoreCase(PAINTED)).toList());
        }
        return rows;
    }

    /** Back to the sections; nothing is lost by that. */
    @Override void close() {
        if (inSection) overview();
        else super.close();
    }

    @Override void show() {
        if (inSection) super.show();
        else overview();
    }

    @Override void closed() {
        desk.npc = null;
        back.run();
    }

    // ---- what the buttons do ----

    @Override void act(FormField.Action action) {
        switch (action) {
            case OPEN_ITEMS -> new EquipmentWindow(this).open();
            case OPEN_TRADE -> new TradeEditor(this).show();
            case OPEN_RULES -> new RulesEditor(this).show();
            case CREATE_DIALOGUE -> createDialogue();
            case EDIT_DIALOGUE -> editDialogue();
            default -> show();
        }
    }

    private void editDialogue() {
        if (isDirty() && !trySave()) {
            show();
            return;
        }
        desk.from(this::again, () -> desk.command("storynpcs dialogue edit " + session.npc().getDialogueId()));
    }

    /** Makes an empty conversation for this NPC, saves the link, and opens the editor of it. */
    private void createDialogue() {
        if (!session.form().problems().isEmpty()) {
            trySave();
            show();
            return;
        }
        NpcDefinition npc = session.npc();
        String base = npc.getId().getPath() + "_dialogue";
        NamespacedId id = NamespacedId.of(npc.getId().getNamespace(), base);
        for (int i = 2; catalog().has(FormField.Source.DIALOGUE, id.toString()); i++) {
            id = NamespacedId.of(npc.getId().getNamespace(), base + "_" + i);
        }
        NamespacedId made = id;
        // In this order: the server only accepts a link to a conversation that exists.
        desk.from(this::again, () -> desk.command("storynpcs dialogue create " + made + " " + npc.getDisplay().getName()));
        npc.setDialogueId(made);
        send();
    }

    /** Takes the NPC out of the world on the second click; its definition stays and can be spawned again. */
    private void remove() {
        if (!removing) {
            removing = true;
            overview();
            return;
        }
        desk.command("storynpcs npc despawn " + session.npc().getId());
        closed();
    }

    @Override void save() { trySave(); }

    /** @return whether the server took it */
    boolean trySave() {
        List<NpcForm.Problem> problems = session.form().problems();
        if (!problems.isEmpty()) {
            NpcForm.Problem first = problems.getFirst();
            session.openAt(first.section());
            inSection = true;
            sayProblem(first.field(), first.text(), problems.size());
            return false;
        }
        send();
        return !session.isDirty();
    }

    void send() {
        NpcEditSession.Submission save = session.submit();
        desk.send(new ServerboundNpcSavePayload(save.npcId(), save.json(), save.expectedRevision(), save.requestId(),
                "", save.skin()));
    }

    void onResult(ClientboundNpcSaveResultPayload result) {
        if (session.onResult(result.requestId(), result.success(), result.revision())) {
            saved(result.success(), result.message());
        }
    }
}

package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.editor.block.BlockForm;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.network.ClientboundBlockEditResultPayload;
import com.storynpcs.network.ServerboundBlockEditPayload;
import com.storynpcs.service.BlockEditResult;
import com.storynpcs.service.BlockEditService.Action;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** The settings of a placed block. The rows come from {@link BlockForm}. */
public class BlockEditorScreen extends FormScreen {

    private static final int REPLACE_MS = 10_000;

    private final BlockPos pos;
    private final BlockForm form;
    private long replaceArmedUntilMs;

    public BlockEditorScreen(BlockPos pos, BlockForm form) {
        super(Component.translatable("block.storynpcs." + form.kind().path()));
        this.pos = pos;
        this.form = form;
    }

    @Override protected FormInput input() { return form; }
    @Override protected EditorCatalog catalog() { return form.catalog(); }
    @Override protected List<FormField> buildRows(boolean all) { return form.fields(all); }
    @Override protected boolean isDirty() { return form.isDirty(); }
    @Override protected boolean isSaving() { return form.isSaving(); }

    @Override
    protected void initContent() {
        placeForm(contentLeft() + UiTheme.PAD_S, contentWidth() - UiTheme.PAD_S);
        rebuildRows();
        if (form.fields(true).size() > form.fields(false).size()) {
            boolean all = showsAll();
            addFooterAction(Component.translatable(all ? "gui.storynpcs.npc_form.show_simple"
                    : "gui.storynpcs.npc_form.show_all"), b -> {
                        showAll(!all);
                        rebuildWidgets();
                    });
        }
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.save"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.npc_form.close"), b -> onClose());
        refreshStatus();
    }

    @Override
    protected void act(FormField.Action action) {
        switch (action) {
            case SAVE_COPY -> send(System.currentTimeMillis() < replaceArmedUntilMs
                    ? Action.REPLACE_COPY : Action.COPY);
            case START_BUILDING -> send(Action.BUILD);
            case RESET_BUILDING -> send(Action.RESET);
            default -> { }
        }
    }

    @Override protected void save() { send(Action.SAVE); }

    /** Another name is another building. */
    @Override protected void changed() { replaceArmedUntilMs = 0; }

    private void send(Action action) {
        List<BlockForm.Problem> problems = form.problems();
        if (!problems.isEmpty()) {
            showProblem(problems.get(0).field(), problems.get(0).text(), problems.size());
            return;
        }
        BlockForm.Submission change = form.submit(action.name());
        PacketDistributor.sendToServer(new ServerboundBlockEditPayload(pos, form.kind(), action, change.json(),
                change.requestId()));
        showSaving();
    }

    public void onResult(ClientboundBlockEditResultPayload result) {
        if (!form.onResult(result.requestId(), result.success(), result.status())) return;
        boolean exists = result.text().equals(BlockEditResult.EXISTS);
        replaceArmedUntilMs = exists ? System.currentTimeMillis() + REPLACE_MS : 0;
        rebuildRows();
        refreshStatus();
        echo(Component.translatable("gui.storynpcs.npc_form.block.result." + result.text(), result.detail())
                .withColor(result.success() ? UiTheme.SUCCESS : exists ? UiTheme.WARNING : UiTheme.DANGER),
                result.success() ? 4_000 : REPLACE_MS);
    }
}

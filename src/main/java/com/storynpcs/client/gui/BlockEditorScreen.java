package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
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
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import com.storynpcs.compat.net.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** The settings of a placed block. The rows come from {@link BlockForm}. */
public class BlockEditorScreen extends FormScreen {

    private static final int REPLACE_MS = 10_000;
    private static final int HEAD_LINE_H = 10;

    private final BlockPos pos;
    private final BlockForm form;
    private long replaceArmedUntilMs;
    /** What the server had against the last request; null for nothing. */
    private Component refusal;
    /** What the block is for, how it does, and what went wrong: above the rows, as long as it takes. */
    private final List<HeadLine> head = new ArrayList<>();

    private record HeadLine(FormattedCharSequence text, int color) {}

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
        layOutHead();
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

    private void layOutHead() {
        head.clear();
        addToHead(PickLists.text(form.about()), UiTheme.TEXT_MUTED);
        if (form.status() != null) addToHead(PickLists.text(form.status()), UiTheme.TEXT);
        if (refusal != null) addToHead(refusal, UiTheme.DANGER);
        rebuildRows();
    }

    private void addToHead(Component text, int color) {
        for (FormattedCharSequence line : font.split(text, contentWidth() - UiTheme.PAD_M)) {
            head.add(new HeadLine(line, color));
        }
    }

    @Override
    protected int contentTop() { return super.contentTop() + head.size() * HEAD_LINE_H + UiTheme.PAD_XS; }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int y = super.contentTop();
        for (HeadLine line : head) {
            graphics.drawString(font, line.text(), contentLeft() + UiTheme.PAD_S, y, line.color());
            y += HEAD_LINE_H;
        }
        super.renderContent(graphics, mouseX, mouseY, partialTick);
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
        Component answer = Component.translatable("gui.storynpcs.npc_form.block.result." + result.text(),
                result.detail());
        refusal = result.success() ? null : answer;
        layOutHead();
        refreshStatus();
        if (result.success()) echo(answer.copy().withStyle(UiCompat.color(UiTheme.SUCCESS)), 4_000);
    }
}

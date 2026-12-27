package com.storynpcs.client.gui;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.quest.Aim;
import com.storynpcs.editor.quest.PartForm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;
import java.util.function.Consumer;

/** One step or reward of a quest, opened from the quest editor. */
final class QuestPartScreen<T> extends FormScreen implements ChildScreen {

    /** Where this player stands and what they look at behind the window. */
    static final Aim AIM = new Aim() {
        @Override public String place() { return written(Minecraft.getInstance().player.blockPosition()); }

        @Override public String block() {
            return Minecraft.getInstance().hitResult instanceof BlockHitResult hit
                    && hit.getType() == HitResult.Type.BLOCK ? written(hit.getBlockPos()) : "";
        }

        private String written(BlockPos pos) {
            return Minecraft.getInstance().level.dimension().identifier() + "@" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
        }
    };

    private final Screen parent;
    private final PartForm<T> form;
    private final Consumer<T> onDone;
    private boolean dirty;

    QuestPartScreen(Component title, Screen parent, PartForm<T> form, Consumer<T> onDone) {
        super(title);
        this.parent = parent;
        this.form = form;
        this.onDone = onDone;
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
        addFooterAction(Component.translatable("gui.storynpcs.quest_editor.ok"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.quest_editor.cancel"), b -> closed());
        refreshStatus();
    }

    @Override
    protected void save() {
        PartForm.Problem problem = form.problem();
        if (problem != null) {
            showProblem(problem.field(), problem.text(), 1);
            return;
        }
        onDone.accept(form.result());
        minecraft.setScreen(parent);
    }

    /** What is kept here still waits for the quest to be saved. */
    @Override
    protected void refreshStatus() { setStatus(null); }

    @Override
    protected void closed() { minecraft.setScreen(parent); }
}

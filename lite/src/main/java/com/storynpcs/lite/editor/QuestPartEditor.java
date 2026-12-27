package com.storynpcs.lite.editor;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.quest.PartForm;
import com.storynpcs.lite.window.Window;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** One objective or reward of a quest. What is kept here still waits for the quest to be saved. */
final class QuestPartEditor<T> extends FormWindow {
    private final String title;
    private final PartForm<T> form;
    private final Consumer<T> onDone;
    private final Runnable remove;
    private final Runnable back;
    private final String before;
    private boolean done;

    /** @param remove takes it out of the quest; null for a new one */
    QuestPartEditor(Desk desk, String title, PartForm<T> form, Consumer<T> onDone, Runnable remove, Runnable back) {
        super(desk);
        this.title = title;
        this.form = form;
        this.onDone = onDone;
        this.remove = remove;
        this.back = back;
        before = written();
    }

    @Override Component title() { return Component.translatable("gui.storynpcs.lite." + title); }
    @Override FormInput input() { return form; }
    @Override EditorCatalog catalog() { return form.catalog(); }
    @Override List<FormField> rows(boolean all) { return form.fields(all); }
    @Override boolean isDirty() { return !written().equals(before); }
    @Override boolean isDone() { return done; }
    @Override Component saveLabel() { return Component.translatable(QuestEditor.TEXT + "ok"); }
    @Override Component closeLabel() { return Component.translatable(QuestEditor.TEXT + "cancel"); }
    @Override void closed() { back.run(); }

    private String written() {
        return rows(true).stream().map(row -> row.id() + "=" + form.value(row)).collect(Collectors.joining("\n"));
    }

    @Override void buttons(Window window, Buttons add) {
        if (remove == null) return;
        add.add(Component.translatable(QuestEditor.TEXT + "remove_row").withStyle(ChatFormatting.RED), null, () -> {
            remove.run();
            back.run();
        });
    }

    @Override void save() {
        PartForm.Problem problem = form.problem();
        if (problem != null) {
            sayProblem(problem.field(), problem.text(), 1);
            return;
        }
        onDone.accept(form.result());
        done = true;
        back.run();
    }
}

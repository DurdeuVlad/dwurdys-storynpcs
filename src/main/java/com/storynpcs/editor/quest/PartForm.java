package com.storynpcs.editor.quest;

import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * One step or one reward of a quest in a small window of its own.
 *
 * @param <T> {@link QuestObjective} or {@link QuestReward}; a copy, so that leaving the window changes nothing
 */
public final class PartForm<T> extends FormInput {

    private final EditorCatalog catalog;
    private final T part;
    private final Function<PartForm<T>, List<FormField>> rows;
    private final Map<String, String> targets = new HashMap<>();

    private PartForm(T part, EditorCatalog catalog, Function<PartForm<T>, List<FormField>> rows) {
        this.part = part;
        this.catalog = catalog;
        this.rows = rows;
    }

    /** @param step the step to change, or null for a new one */
    public static PartForm<QuestObjective> of(QuestObjective step, EditorCatalog catalog, Aim aim) {
        QuestObjective part = step == null ? new QuestObjective("", QuestObjective.Type.KILL_ENTITY, "", 1) : step.copy();
        return new PartForm<>(part, catalog, form -> new StepRows(form, "step", part, aim, form.targets).build());
    }

    /** @param reward the reward to change, or null for a new one */
    public static PartForm<QuestReward> of(QuestReward reward, EditorCatalog catalog) {
        QuestReward part = reward == null ? new QuestReward(QuestReward.Type.ITEM, "", 1) : reward.copy();
        return new PartForm<>(part, catalog, form -> new RewardRows(form, "reward", part, form.targets).build());
    }

    @Override
    public EditorCatalog catalog() { return catalog; }

    public T result() { return part; }

    public List<FormField> fields(boolean all) {
        List<FormField> made = rows.apply(this);
        return all ? made : made.stream().filter(row -> !row.isAdvanced()).toList();
    }

    public record Problem(FormField field, FormText text) {}

    /** The first thing that is missing or wrong, or null. */
    public Problem problem() {
        for (FormField field : fields(true)) {
            FormText error = problemOf(field);
            if (error != null) return new Problem(field, error);
        }
        return null;
    }
}

package com.storynpcs.editor.quest;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** The rows of one step of a quest. */
public final class StepRows extends RowBuilder {

    public static final int MAX_WORDING = 256;

    private final FormInput form;
    private final String id;
    private final QuestObjective step;
    private final Aim aim;
    private final Map<String, String> targets;

    /**
     * @param id      what the ids of the rows begin with
     * @param targets what was chosen for each type, so that looking through the types loses nothing
     */
    public StepRows(FormInput form, String id, QuestObjective step, Aim aim, Map<String, String> targets) {
        super(form);
        this.form = form;
        this.id = id;
        this.step = step;
        this.aim = aim;
        this.targets = targets;
    }

    public List<FormField> build() {
        type();
        target();
        OutsideKind outside = OutsideMod.kind(step.getCustomType()).filter(kind -> step.getType() == QuestObjective.Type.CUSTOM)
                .orElse(null);
        if (outside == null || outside.hasAmount()) {
            FormField count = whole(id + ".count", 1, QuestProgressState.MAX_OBJECTIVE_COUNT,
                    step::getRequiredCount, step::setRequiredCount).label(FormText.of("step.count"));
            if (outside != null && outside.measure() != OutsideKind.Measure.EVENTS) {
                count.label(FormText.of(outside.formText() + ".value"));
            }
        }
        if (step.getType() == QuestObjective.Type.COLLECT_ITEM) {
            toggle(id + ".consume", step::isConsume, step::setConsume).label(FormText.of("step.consume"))
                    .hint(FormText.of("step.consume.hint"));
        }
        if (step.getType().canBeInRegion()) {
            pick(id + ".region", Source.REGION, step::getRegion, step::setRegion).label(FormText.of("step.region"))
                    .hint(FormText.of("step.region.hint")).whenEmpty(FormText.of("step.region.empty"));
        }
        text(id + ".wording", MAX_WORDING, step::getDescription, value -> step.setDescription(value.trim()))
                .label(FormText.of("step.wording")).hint(FormText.of("step.wording.hint"))
                .whenEmpty(FormText.of("step.wording.empty"));
        advanced = step.getGuide().isBlank();
        text(id + ".guide", 256, step::getGuide, value -> {
            if (!QuestTargets.isGuide(value)) throw new FormException(FormText.of("step.guide.error"));
            step.setGuide(value);
        }).label(FormText.of("step.guide")).hint(FormText.of("step.guide.hint"))
                .whenEmpty(FormText.of("step.guide.empty"));
        return rows();
    }

    private String typeNow() {
        return step.getType() == QuestObjective.Type.CUSTOM && OutsideMod.kind(step.getCustomType()).isPresent()
                ? step.getCustomType() : step.getType().name();
    }

    private void type() {
        List<FormField.Option> types = Arrays.stream(QuestObjective.Type.values())
                .map(type -> option("step", type)).toList();
        withOutside(add(id + ".type", Kind.CHOICE).options(types).listed(), OutsideKind.Use.STEP, step.getCustomType())
                .bind(this::typeNow, value -> {
                    if (value.equals(typeNow())) return;
                    targets.put(typeNow(), chosen());
                    boolean outside = OutsideMod.kind(value).isPresent();
                    step.setType(outside ? QuestObjective.Type.CUSTOM : QuestObjective.Type.valueOf(value));
                    step.setCustomType(outside ? value : "");
                    choose(targets.getOrDefault(value, canBeAny() ? QuestTargets.ANY : ""));
                    if (!step.getType().canBeInRegion()) step.setRegion("");
                    if (step.getType() != QuestObjective.Type.COLLECT_ITEM) step.setConsume(false);
                    form.forget(id + ".target");
                }).label(FormText.of("step.type"));
    }

    /** The target, with the data that an item must have. */
    private String chosen() { return (step.getTarget() == null ? "" : step.getTarget()) + step.getItemData(); }

    private void choose(String value) {
        int data = value.indexOf('{');
        step.setTarget((data < 0 ? value : value.substring(0, data)).trim());
        step.setItemData(data < 0 ? "" : value.substring(data));
    }

    private void target() {
        String row = id + ".target";
        String name = "step.target." + step.getType().name().toLowerCase(java.util.Locale.ROOT);
        switch (step.getType()) {
            case KILL_ENTITY -> pick(row, Source.ENEMY, step::getTarget, this::choose).required()
                    .label(FormText.of(name)).hint(FormText.of("step.tag.hint"))
                    .accepts(typed -> typed.startsWith("#") && QuestTargets.isThing(typed));
            case TALK_TO_NPC -> pick(row, Source.NPC, step::getTarget, this::choose).required().label(FormText.of(name));
            case VISIT_LOCATION -> pick(row, Source.PLACE, step::getTarget, this::choose).required()
                    .label(FormText.of(name)).hint(FormText.of("step.place.hint"))
                    .accepts(typed -> QuestTargets.parsePlace(typed).isPresent())
                    .side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> aimed(aim.place()));
            case COLLECT_ITEM -> pick(row, Source.ITEM, this::chosen, this::choose).required().itemData()
                    .maxLength(ItemKind.MAX_LENGTH).label(FormText.of(name)).hint(FormText.of("step.tag.hint"))
                    .accepts(typed -> typed.startsWith("#") && QuestTargets.isThing(typed));
            case CRAFT_ITEM, FISH_ITEM -> any(row, Source.ITEM).label(FormText.of(name))
                    .whenEmpty(FormText.of("step.any_item"));
            case USE_BLOCK -> any(row, Source.ANY_BLOCK).label(FormText.of(name)).whenEmpty(FormText.of("step.any_block"))
                    .accepts(QuestTargets::isBlock).hint(FormText.of("step.block.hint"))
                    .side(FormText.of("step.this_block"), FormText.of("step.this_block.hint"), () -> aimed(aim.block()));
            case CUSTOM -> OutsideMod.kind(step.getCustomType()).ifPresentOrElse(
                    kind -> outsideTarget(row, kind, step::getTarget, this::choose),
                    () -> text(row, 128, step::getTarget, this::choose).required()
                            .label(FormText.of(name)).hint(FormText.of("step.target.custom.hint")));
        }
    }

    private boolean canBeAny() {
        return step.getType() == QuestObjective.Type.CRAFT_ITEM || step.getType() == QuestObjective.Type.FISH_ITEM
                || step.getType() == QuestObjective.Type.USE_BLOCK;
    }

    /** Left empty, everything counts. */
    private FormField any(String row, Source source) {
        return pick(row, source, () -> QuestTargets.ANY.equals(step.getTarget()) ? "" : step.getTarget(),
                value -> choose(value.isBlank() ? QuestTargets.ANY : value))
                .hint(FormText.of("step.tag.hint"))
                .accepts(typed -> typed.startsWith("#") && QuestTargets.isThing(typed));
    }

    private void aimed(String at) {
        if (at.isEmpty()) return;
        choose(at);
        form.forget(id + ".target");
    }
}

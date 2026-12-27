package com.storynpcs.editor.quest;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.DungeonAim;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The rows of one step of a quest. */
public final class StepRows extends RowBuilder {

    public static final int MAX_WORDING = 256;
    private static final int MAX_KINDS = 16;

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
        if ((outside == null || outside.hasAmount()) && step.getType() != QuestObjective.Type.ESCORT_NPC) {
            FormField count = whole(id + ".count", 1, QuestProgressState.MAX_OBJECTIVE_COUNT,
                    step::getRequiredCount, step::setRequiredCount)
                    .label(FormText.of(step.getType() == QuestObjective.Type.DEFEND ? "step.waves" : "step.count"));
            if (outside != null && outside.measure() != OutsideKind.Measure.EVENTS) {
                count.label(FormText.of(outside.formText() + ".value"));
            }
        }
        if (step.getType() == QuestObjective.Type.COLLECT_ITEM) {
            toggle(id + ".consume", step::isConsume, step::setConsume).label(FormText.of("step.consume"))
                    .hint(FormText.of("step.consume.hint"));
        }
        if (step.getType().hasEnemies()) enemies();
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

    private void enemies() {
        FormField first = idList(id + ".enemies", Source.HELPER, MAX_KINDS, ids(step.getEnemies()),
                chosen -> step.setEnemies(chosen.stream().map(NamespacedId::toString).toList()))
                .label(FormText.of("step.enemies")).hint(FormText.of("step.enemies.hint"));
        if (step.getType() == QuestObjective.Type.DEFEND) first.whenEmpty(FormText.of("step.enemies.choose"));
        else first.whenEmpty(FormText.of("step.enemies.none"));
        if (step.getEnemies().isEmpty()) return;
        whole(id + ".enemy_count", 1, QuestObjective.MAX_ENEMIES, step::getEnemyCount, step::setEnemyCount)
                .label(FormText.of("step.enemy_count"));
        if (step.getType() == QuestObjective.Type.ESCORT_NPC) {
            whole(id + ".ambushes", 1, QuestObjective.MAX_AMBUSHES, step::getAmbushes, step::setAmbushes)
                    .label(FormText.of("step.ambushes")).hint(FormText.of("step.ambushes.hint"));
        }
    }

    private static List<NamespacedId> ids(List<String> written) {
        List<NamespacedId> ids = new ArrayList<>();
        for (String id : written) {
            try {
                ids.add(NamespacedId.of(id));
            } catch (IllegalArgumentException malformed) {
                // The check of the file names it; here it can only be left out.
            }
        }
        return ids;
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
                    if (step.getType() == QuestObjective.Type.ESCORT_NPC) step.setRequiredCount(1);
                    else step.setDestination("");
                    if (!step.getType().hasEnemies()) step.setEnemies(List.of());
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
            case VISIT_LOCATION -> place(row, step::getTarget, this::choose).label(FormText.of(name));
            case ESCORT_NPC -> {
                pick(row, Source.NPC, step::getTarget, this::choose).required().label(FormText.of(name))
                        .hint(FormText.of("step.escort.hint"));
                place(id + ".destination", step::getDestination, step::setDestination)
                        .label(FormText.of("step.destination"));
            }
            case DEFEND -> pick(row, Source.NPC, step::getTarget, this::choose).required().label(FormText.of(name))
                    .hint(FormText.of("step.defend.hint")).accepts(QuestTargets::isSpot)
                    .side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> aimed(row, aim.place(), this::choose));
            case COLLECT_ITEM -> pick(row, Source.ITEM, this::chosen, this::choose).required().itemData()
                    .maxLength(ItemKind.MAX_LENGTH).label(FormText.of(name)).hint(FormText.of("step.tag.hint"))
                    .accepts(typed -> typed.startsWith("#") && QuestTargets.isThing(typed));
            case CRAFT_ITEM, FISH_ITEM, UPGRADE_ITEM -> any(row, Source.ITEM).label(FormText.of(name))
                    .whenEmpty(FormText.of("step.any_item"));
            case USE_BLOCK -> any(row, Source.ANY_BLOCK).label(FormText.of(name)).whenEmpty(FormText.of("step.any_block"))
                    .accepts(QuestTargets::isBlock).hint(FormText.of("step.block.hint"))
                    .side(FormText.of("step.this_block"), FormText.of("step.this_block.hint"), () -> aimed(row, aim.block(), this::choose));
            case FINISH_DUNGEON -> any(row, Source.DUNGEON).label(FormText.of(name)).whenEmpty(FormText.of("step.any_dungeon"))
                    .hint(FormText.of("step.dungeon.hint")).accepts(typed -> DungeonAim.parse(typed).isPresent());
            case CUSTOM -> OutsideMod.kind(step.getCustomType()).ifPresentOrElse(
                    kind -> outsideTarget(row, kind, step::getTarget, this::choose),
                    () -> text(row, 128, step::getTarget, this::choose).required()
                            .label(FormText.of(name)).hint(FormText.of("step.target.custom.hint")));
        }
    }

    private FormField place(String row, Supplier<String> read, Consumer<String> write) {
        return pick(row, Source.PLACE, read, write).required().hint(FormText.of("step.place.hint"))
                .accepts(typed -> QuestTargets.parsePlace(typed).isPresent())
                .side(FormText.of("world.here"), FormText.of("world.here.hint"), () -> aimed(row, aim.place(), write));
    }

    private boolean canBeAny() {
        return step.getType() == QuestObjective.Type.CRAFT_ITEM || step.getType() == QuestObjective.Type.FISH_ITEM
                || step.getType() == QuestObjective.Type.USE_BLOCK || step.getType() == QuestObjective.Type.UPGRADE_ITEM
                || step.getType() == QuestObjective.Type.FINISH_DUNGEON;
    }

    /** Left empty, everything counts. */
    private FormField any(String row, Source source) {
        return pick(row, source, () -> QuestTargets.ANY.equals(step.getTarget()) ? "" : step.getTarget(),
                value -> choose(value.isBlank() ? QuestTargets.ANY : value))
                .hint(FormText.of("step.tag.hint"))
                .accepts(typed -> typed.startsWith("#") && QuestTargets.isThing(typed));
    }

    private void aimed(String row, String at, Consumer<String> write) {
        if (at.isEmpty()) return;
        write.accept(at);
        form.forget(row);
    }
}

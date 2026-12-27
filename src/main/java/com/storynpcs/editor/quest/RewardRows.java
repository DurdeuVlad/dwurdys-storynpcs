package com.storynpcs.editor.quest;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.editor.form.FormField;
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

/** The rows of one reward. */
public final class RewardRows extends RowBuilder {

    /** What an EXPERIENCE reward has as its target, which nobody reads. */
    private static final String EXPERIENCE = "xp";

    private final FormInput form;
    private final String id;
    private final QuestReward reward;
    private final Map<String, String> targets;

    /** @param targets see {@link StepRows} */
    public RewardRows(FormInput form, String id, QuestReward reward, Map<String, String> targets) {
        super(form);
        this.form = form;
        this.id = id;
        this.reward = reward;
        this.targets = targets;
    }

    public List<FormField> build() {
        List<FormField.Option> types = Arrays.stream(QuestReward.Type.values())
                .filter(type -> type != QuestReward.Type.CUSTOM).map(type -> option("reward", type)).toList();
        withOutside(add(id + ".type", Kind.CHOICE).options(types).listed(), OutsideKind.Use.REWARD, reward.getCustomType())
                .bind(this::typeNow, this::setType).label(FormText.of("reward.type"));
        target();
        OutsideKind outside = OutsideMod.kind(reward.getCustomType())
                .filter(kind -> reward.getType() == QuestReward.Type.CUSTOM).orElse(null);
        boolean isCounted = reward.getType() != QuestReward.Type.COMMAND && reward.getType() != QuestReward.Type.TITLE;
        if (isCounted && (outside == null || outside.hasAmount())) {
            boolean canTake = reward.getType() == QuestReward.Type.FACTION_POINTS;
            whole(id + ".amount", canTake ? -100_000 : 1, 100_000, reward::getAmount, reward::setAmount)
                    .label(outside == null ? FormText.of("reward.amount") : FormText.of(outside.formText() + ".value"));
        }
        whole(id + ".chance", 1, QuestReward.ALWAYS, reward::getChance, reward::setChance).unit("percent")
                .label(FormText.of("reward.chance")).hint(FormText.of("reward.chance.hint"));
        toggle(id + ".pick", reward::isPick, reward::setPick).label(FormText.of("reward.pick"))
                .hint(FormText.of("reward.pick.hint"));
        boolean silent = reward.getType() == QuestReward.Type.COMMAND;
        advanced = !silent && reward.getDescription().isBlank();
        text(id + ".wording", StepRows.MAX_WORDING, reward::getDescription, reward::setDescription)
                .label(FormText.of("reward.wording"))
                .hint(FormText.of(silent ? "reward.wording.command.hint" : "reward.wording.hint"))
                .whenEmpty(FormText.of(silent ? "reward.wording.command.empty" : "step.wording.empty"));
        return rows();
    }

    private String typeNow() {
        return reward.getType() == QuestReward.Type.CUSTOM ? reward.getCustomType() : reward.getType().name();
    }

    private void setType(String value) {
        if (value.equals(typeNow())) return;
        targets.put(typeNow(), chosen());
        boolean outside = OutsideMod.kind(value).isPresent();
        reward.setType(outside ? QuestReward.Type.CUSTOM : QuestReward.Type.valueOf(value));
        reward.setCustomType(outside ? value : "");
        choose(reward.getType() == QuestReward.Type.EXPERIENCE ? EXPERIENCE : targets.getOrDefault(value, ""));
        if (reward.getAmount() < 1 || reward.getType() == QuestReward.Type.TITLE) reward.setAmount(1);
        form.forget(id + ".target");
        form.forget(id + ".amount");
    }

    private String chosen() { return (reward.getTarget() == null ? "" : reward.getTarget()) + reward.getItemData(); }

    private void choose(String value) {
        // A command can hold item data of its own.
        int data = reward.getType() == QuestReward.Type.ITEM ? value.indexOf('{') : -1;
        reward.setTarget((data < 0 ? value : value.substring(0, data)).trim());
        reward.setItemData(data < 0 ? "" : value.substring(data));
    }

    private void target() {
        String row = id + ".target";
        switch (reward.getType()) {
            case ITEM -> pick(row, Source.ITEM, this::chosen, this::choose).required().itemData()
                    .maxLength(ItemKind.MAX_LENGTH).label(FormText.of("reward.item"));
            case FACTION_POINTS -> pick(row, Source.FACTION, reward::getTarget, this::choose).required()
                    .label(FormText.of("reward.faction"));
            case TITLE -> pick(row, Source.TITLE, reward::getTarget, this::choose).required()
                    .label(FormText.of("reward.title"));
            case COMMAND -> text(row, 1024, reward::getTarget, this::choose).required()
                    .label(FormText.of("reward.command")).hint(FormText.of("reward.command.hint"));
            case EXPERIENCE -> { }
            case CUSTOM -> OutsideMod.kind(reward.getCustomType()).ifPresentOrElse(
                    kind -> outsideTarget(row, kind, reward::getTarget, this::choose),
                    () -> note("outside.unknown", reward.getCustomType()));
        }
    }
}

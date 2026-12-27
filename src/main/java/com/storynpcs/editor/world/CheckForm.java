package com.storynpcs.editor.world;

import com.storynpcs.domain.check.CheckBonus;
import com.storynpcs.domain.check.Dice;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dungeon.DungeonAim;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Option;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;

import java.util.ArrayList;
import java.util.List;

/** What players can be good at in a conversation, and what makes them good at it. */
public final class CheckForm extends LinesForm<SkillCheck> {

    private static final String ID = "world.check.";
    /** A bonus that does not grow with anything. */
    private static final String FIXED = "FIXED";
    private static final String SERVER = "SERVER";

    public CheckForm(String json, EditorCatalog catalog) { super(SkillCheck.class, json, new SkillCheck(), catalog); }

    @Override
    public String title() { return definition.getName(); }

    /** A closed bonus can't point at its own rows. */
    @Override
    protected FormText missing() {
        for (int i = 0; i < definition.getBonuses().size(); i++) {
            CheckBonus bonus = definition.getBonuses().get(i);
            if (!isOpen(bonus) && needsTarget(bonus) && bonus.getTarget().isBlank()) return FormText.of(ID + "error.target", i + 1);
        }
        return null;
    }

    private static boolean needsTarget(CheckBonus bonus) {
        return bonus.getFrom() != null && bonus.getFrom() != DialogueCondition.Type.LEVEL
                && bonus.getFrom() != DialogueCondition.Type.PLAYER_LEVEL;
    }

    @Override
    protected List<FormField> rows() { return new CheckRows().build(); }

    private final class CheckRows extends LineRows {

        List<FormField> build() {
            text(ID + "name", SkillCheck.MAX_NAME, definition::getName, value -> definition.setName(value.trim())).required();
            color(ID + "color", definition::getColor, definition::setColor);
            hinted(text(ID + "about", SkillCheck.MAX_ABOUT, definition::getAbout, definition::setAbout));
            dice();

            hinted(header(ID + "header.bonuses"));
            List<CheckBonus> bonuses = definition.getBonuses();
            if (bonuses.isEmpty()) note(ID + "no_bonuses");
            for (int i = 0; i < bonuses.size(); i++) {
                int at = i;
                CheckBonus bonus = bonuses.get(i);
                entry(ID + "bonus." + i, bonus, line(bonus), () -> {
                    definition.setBonuses(without(bonuses, at));
                    forget(ID + "bonus.");
                });
                if (isOpen(bonus)) bonus(ID + "bonus." + i, bonus);
            }
            if (bonuses.size() < SkillCheck.MAX_BONUSES) {
                hinted(add(ID + "bonus.add", Kind.ACTION)).run(() -> {
                    CheckBonus added = new CheckBonus();
                    added.setFrom(DialogueCondition.Type.LEVEL);
                    added.setPer(10);
                    definition.setBonuses(with(bonuses, added));
                    openOnly(added);
                });
            }
            return rows();
        }

        private void dice() {
            List<Option> options = new ArrayList<>(List.of(new Option(SERVER, FormText.of(ID + "dice.server"))));
            List<String> dice = new ArrayList<>(List.of("1d20", "2d6", "3d6", "1d100"));
            // Anything else is typed in the file or with a command, and stays.
            if (!definition.getDice().isEmpty() && !dice.contains(definition.getDice()) && !definition.getDice().equals(Dice.NONE_WORD)) {
                dice.add(definition.getDice());
            }
            dice.forEach(one -> options.add(new Option(one, FormText.literal(one))));
            options.add(new Option(Dice.NONE_WORD, FormText.of(ID + "dice.none")));
            hinted(add(ID + "dice", Kind.CHOICE)).options(options)
                    .bind(() -> definition.getDice().isEmpty() ? SERVER : definition.getDice(),
                            value -> definition.setDice(value.equals(SERVER) ? "" : value));
        }

        /** Such as "+1 for every 10 Scholarship". */
        private FormText line(CheckBonus bonus) {
            String amount = (bonus.getAmount() < 0 ? "" : "+") + bonus.getAmount();
            Object from = !bonus.getName().isBlank() ? bonus.getName() : bonus.getFrom() == null ? FormText.of(ID + "fixed") : source(bonus);
            return bonus.getFrom() == null || bonus.getPer() == 1 ? FormText.of(ID + "line", amount, from)
                    : FormText.of(ID + "line.per", amount, bonus.getPer(), from);
        }

        private Object source(CheckBonus bonus) {
            String target = bonus.getTarget();
            if (bonus.getFrom() == DialogueCondition.Type.CUSTOM) {
                return target.isBlank() ? "?" : catalog().outsideName(bonus.getCustomType(), target).orElse(readable(target));
            }
            FormText kind = FormText.of("option.condition." + lower(bonus.getFrom()));
            Source list = switch (bonus.getFrom()) {
                case FACTION_POINTS -> Source.FACTION;
                case NPC_DEFEATS, BOSS_DROPS -> Source.NPC;
                case DUNGEON -> Source.DUNGEON;
                default -> null;
            };
            return list == null || target.isBlank() || target.equals(DungeonAim.ANY) ? kind
                    : FormText.of(ID + "line.of", kind, FormText.literal(known(list, target)));
        }

        private void bonus(String id, CheckBonus bonus) {
            from(id, bonus);
            named(whole(id + ".amount", -CheckBonus.MAX_AMOUNT, CheckBonus.MAX_AMOUNT, bonus::getAmount, bonus::setAmount), ID + "bonus.amount");
            if (bonus.getFrom() != null) {
                named(whole(id + ".per", 1, CheckBonus.MAX_PER, bonus::getPer, bonus::setPer), ID + "bonus.per");
                named(whole(id + ".most", 0, CheckBonus.MAX_AMOUNT, bonus::getMost, bonus::setMost), ID + "bonus.most");
            }
            named(text(id + ".name", CheckBonus.MAX_NAME, bonus::getName, value -> bonus.setName(value.trim())), ID + "bonus.name")
                    .whenEmpty(FormText.of(ID + "bonus.name.empty"));
            named(add(id + ".if", Kind.NOTE), ID + "bonus.if");
            conditions(id + ".condition", bonus.getConditions(), CheckBonus.MAX_CONDITIONS, bonus::setConditions);
        }

        /** What it grows with: nothing, a number of StoryNPCs, or one of another mod. */
        private void from(String id, CheckBonus bonus) {
            List<Option> options = new ArrayList<>(List.of(new Option(FIXED, FormText.of(ID + "from.fixed"))));
            CheckBonus.NUMBERS.stream().filter(type -> type != DialogueCondition.Type.CUSTOM)
                    .forEach(type -> options.add(option("condition", type)));
            FormField row = withOutside(named(add(id + ".from", Kind.CHOICE), ID + "bonus.from").options(options).listed(),
                    OutsideKind.Use.CONDITION, bonus.getCustomType());
            row.options(row.options().stream().filter(one -> one.value().equals(bonus.getCustomType())
                    || OutsideMod.kind(one.value()).map(kind -> kind.measure() == OutsideKind.Measure.NUMBER).orElse(true)).toList());
            row.bind(() -> bonus.getFrom() == null ? FIXED : bonus.getFrom() == DialogueCondition.Type.CUSTOM
                    ? bonus.getCustomType() : bonus.getFrom().name(), value -> {
                OutsideKind kind = OutsideMod.kind(value).orElse(null);
                bonus.setFrom(value.equals(FIXED) ? null : kind != null ? DialogueCondition.Type.CUSTOM : DialogueCondition.Type.valueOf(value));
                bonus.setCustomType(kind == null ? "" : kind.id());
                bonus.setTarget(bonus.getFrom() == DialogueCondition.Type.DUNGEON ? DungeonAim.ANY
                        : bonus.getFrom() == DialogueCondition.Type.GEAR_LEVEL ? QuestTargets.ANY : "");
                forget(id + ".target");
            });
            if (bonus.getFrom() == null) return;
            String target = id + ".target";
            switch (bonus.getFrom()) {
                case FACTION_POINTS -> pick(target, Source.FACTION, bonus::getTarget, bonus::setTarget).required().label(FormText.of("seen.faction"));
                case NPC_DEFEATS, BOSS_DROPS -> pick(target, Source.NPC, bonus::getTarget, bonus::setTarget).required().label(FormText.of("seen.npc"));
                case DUNGEON -> pick(target, Source.DUNGEON, () -> bonus.getTarget().equals(DungeonAim.ANY) ? "" : bonus.getTarget(),
                        value -> bonus.setTarget(value.isBlank() ? DungeonAim.ANY : value)).label(FormText.of("seen.dungeon"))
                        .whenEmpty(FormText.of("step.any_dungeon")).accepts(typed -> DungeonAim.parse(typed).isPresent());
                case GEAR_LEVEL -> pick(target, Source.ITEM, () -> bonus.getTarget().equals(QuestTargets.ANY) ? "" : bonus.getTarget(),
                        value -> bonus.setTarget(value.isBlank() ? QuestTargets.ANY : value)).label(FormText.of("seen.item"))
                        .hint(FormText.of("step.tag.hint")).whenEmpty(FormText.of("step.any_item"))
                        .accepts(typed -> typed.startsWith("#") && QuestTargets.isThing(typed));
                case SCOREBOARD -> text(target, 128, bonus::getTarget, bonus::setTarget).required().label(FormText.of("seen.objective"));
                case CUSTOM -> OutsideMod.kind(bonus.getCustomType()).ifPresent(kind ->
                        outsideTarget(target, kind, bonus::getTarget, bonus::setTarget));
                default -> { }
            }
        }
    }
}

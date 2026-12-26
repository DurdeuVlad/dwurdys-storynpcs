package com.storynpcs.lite.editor;

import com.storynpcs.domain.rule.BehaviorRule;
import com.storynpcs.editor.NpcRulesScreenModel;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormInput;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.lite.window.Window;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** How an NPC reacts: a list of rules, and a form for a new one. */
final class RulesEditor {
    private static final String TEXT = "gui.storynpcs.npc_rules.";
    private static final String LITE = "gui.storynpcs.lite.rule.";

    private final NpcEditor npc;
    private final Desk desk;
    private final NpcRulesScreenModel model;
    private int removing = -1;

    RulesEditor(NpcEditor npc) {
        this.npc = npc;
        desk = npc.desk;
        model = new NpcRulesScreenModel(npc.session().npc());
    }

    void show() {
        Window window = new Window(desk.player,
                Component.translatableEscape(TEXT + "rules", npc.session().npc().getDisplay().getName()));
        npc.sayStatus(window);
        List<BehaviorRule> rules = model.getRules();
        window.say(Component.translatable(rules.isEmpty() ? TEXT + "no_behavior_rules_add_one_below" : LITE + "click_to_remove"));
        window.button(Component.translatable(TEXT + "add_rule").withStyle(ChatFormatting.GREEN), () -> new NewRule().show());
        for (int i = 0; i < rules.size(); i++) {
            int index = i;
            Component label = Component.literal(FormWindow.shortened(model.describe(rules.get(i))));
            window.button(removing == i ? Component.translatable(FormWindow.KEY + "remove").append(": ").append(label)
                    .withStyle(ChatFormatting.RED) : label, Component.literal(model.describe(rules.get(i))), answer -> remove(index));
        }
        window.exit(Component.translatable(TEXT + "back"), npc::again).open();
    }

    private void remove(int index) {
        if (removing == index) {
            model.removeRule(index);
            removing = -1;
            npc.trySave();
        } else {
            removing = index;
        }
        show();
    }

    private final class NewRule extends FormWindow {
        private final Fields.Input input = new Fields.Input();
        private boolean done;

        NewRule() {
            super(RulesEditor.this.desk);
            model.beginAdd();
        }

        @Override Component title() { return Component.translatable(TEXT + "add_rule"); }
        @Override FormInput input() { return input; }
        @Override EditorCatalog catalog() { return npc.catalog(); }
        @Override boolean isDirty() { return false; }
        @Override boolean isDone() { return done; }
        @Override Component saveLabel() { return Component.translatable(TEXT + "add_save"); }
        @Override Component closeLabel() { return Component.translatable(TEXT + "cancel"); }

        @Override void closed() {
            model.cancelAdd();
            RulesEditor.this.show();
        }

        @Override List<FormField> rows(boolean all) {
            Fields rows = new Fields(LITE);
            cycle(rows, "trigger", NpcRulesScreenModel.TRIGGERS, model::getTriggerIdx, model::cycleTrigger);
            cycle(rows, "condition", NpcRulesScreenModel.CONDITIONS, model::getCondIdx, model::cycleCondition);
            if (model.condNeedsFaction()) {
                rows.pick("condition_faction", Source.FACTION, model::getCondFaction, model::setCondFaction).required();
            }
            if (model.condNeedsStanding()) {
                cycle(rows, "standing", NpcRulesScreenModel.STANDINGS, model::getStandingIdx, model::cycleStanding);
            }
            if (model.condNeedsThreshold()) {
                cycle(rows, "compare", NpcRulesScreenModel.OPERATORS, model::getCondOpIdx, model::cycleCondOp);
                rows.text("threshold", 16, model::getCondThreshold, model::setCondThreshold)
                        .hint(Fields.key(LITE + "threshold.hint"));
            }
            cycle(rows, "action", NpcRulesScreenModel.ACTIONS, model::getActionIdx, model::cycleAction);
            if (model.actNeedsText()) rows.text("text", 256, model::getActText, model::setActText).required();
            if (model.actNeedsAmount()) rows.text("amount", 16, model::getActAmount, model::setActAmount);
            if (model.actNeedsRadiusMessage()) {
                rows.text("radius", 16, model::getActRadius, model::setActRadius);
                rows.text("message", 256, model::getActMessage, model::setActMessage).required();
            }
            if (model.actNeedsFractionDialogue()) {
                rows.text("fraction", 16, model::getActFraction, model::setActFraction).hint(Fields.key(LITE + "fraction.hint"));
                rows.text("yield", 256, model::getActDialogue, model::setActDialogue);
            }
            if (model.actNeedsStance()) {
                cycle(rows, "stance", NpcRulesScreenModel.STANCES, model::getStanceIdx, model::cycleStance);
            }
            if (model.actNeedsFactionDelta()) {
                rows.pick("faction", Source.FACTION, model::getActFaction, model::setActFaction).required();
                rows.text("delta", 16, model::getActDelta, model::setActDelta).required();
            }
            return rows.rows();
        }

        /** The model only steps through its lists, so a choice becomes the steps to it. */
        private void cycle(Fields rows, String name, String[] values, IntSupplier now, IntConsumer step) {
            List<String> all = Arrays.asList(values);
            FormField row = rows.choice(name, all, value -> Fields.key(LITE + "is." + value), () -> values[now.getAsInt()],
                    value -> step.accept(all.indexOf(value) - now.getAsInt()));
            // What is asked for next hangs on it, so it is a button, which shows that at once.
            if (name.equals("trigger") || name.equals("condition") || name.equals("action")) row.listed();
        }

        @Override void save() {
            if (!input.isClean(rows(true))) {
                say(Component.translatable(TEXT + "fix_the_highlighted_field_s"), ChatFormatting.RED);
                return;
            }
            String problem = model.commitAdd();
            if (problem != null) {
                say(Component.literal(problem), ChatFormatting.RED);
                return;
            }
            done = true;
            npc.trySave();
            RulesEditor.this.show();
        }
    }
}

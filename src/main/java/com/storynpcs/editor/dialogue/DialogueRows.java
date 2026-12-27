package com.storynpcs.editor.dialogue;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.check.Dice;
import com.storynpcs.domain.check.DialogueCheck;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.role.NpcRoleKind;
import com.storynpcs.editor.VisualEdge;
import com.storynpcs.editor.VisualNode;
import com.storynpcs.editor.dialogue.DialogueForm.Page;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Action;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Option;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Builds the rows of {@link DialogueForm}, page by page. */
final class DialogueRows extends RowBuilder {

    static final int MAX_LINE = 2000;
    private static final int MAX_ANSWER = 400;
    /** A player's screen has room for about this many; more would be cut off. */
    static final int MAX_ANSWERS = 9;
    private static final int MAX_EXTRAS = 16;
    private static final String TRANSLATION_KEY = "[a-z0-9_.-]+:[a-z0-9_./-]+";

    private final DialogueForm form;

    DialogueRows(DialogueForm form) {
        super(form);
        this.form = form;
    }

    List<FormField> build(Page page) {
        if (page.answer() != null) answerPage(page);
        else if (page.line() != null) linePage(page.line());
        else settings();
        return rows();
    }

    // ---- a line ----

    private void linePage(VisualNode line) {
        String id = form.lineId(line);
        FormField says = header("dialog.header.says");
        if (!line.getSpeaker().isBlank()) says.label(FormText.of("dialog.header.speaker_says", line.getSpeaker()));
        add(id + ".text", Kind.PARAGRAPH).label(FormText.of("dialog.text")).hint(FormText.of("dialog.text.hint")).required()
                .bind(line::getText, value -> {
                    if (value.length() > MAX_LINE) throw new FormException(FormText.of("dialog.error.too_long", MAX_LINE));
                    line.setText(value);
                });

        List<VisualEdge> answers = form.layout().edgesFrom(line.getId());
        header("dialog.header.answers");
        if (answers.isEmpty()) note("dialog.no_answers");
        for (int i = 0; i < answers.size(); i++) {
            VisualEdge answer = answers.get(i);
            answerText(answer, FormText.of("dialog.answer", i + 1)).remove(() -> form.removeAnswer(answer));
            next(answer).side(FormText.of("dialog.more"), FormText.of("dialog.more.hint"),
                    () -> form.open(new Page(line, answer)));
            FormText extras = extras(answer);
            if (extras != null) add(form.answerId(answer) + ".extras", Kind.NOTE).label(extras);
        }
        if (answers.size() < MAX_ANSWERS) add("dialog.add_answer", Kind.ACTION).run(() -> form.addAnswer(line));

        advanced = line.getActions().isEmpty();
        header("dialog.header.line_actions");
        actions(id, line.getActions(), true);

        advanced = true;
        header("dialog.header.line");
        text(id + ".speaker", 60, line::getSpeaker, value -> line.setSpeaker(value.trim()))
                .label(FormText.of("dialog.speaker")).hint(FormText.of("dialog.speaker.hint"));
        pick(id + ".sound", Source.SOUND, line::getSound, line::setSound).label(FormText.of("dialog.sound"));
        translation(id + ".key", line::getTextKey, line::setTextKey);
        text(id + ".name", 64, line::getId, value -> rename(line, value.trim())).required()
                .label(FormText.of("dialog.name")).hint(FormText.of("dialog.name.hint"));
        if (!line.isEntryNode()) {
            hinted(add("dialog.make_first", Kind.ACTION)).run(() -> form.layout().setEntryNodeId(line.getId()));
            advanced = false;
            add("dialog.delete_line", Kind.ACTION).run(() -> form.removeLine(line));
        }
    }

    private void rename(VisualNode line, String name) {
        if (name.isEmpty()) throw new FormException(FormText.of("error.required"));
        VisualNode other = form.layout().getNodes().get(name);
        if (other != null && other != line) throw new FormException(FormText.of("dialog.error.name_taken"));
        form.model().renameLine(line, name);
    }

    private FormField answerText(VisualEdge answer, FormText label) {
        return text(form.answerId(answer) + ".text", MAX_ANSWER, answer::getText, answer::setText)
                .label(label).required();
    }

    /** Where an answer leads, with a button that goes there or writes it. */
    private FormField next(VisualEdge answer) {
        List<Option> options = new ArrayList<>();
        options.add(new Option(DialogueForm.NEW, FormText.of("dialog.then.new")));
        options.add(new Option(DialogueForm.END, FormText.of("dialog.then.end")));
        options.add(new Option(DialogueForm.OTHER, FormText.of("dialog.then.other")));
        options.addAll(lines());
        FormField then = add(form.answerId(answer) + ".next", Kind.CHOICE).label(FormText.of("dialog.then"))
                .options(options).listed().required().bind(() -> form.next(answer), value -> form.setNext(answer, value));
        String next = form.next(answer);
        if (next.startsWith(DialogueForm.LINE)) {
            then.side(FormText.literal("→"), FormText.of("dialog.go"), () -> form.openLine(answer.getTargetNodeId()));
        } else {
            then.side(FormText.literal("+"), FormText.of("dialog.write_next"),
                    () -> form.setNext(answer, DialogueForm.NEW));
        }
        DialogueAction opened = answer.opened();
        if (opened != null) {
            pick(form.answerId(answer) + ".other", Source.DIALOGUE, opened::getTarget, opened::setTarget).required()
                    .label(FormText.of("dialog.other")).hint(FormText.of("dialog.other.hint"));
        }
        return then;
    }

    /** Every line of the conversation, to choose from. */
    private List<Option> lines() {
        return form.outline(null).stream().map(row -> new Option(DialogueForm.LINE + row.lineId(),
                row.text().isEmpty() ? FormText.of("dialog.empty") : FormText.literal(row.text()))).toList();
    }

    // ---- an answer ----

    private void answerPage(Page page) {
        VisualEdge answer = page.answer();
        String id = form.answerId(answer);
        add("dialog.back", Kind.ACTION).run(() -> form.open(new Page(page.line(), null)));
        answerText(answer, FormText.of("dialog.answer_text"));
        next(answer);
        toggle(id + ".once", answer::isOnceOnly, answer::setOnceOnly)
                .label(FormText.of("dialog.once")).hint(FormText.of("dialog.once.hint"));

        header("dialog.header.check").hint(FormText.of("dialog.header.check.hint"));
        check(id + ".check", answer);

        header(answer.getCheck() == null ? "dialog.header.actions" : "dialog.header.actions_passed");
        actions(id, answer.getActions(), false);

        header("dialog.header.conditions");
        conditions(id + ".if", answer.getConditions(), MAX_EXTRAS, answer::setConditions);

        advanced = true;
        header("dialog.header.answer");
        translation(id + ".key", answer::getTextKey, answer::setTextKey);
        advanced = false;
        if (form.layout().edgesFrom(answer.getSourceNodeId()).indexOf(answer) > 0) {
            add("dialog.move_up", Kind.ACTION).run(() -> form.moveUp(answer));
        }
        add("dialog.delete_answer", Kind.ACTION).run(() -> form.removeAnswer(answer));
    }

    /** What the player has to be good at, and what happens to those who are not. */
    private void check(String id, VisualEdge answer) {
        DialogueCheck check = answer.getCheck();
        pick(id, Source.CHECK, () -> check == null ? "" : text(check.getId()), value -> {
            form.setCheck(answer, id(value));
            form.forget(id + ".");
        }).label(FormText.of("dialog.check")).hint(FormText.of("dialog.check.hint")).whenEmpty(FormText.of("dialog.check.none"));
        if (check == null) return;
        whole(id + ".difficulty", 1, DialogueCheck.MAX_DIFFICULTY, check::getDifficulty, check::setDifficulty)
                .label(FormText.of("dialog.check.difficulty")).hint(FormText.of("dialog.check.difficulty.hint"));
        Dice dice = check.getId() == null ? ServerSettings.checkDice() : form.catalog().labelOf(Source.CHECK, check.getId().toString())
                .flatMap(SkillCheck::diceIn).orElseGet(ServerSettings::checkDice);
        if (!dice.isNone()) {
            boolean extremes = ServerSettings.CHECKS_EXTREMES_DECIDE.get();
            note("dialog.check.odds", dice.toString(), dice.percent(0, check.getDifficulty(), extremes),
                    dice.percent(5, check.getDifficulty(), extremes));
        }
        List<Option> next = new ArrayList<>(List.of(new Option(DialogueForm.NEW, FormText.of("dialog.then.new"))));
        next.addAll(lines());
        FormField fail = add(id + ".fail", Kind.CHOICE).label(FormText.of("dialog.check.fail")).hint(FormText.of("dialog.check.fail.hint"))
                .options(next).listed().required().bind(() -> form.fail(answer), value -> form.setFail(answer, value));
        if (form.fail(answer).isEmpty()) {
            fail.side(FormText.literal("+"), FormText.of("dialog.write_next"), () -> form.setFail(answer, DialogueForm.NEW));
        } else {
            fail.side(FormText.literal("→"), FormText.of("dialog.go"), () -> form.openLine(answer.failNodeId()));
        }
        choice(id + ".after_fail", "check_after_fail", DialogueCheck.AfterFail.values(), check::getAfterFail, check::setAfterFail)
                .label(FormText.of("dialog.check.after_fail")).hint(FormText.of("dialog.check.after_fail.hint"));
        if (check.getAfterFail() == DialogueCheck.AfterFail.WAIT) {
            add(id + ".wait", Kind.NUMBER).label(FormText.of("dialog.check.wait")).hint(FormText.of("dialog.check.wait.hint")).unit("minutes")
                    .whenEmpty(FormText.of("dialog.check.wait.empty")).bind(
                    () -> check.getWaitMinutes() == null ? "" : String.valueOf(check.getWaitMinutes()),
                    value -> check.setWaitMinutes(value.isBlank() ? null
                            : number(value, 0, DialogueCheck.MAX_WAIT_MINUTES, true).intValue()));
        }
        choice(id + ".after_pass", "check_after_pass", DialogueCheck.AfterPass.values(), check::getAfterPass, check::setAfterPass)
                .label(FormText.of("dialog.check.after_pass")).hint(FormText.of("dialog.check.after_pass.hint"));
    }

    /** One row per action and one to add another; {@code onLine} leaves out what only an answer can do. */
    private void actions(String id, List<DialogueAction> actions, boolean onLine) {
        int shown = 0;
        for (DialogueAction action : List.copyOf(actions)) {
            if (!DialogueForm.leaves(action)) action(id + ".do." + shown++, actions, action, onLine);
        }
        if (shown < MAX_EXTRAS) {
            add("dialog.add_action", Kind.ACTION).run(() -> {
                // Leaving stays last, see DialogueForm.leave.
                int at = 0;
                while (at < actions.size() && !DialogueForm.leaves(actions.get(at))) at++;
                actions.add(at, fresh(DialogueAction.Type.START_QUEST));
            });
        }
    }

    /** An action as it starts out: complete except for what only the author can choose. */
    private static DialogueAction fresh(DialogueAction.Type type) {
        return new DialogueAction(type, "", switch (type) {
            case GIVE_ITEM -> "1";
            case ADJUST_FACTION -> "10";
            case CUSTOM -> "1";
            default -> "";
        });
    }

    private void action(String id, List<DialogueAction> actions, DialogueAction action, boolean onLine) {
        List<DialogueAction.Type> types = Arrays.stream(DialogueAction.Type.values())
                .filter(type -> type != DialogueAction.Type.CUSTOM)
                .filter(type -> type.worksOnLine() || !onLine
                        && (type == DialogueAction.Type.OPEN_ROLE || type == DialogueAction.Type.OPEN_BOARD
                        || type == DialogueAction.Type.OPEN_DUNGEON)).toList();
        withOutside(choice(id + ".type", "dialog_action", types.toArray(DialogueAction.Type[]::new),
                action::getType, type -> { }), OutsideKind.Use.REWARD, action.getCustomType()).bind(
                () -> action.getType() == DialogueAction.Type.CUSTOM ? action.getCustomType()
                        : action.getType().name(), value -> {
            OutsideKind outside = OutsideMod.kind(value).orElse(null);
            DialogueAction.Type type = outside != null ? DialogueAction.Type.CUSTOM : DialogueAction.Type.valueOf(value);
            DialogueAction changed = fresh(type);
            if (outside != null) changed.setCustomType(outside.id());
            // Another step of the same quest is the likely reason to change this.
            if (questStep(type) && questStep(action.getType())) changed.setTarget(action.getTarget());
            actions.set(actions.indexOf(action), changed);
            form.forget(id + ".");
        }).label(FormText.of("dialog.does")).remove(() -> {
            actions.remove(action);
            form.forget(id.substring(0, id.lastIndexOf('.') + 1));
        });
        Supplier<String> target = action::getTarget;
        Consumer<String> setTarget = action::setTarget;
        switch (action.getType()) {
            case START_QUEST, COMPLETE_QUEST ->
                    pick(id + ".target", Source.QUEST, target, setTarget).required().label(FormText.of("seen.quest"));
            case ADVANCE_QUEST -> {
                pick(id + ".target", Source.QUEST, target, setTarget).required().label(FormText.of("seen.quest"));
                text(id + ".value", 64, action::getValue, value -> action.setValue(value.trim()))
                        .label(FormText.of("dialog.objective")).hint(FormText.of("dialog.objective.hint"));
            }
            case ADJUST_FACTION -> {
                pick(id + ".target", Source.FACTION, target, setTarget).required().label(FormText.of("seen.faction"));
                amount(id + ".value", -1_000_000, 1_000_000, "0", action::getValue, action::setValue)
                        .label(FormText.of("seen.points")).hint(FormText.of("dialog.points.hint"));
            }
            case GIVE_ITEM -> {
                pick(id + ".target", Source.ITEM, target, setTarget).required().label(FormText.of("seen.item"));
                amount(id + ".value", 1, ItemKind.isCoins(action.getTarget()) ? ItemKind.MOST_COINS : 6400, "1", action::getValue, action::setValue)
                        .label(FormText.of("seen.amount"));
            }
            case EXECUTE_COMMAND -> text(id + ".target", 512, target, setTarget).required()
                    .label(FormText.of("dialog.command")).hint(FormText.of("dialog.command.hint"));
            case PLAY_ANIMATION -> pick(id + ".target", Source.ANIMATION, target, setTarget).required()
                    .label(FormText.of("seen.animation")).hint(FormText.of("dialog.animation.hint"));
            case GIVE_TITLE -> pick(id + ".target", Source.TITLE, target, setTarget).required()
                    .label(FormText.of("seen.title"));
            case SHOW_LOOK -> {
                pick(id + ".target", Source.SITE, target, setTarget).required().label(FormText.of("seen.site"));
                text(id + ".value", 32, action::getValue, value -> action.setValue(value.trim())).required()
                        .label(FormText.of("seen.look")).hint(FormText.of("dialog.look.hint"));
            }
            case OPEN_BOARD -> pick(id + ".target", Source.BOARD, target, setTarget).required()
                    .label(FormText.of("seen.board"));
            case OPEN_DUNGEON -> pick(id + ".target", Source.DUNGEON, () -> target.get().equals("random") ? "" : target.get(),
                    value -> setTarget.accept(value.isBlank() ? "random" : value))
                    .label(FormText.of("seen.dungeon")).whenEmpty(FormText.of("dialog.random_dungeon"));
            case OPEN_ROLE -> add(id + ".target", Kind.CHOICE).label(FormText.of("dialog.service"))
                    .options(Arrays.stream(NpcRoleKind.values()).map(DialogueRows::service).toList())
                    .bind(() -> NpcRoleKind.parse(target.get()).orElse(NpcRoleKind.AUTO).name(),
                            value -> setTarget.accept(value.equals(NpcRoleKind.AUTO.name())
                                    ? "" : value.toLowerCase(Locale.ROOT)));
            case CUSTOM -> OutsideMod.kind(action.getCustomType()).ifPresent(kind -> {
                outsideTarget(id + ".target", kind, target, setTarget);
                if (kind.hasAmount()) amount(id + ".value", 1, 1_000_000, "1", action::getValue, action::setValue)
                        .label(FormText.of(kind.formText() + ".value"));
            });
            case OPEN_DIALOGUE, CLOSE_DIALOGUE -> { }
        }
    }

    private static Option service(NpcRoleKind kind) {
        return new Option(kind.name(), FormText.of("option.dialog_service." + lower(kind)));
    }

    private static boolean questStep(DialogueAction.Type type) {
        return type == DialogueAction.Type.START_QUEST || type == DialogueAction.Type.ADVANCE_QUEST
                || type == DialogueAction.Type.COMPLETE_QUEST;
    }

    // ---- what an answer does, in a few words ----

    /** Everything an answer does beside leading on, or null when that is all. */
    private FormText extras(VisualEdge answer) {
        List<FormText> parts = new ArrayList<>();
        if (answer.getCheck() != null) parts.add(DialogueWords.of(answer.getCheck(), form.catalog()));
        for (DialogueAction action : answer.getActions()) {
            if (!DialogueForm.leaves(action)) parts.add(DialogueWords.of(action, form.catalog()));
        }
        if (!answer.getConditions().isEmpty()) parts.add(DialogueWords.onlyIf(answer.getConditions(), form.catalog()));
        if (answer.isOnceOnly()) parts.add(FormText.of("dialog.extra.once"));
        FormText joined = DialogueWords.join(parts);
        return joined == null ? null : FormText.of("dialog.extras", joined);
    }

    // ---- the conversation itself ----

    private void settings() {
        var layout = form.layout();
        hinted(text("dialog.title", 128, layout::getTitle, layout::setTitle)).required();
        header("dialog.header.who");
        List<DialogueCondition> conditions = layout.getAvailability();
        note(conditions.isEmpty() ? "dialog.everyone" : "seen.only");
        conditions("dialog.if", conditions, MAX_EXTRAS, layout::setAvailability);
        advanced = true;
        header("dialog.header.file");
        note("dialog.id", form.model().getDialogueId().toString());
        translation("dialog.title_key", layout::getTitleKey, layout::setTitleKey);
        hinted(add("dialog.copy", Kind.ACTION)).action(Action.COPY);
        hinted(add("dialog.paste", Kind.ACTION)).action(Action.PASTE);
    }

    private void translation(String id, Supplier<String> read, Consumer<String> write) {
        text(id, 160, read, value -> {
            if (!value.isBlank() && !value.trim().matches(TRANSLATION_KEY)) {
                throw new FormException(FormText.of("error.id"));
            }
            write.accept(value.trim());
        }).label(FormText.of("dialog.translation")).hint(FormText.of("dialog.translation.hint"));
    }
}

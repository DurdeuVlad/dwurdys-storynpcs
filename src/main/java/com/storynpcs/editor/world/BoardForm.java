package com.storynpcs.editor.world;

import com.storynpcs.domain.board.BoardReset;
import com.storynpcs.domain.board.BoardSwap;
import com.storynpcs.domain.board.BoardTask;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.quest.Aim;
import com.storynpcs.editor.quest.StepRows;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A quest board: what can come up on it, how often, and what is in the chest. A task is one line; a click opens it. */
public final class BoardForm extends LinesForm<QuestBoard> {

    private enum Made { STEP, QUEST }

    private static final String ID = "world.board.";
    private static final int MAX_TITLE = 64;

    private final Aim aim;
    /** Tasks that are to be a whole quest, also while that is still to be chosen. */
    private final Set<BoardTask> written = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<BoardTask, Map<String, String>> stepTargets = new IdentityHashMap<>();

    public BoardForm(String json, EditorCatalog catalog, Whereabouts here) {
        super(QuestBoard.class, json, new QuestBoard(), catalog);
        if (json.isEmpty()) definition.startWithExamples();
        definition.getTasks().stream().filter(task -> task.getQuest() != null).forEach(written::add);
        aim = new Aim() {
            @Override public String place() {
                Spot spot = here.now();
                return spot.dimension() + "@" + (int) Math.floor(spot.x()) + "," + (int) Math.floor(spot.y()) + ","
                        + (int) Math.floor(spot.z());
            }

            @Override public String block() { return here.block(); }
        };
    }

    @Override
    public String title() { return definition.getName(); }

    @Override
    protected FormText missing() {
        for (int i = 0; i < definition.getTasks().size(); i++) {
            BoardTask task = definition.getTasks().get(i);
            boolean lacks = written.contains(task) ? task.getQuest() == null : !task.isUsable();
            if (lacks && !isOpen(task)) return FormText.of(ID + "error.task", i + 1);
            if (!written.contains(task) && task.getMostCount() > 0 && task.getMostCount() < task.leastCount()) {
                return FormText.of(ID + "error.amount", i + 1);
            }
            if (!isOpen(task) && isUnfinished(task.getRewards())) return FormText.of(ID + "error.task", i + 1);
        }
        if (definition.getTasksForChest() > definition.getTasksPerPlayer()) return FormText.of(ID + "error.chest");
        return isUnfinished(definition.getChest()) ? FormText.of("world.error.reward") : null;
    }

    @Override
    protected List<FormField> rows() { return new BoardRows().build(); }

    private final class BoardRows extends LineRows {

        List<FormField> build() {
            text(ID + "name", QuestBoard.MAX_NAME, definition::getName,
                    value -> definition.setName(value.trim())).required();
            hinted(text(ID + "about", QuestBoard.MAX_ABOUT, definition::getAbout, definition::setAbout));
            tasks();
            when();
            chest();
            swaps();
            advanced = definition.getConditions().isEmpty();
            hinted(header(ID + "header.who"));
            conditions(ID + "condition", definition.getConditions(), BoardTask.MAX_CONDITIONS, definition::setConditions);
            advanced = true;
            header(ID + "header.more");
            hinted(toggle(ID + "enabled", definition::isEnabled, definition::setEnabled));
            return rows();
        }

        // ---- tasks ----

        private void tasks() {
            hinted(header(ID + "header.tasks"));
            List<BoardTask> tasks = definition.getTasks();
            for (int i = 0; i < tasks.size(); i++) {
                String id = ID + "task." + i;
                int at = i;
                BoardTask task = tasks.get(i);
                entry(id, task, line(task), () -> {
                    definition.setTasks(without(tasks, at));
                    forget(ID + "task.");
                });
                if (isOpen(task)) task(id, task);
            }
            if (tasks.size() < QuestBoard.MAX_TASKS) {
                hinted(add(ID + "task.add", Kind.ACTION)).run(() -> {
                    BoardTask added = new BoardTask(definition.freeKey(),
                            new QuestObjective("task", QuestObjective.Type.KILL_ENTITY, "", 5));
                    definition.setTasks(with(tasks, added));
                    openOnly(added);
                });
            }
        }

        private FormText line(BoardTask task) {
            if (written.contains(task)) {
                return FormText.of(ID + "task.line.quest", task.getQuest() == null ? "?"
                        : FormText.literal(known(Source.QUEST, task.getQuest().toString())));
            }
            QuestObjective step = task.getStep();
            if (step == null || !task.isUsable()) return FormText.of(ID + "task.line.new");
            Source source = sourceOf(step.getType());
            List<String> targets = task.targets().stream().map(target -> QuestTargets.ANY.equals(target) ? "*"
                    : source == null ? readable(target) : known(source, target)).toList();
            String amount = task.leastCount() == task.highestCount() ? String.valueOf(task.leastCount())
                    : task.leastCount() + "-" + task.highestCount();
            return FormText.of(ID + "task.line", FormText.of("option.step." + lower(step.getType())),
                    FormText.literal(String.join(", ", targets)), amount);
        }

        private void task(String id, BoardTask task) {
            named(choice(id + ".made", "board_task", Made.values(),
                    () -> written.contains(task) ? Made.QUEST : Made.STEP, made -> {
                        if (made == Made.QUEST) {
                            written.add(task);
                            return;
                        }
                        written.remove(task);
                        task.setQuest(null);
                        if (task.getStep() == null) {
                            task.setStep(new QuestObjective("task", QuestObjective.Type.KILL_ENTITY, "", 5));
                        }
                    }), ID + "task.made");
            if (written.contains(task)) {
                titled(pick(id + ".quest", Source.QUEST, () -> text(task.getQuest()), value -> task.setQuest(id(value)))
                        .required(), "seen.quest");
            } else {
                step(id, task);
                rewards(id + ".rewards", ID + "task.rewards", task.getRewards(), BoardTask.MAX_REWARDS, task::setRewards);
                if (task.highestCount() > task.leastCount() && !task.getRewards().isEmpty()) {
                    named(toggle(id + ".grow", task::isRewardsGrow, task::setRewardsGrow), ID + "task.grow");
                }
            }
            advanced = task.getWeight() == BoardTask.USUAL_WEIGHT;
            named(whole(id + ".weight", 1, BoardTask.MAX_WEIGHT, task::getWeight, task::setWeight), ID + "task.weight");
            advanced = task.getConditions().isEmpty();
            conditions(id + ".condition", task.getConditions(), BoardTask.MAX_CONDITIONS, task::setConditions);
            advanced = false;
        }

        private void step(String id, BoardTask task) {
            QuestObjective step = task.getStep();
            String row = id + ".step";
            for (FormField made : new StepRows(BoardForm.this, row, step, aim,
                    stepTargets.computeIfAbsent(task, one -> new HashMap<>())).build()) {
                // The name of the task says it already.
                if (made.id().equals(row + ".wording") && step.getDescription().isBlank()) continue;
                include(List.of(made));
                if (made.id().equals(row + ".target")) others(id + ".other", task);
                if (made.id().equals(row + ".count")) most(id + ".most", task);
            }
            named(text(id + ".title", MAX_TITLE, task::getTitle, value -> task.setTitle(value.trim())), ID + "task.title")
                    .whenEmpty(FormText.of(ID + "task.title.empty"));
            named(text(id + ".description", 512, task::getDescription, task::setDescription), ID + "task.description");
            advanced = task.getTimeLimitSeconds() == 0;
            named(whole(id + ".limit", 0, Quest.MAX_TIME_LIMIT_SECONDS, task::getTimeLimitSeconds,
                    task::setTimeLimitSeconds), ID + "task.limit").unit("seconds");
            advanced = false;
        }

        private void most(String id, BoardTask task) {
            named(add(id, Kind.NUMBER), ID + "task.most").whenEmpty(FormText.of(ID + "task.most.empty"))
                    .bind(() -> task.getMostCount() == 0 ? "" : String.valueOf(task.getMostCount()),
                            value -> task.setMostCount(value.isBlank() ? 0 : number(value, 1,
                                    QuestProgressState.MAX_OBJECTIVE_COUNT, true).intValue()));
        }

        /** What else can come up instead of the target of the step. */
        private void others(String id, BoardTask task) {
            Source source = sourceOf(task.getStep().getType());
            String first = task.getStep().getTarget();
            if (source == null || first == null || first.isBlank() || QuestTargets.ANY.equals(first)) return;
            List<String> others = task.getOtherTargets();
            for (int i = 0; i <= others.size() && i < BoardTask.MAX_TARGETS; i++) {
                int at = i;
                boolean isNew = i == others.size();
                FormField row = pick(id + "." + i, source, () -> isNew ? "" : others.get(at), value -> {
                    List<String> changed = new ArrayList<>(others);
                    if (!isNew) changed.remove(at);
                    if (!value.isBlank()) changed.add(at, value.trim());
                    task.setOtherTargets(changed);
                }).label(i == 0 ? FormText.of(ID + "task.other") : FormText.literal(""))
                        .hint(FormText.of(ID + "task.other.hint"))
                        .whenEmpty(FormText.of(ID + "task.other.empty")).accepts(typed -> isTarget(source, typed));
                if (!isNew) {
                    row.remove(() -> {
                        task.setOtherTargets(without(others, at));
                        forget(id + ".");
                    });
                }
            }
        }

        // ---- the board ----

        private void when() {
            header(ID + "header.when");
            hinted(whole(ID + "tasks", 1, QuestBoard.MAX_AT_ONCE, definition::getTasksPerPlayer, definition::setTasksPerPlayer));
            hinted(choice(ID + "reset", "board_reset", BoardReset.values(), definition::getReset, definition::setReset));
            if (definition.getReset() == BoardReset.HOURS) {
                hinted(whole(ID + "hours", 1, 24, definition::getResetHours, definition::setResetHours)).unit("hours");
            }
            hinted(toggle(ID + "same", definition::isSameForEveryone, definition::setSameForEveryone));
            hinted(toggle(ID + "keep", definition::isKeepBegun, definition::setKeepBegun)).advanced(true);
        }

        private void chest() {
            hinted(header(ID + "header.chest"));
            rewards(ID + "chest", definition.getChest(), BoardTask.MAX_REWARDS, definition::setChest);
            if (definition.getChest().isEmpty()) return;
            hinted(add(ID + "for_chest", Kind.NUMBER)).whenEmpty(FormText.of(ID + "for_chest.empty"))
                    .bind(() -> definition.getTasksForChest() == 0 ? "" : String.valueOf(definition.getTasksForChest()),
                            value -> definition.setTasksForChest(value.isBlank() ? 0
                                    : number(value, 1, QuestBoard.MAX_AT_ONCE, true).intValue()));
        }

        private void swaps() {
            BoardSwap swap = definition.getSwap();
            hinted(header(ID + "header.swap"));
            hinted(whole(ID + "swap.most", 0, BoardSwap.MAX_SWAPS, swap::getMost, swap::setMost));
            if (swap.getMost() == 0) return;
            whole(ID + "swap.free", 0, BoardSwap.MAX_SWAPS, swap::getFree, swap::setFree);
            if (swap.getFree() >= swap.getMost()) return;
            whole(ID + "swap.price", 0, BoardSwap.MAX_PRICE, swap::getPrice, swap::setPrice);
            item(ID + "swap.item", swap::getPriceItem, swap::setPriceItem).whenEmpty(FormText.of(ID + "swap.item.empty"));
            hinted(whole(ID + "swap.rise", 0, BoardSwap.MAX_PRICE, swap::getRise, swap::setRise)).advanced(true);
        }
    }

    private static boolean isTarget(Source source, String typed) {
        if (typed.startsWith("#")) return source != Source.NPC && QuestTargets.isThing(typed);
        return switch (source) {
            case ANY_BLOCK -> QuestTargets.isBlock(typed);
            case PLACE -> QuestTargets.parsePlace(typed).isPresent();
            case DUNGEON -> com.storynpcs.domain.dungeon.DungeonAim.parse(typed).isPresent();
            default -> false;
        };
    }

    /** Where the targets of a step come from; null when they can't be swapped for another. */
    private static Source sourceOf(QuestObjective.Type type) {
        return switch (type) {
            case KILL_ENTITY -> Source.ENEMY;
            case COLLECT_ITEM, CRAFT_ITEM, FISH_ITEM, UPGRADE_ITEM -> Source.ITEM;
            case USE_BLOCK -> Source.ANY_BLOCK;
            case VISIT_LOCATION -> Source.PLACE;
            case TALK_TO_NPC, ESCORT_NPC, DEFEND -> Source.NPC;
            case FINISH_DUNGEON -> Source.DUNGEON;
            case CUSTOM -> null;
        };
    }
}

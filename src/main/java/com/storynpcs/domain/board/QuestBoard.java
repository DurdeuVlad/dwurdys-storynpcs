package com.storynpcs.domain.board;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueGraphValidator;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A board with a few new tasks for every player each day, and a chest for those who did them all.
 * The tasks come by chance from what the owner wrote.
 */
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
public class QuestBoard {

    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_NAME = 48;
    public static final int MAX_ABOUT = 256;
    public static final int MAX_AT_ONCE = 12;
    public static final int MAX_TASKS = 200;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @JsonProperty(required = true)
    private NamespacedId id;

    @JsonProperty
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private int schemaVersion = SCHEMA_VERSION;

    @JsonProperty(required = true)
    private String name = "";

    /** What players read under the name. */
    @JsonProperty
    private String about = "";

    /** How many tasks a player gets each time. */
    @JsonProperty
    private int tasksPerPlayer = 3;

    @JsonProperty
    private BoardReset reset = BoardReset.DAILY;

    /** Only for {@link BoardReset#HOURS}. */
    @JsonProperty
    private int resetHours = 8;

    /** Whether all players get the same tasks, except for those whose conditions they do not meet. */
    @JsonProperty
    private boolean sameForEveryone;

    /** Whether a task that a player has begun stays until it is done. It takes the place of a new one. */
    @JsonProperty
    private boolean keepBegun = true;

    @JsonProperty
    private BoardSwap swap = new BoardSwap();

    /** What is in the chest; without any there is none. */
    @JsonProperty
    private List<QuestReward> chest = new ArrayList<>();

    /** How many tasks open the chest; 0 is all of them. */
    @JsonProperty
    private int tasksForChest;

    @JsonProperty
    private List<BoardTask> tasks = new ArrayList<>();

    /** Who can use the board. */
    @JsonProperty
    private List<DialogueCondition> conditions = new ArrayList<>();

    @JsonProperty
    private boolean enabled = true;

    public QuestBoard() {}

    public QuestBoard(NamespacedId id, String name) {
        this.id = id;
        setName(name);
    }

    /** Four tasks that work at once, to change from there. */
    public void startWithExamples() {
        setTasks(List.of(
                example("Hunt: @target", QuestObjective.Type.KILL_ENTITY, 5, 10, "minecraft:zombie", "minecraft:skeleton", "minecraft:spider"),
                example("Harvest: @target", QuestObjective.Type.COLLECT_ITEM, 16, 32, "minecraft:wheat", "minecraft:carrot", "minecraft:potato"),
                example("For the kitchen: @target", QuestObjective.Type.CRAFT_ITEM, 4, 8, "minecraft:bread"),
                example("Catch of the day: @target", QuestObjective.Type.FISH_ITEM, 3, 6, "minecraft:cod", "minecraft:salmon")));
        // Kept items would count again tomorrow.
        tasks.get(1).getStep().setConsume(true);
        for (int i = 0; i < tasks.size(); i++) tasks.get(i).setKey("task_" + (i + 1));
        setChest(List.of(new QuestReward(QuestReward.Type.ITEM, "minecraft:emerald", 5)));
    }

    private static BoardTask example(String title, QuestObjective.Type type, int least, int most, String... targets) {
        BoardTask task = new BoardTask("task", new QuestObjective("task", type, targets[0], least));
        task.setTitle(title);
        task.setMostCount(most);
        task.setOtherTargets(List.of(targets).subList(1, targets.length));
        task.setRewards(List.of(new QuestReward(QuestReward.Type.EXPERIENCE, "", 20)));
        return task;
    }

    /** One that no longer changes with this one. */
    public QuestBoard copy() {
        try {
            return MAPPER.readValue(MAPPER.writeValueAsString(this), QuestBoard.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to copy the board " + id, e);
        }
    }

    public ValidationResult validate() {
        ValidationResult result = new ValidationResult();
        String board = "Board '" + id + "'";
        if (name.isBlank()) result.addError("BOARD_NAME_MISSING", board + " has no name");
        if (tasks.isEmpty()) result.addWarning("BOARD_NO_TASKS", board + " has no tasks yet, so it stays empty");
        checkConditions(result, board, conditions);
        Set<String> keys = new HashSet<>();
        for (BoardTask task : tasks) {
            String where = board + " task '" + task.getKey() + "'";
            if (task.getKey().isEmpty()) result.addError("BOARD_TASK_KEY_MISSING", board + " has a task without a key");
            else if (!keys.add(task.getKey())) result.addError("BOARD_TASK_KEY_TWICE", where + " is there twice");
            if (!task.isUsable()) {
                result.addError("BOARD_TASK_EMPTY", where + " needs a step with a target, or a quest");
            }
            if (task.getMostCount() > 0 && task.getMostCount() < task.leastCount()) {
                result.addError("BOARD_TASK_COUNT", where + " has " + task.leastCount() + " as its smallest and "
                        + task.getMostCount() + " as its largest amount");
            }
            checkConditions(result, where, task.getConditions());
        }
        if (tasksForChest > tasksPerPlayer) {
            result.addError("BOARD_CHEST_TOO_FAR", board + " opens its chest after " + tasksForChest
                    + " tasks, but gives only " + tasksPerPlayer);
        }
        return result;
    }

    private static void checkConditions(ValidationResult result, String where, List<DialogueCondition> conditions) {
        for (int i = 0; i < conditions.size(); i++) {
            DialogueGraphValidator.checkCondition(result, where + " condition " + (i + 1),
                    conditions.get(i), "BOARD_BAD_CONDITION");
        }
    }

    public Optional<BoardTask> task(String key) {
        return tasks.stream().filter(task -> task.getKey().equals(key)).findFirst();
    }

    /** A key that no task has yet. */
    public String freeKey() {
        int number = tasks.size() + 1;
        while (task("task_" + number).isPresent()) number++;
        return "task_" + number;
    }

    public NamespacedId getId() { return id; }
    public void setId(NamespacedId id) { this.id = id; }

    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }

    public String getName() { return name; }
    public void setName(String name) { this.name = text(name, MAX_NAME, "name"); }

    public String getAbout() { return about; }
    public void setAbout(String about) { this.about = text(about, MAX_ABOUT, "about"); }

    public int getTasksPerPlayer() { return tasksPerPlayer; }
    public void setTasksPerPlayer(int count) { this.tasksPerPlayer = range(count, 1, MAX_AT_ONCE, "tasksPerPlayer"); }

    public BoardReset getReset() { return reset; }
    public void setReset(BoardReset reset) { this.reset = reset == null ? BoardReset.DAILY : reset; }

    public int getResetHours() { return resetHours; }
    public void setResetHours(int hours) { this.resetHours = range(hours, 1, 24, "resetHours"); }

    public boolean isSameForEveryone() { return sameForEveryone; }
    public void setSameForEveryone(boolean same) { this.sameForEveryone = same; }

    public boolean isKeepBegun() { return keepBegun; }
    public void setKeepBegun(boolean keep) { this.keepBegun = keep; }

    public BoardSwap getSwap() { return swap; }
    public void setSwap(BoardSwap swap) { this.swap = swap == null ? new BoardSwap() : swap; }

    public List<QuestReward> getChest() { return chest; }
    public void setChest(List<QuestReward> chest) {
        this.chest = BoardTask.listOf(chest, BoardTask.MAX_REWARDS, "rewards in the chest");
    }

    public int getTasksForChest() { return tasksForChest; }
    public void setTasksForChest(int count) { this.tasksForChest = range(count, 0, MAX_AT_ONCE, "tasksForChest"); }

    public List<BoardTask> getTasks() { return tasks; }
    public void setTasks(List<BoardTask> tasks) { this.tasks = BoardTask.listOf(tasks, MAX_TASKS, "tasks"); }

    public List<DialogueCondition> getConditions() { return conditions; }
    public void setConditions(List<DialogueCondition> conditions) {
        this.conditions = BoardTask.listOf(conditions, BoardTask.MAX_CONDITIONS, "conditions");
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    private static int range(int value, int least, int most, String field) {
        if (value < least || value > most) {
            throw new IllegalArgumentException(field + " is from " + least + " to " + most + ", not " + value);
        }
        return value;
    }

    private static String text(String value, int most, String field) {
        if (value != null && value.length() > most) {
            throw new IllegalArgumentException(field + " has at most " + most + " characters");
        }
        return value == null ? "" : value;
    }
}

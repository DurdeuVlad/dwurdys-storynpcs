package com.storynpcs.script;

/**
 * The target hook matrix (P9-2): every CustomNPCs-style hook mapped to a typed
 * StoryNPCs context. Each hook declares its invocation budget class.
 */
public enum ScriptHook {
    INIT(BudgetClass.STANDARD),
    TICK(BudgetClass.TICK),
    INTERACT(BudgetClass.STANDARD),
    DAMAGED(BudgetClass.STANDARD),
    KILLED(BudgetClass.STANDARD),
    TARGET(BudgetClass.STANDARD),
    /** The NPC has stopped fighting somebody. */
    TARGET_LOST(BudgetClass.STANDARD),
    DIALOG(BudgetClass.STANDARD),
    QUEST(BudgetClass.STANDARD),
    TIMER(BudgetClass.STANDARD),
    /** A walk that the script started has ended, at its goal or not. */
    ARRIVED(BudgetClass.STANDARD),
    /** The redstone signal at the block has changed. */
    REDSTONE(BudgetClass.STANDARD),
    /** A player has hit the block. */
    CLICKED(BudgetClass.STANDARD),
    /** A player walks on the block or through it. */
    TOUCH(BudgetClass.STANDARD),
    /** The door was opened or closed. */
    DOOR(BudgetClass.STANDARD);

    public enum BudgetClass { TICK, STANDARD }

    private final BudgetClass budgetClass;

    ScriptHook(BudgetClass budgetClass) {
        this.budgetClass = budgetClass;
    }

    public BudgetClass budgetClass() {
        return budgetClass;
    }

    /** The function name scripts implement for this hook (e.g. {@code init}). */
    public String jsName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Parses a YAML-authored hook name; unknown names are rejected by the loader. */
    public static ScriptHook fromName(String name) {
        if (name == null) return null;
        try {
            return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

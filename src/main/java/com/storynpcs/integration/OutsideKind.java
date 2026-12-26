package com.storynpcs.integration;

import java.util.Set;

/**
 * One thing about a player that another mod knows or can give, such as {@code lifepath:skill_level}.
 * Definitions name it in {@code customType} of a CUSTOM condition, quest step, reward or action, and
 * say in {@code target} which one is meant, such as {@code lifepath:mining}.
 *
 * <p>Free of the classes of that mod: editors and checks need this without it.
 *
 * @param id the mod id and a name
 */
public record OutsideKind(String id, Set<Use> uses, Measure measure) {

    public enum Use { CONDITION, STEP, REWARD }

    public enum Measure {
        /** The player has it or not. */
        YES_NO,
        /** A number to compare; a step asks for at least that much. */
        NUMBER,
        /** Steps only: the mod reports each time it happens, see {@link Integrations#count}. */
        EVENTS,
        /** Rewards only. */
        NONE
    }

    /** Texts of the editors, below {@link com.storynpcs.editor.form.FormText#PREFIX}. */
    private static final String FORM = "outside.";
    /** Texts for players. */
    private static final String QUEST = "quest.storynpcs.outside.";

    public OutsideKind {
        uses = Set.copyOf(uses);
    }

    public static OutsideKind condition(String id, Measure measure) {
        return new OutsideKind(id, Set.of(Use.CONDITION), measure);
    }

    public static OutsideKind conditionAndStep(String id, Measure measure) {
        return new OutsideKind(id, Set.of(Use.CONDITION, Use.STEP), measure);
    }

    public static OutsideKind step(String id) {
        return new OutsideKind(id, Set.of(Use.STEP), Measure.EVENTS);
    }

    public static OutsideKind reward(String id) {
        return new OutsideKind(id, Set.of(Use.REWARD), Measure.NONE);
    }

    public boolean canBe(Use use) { return uses.contains(use); }

    private String path() { return id.replace(':', '.').replace('/', '.'); }

    /** Name in the editors; {@code .target} and {@code .value} below it name the fields. */
    public String formText() { return FORM + path(); }

    /** What a quest step asks for, with the name of the target and the count. */
    public String stepText() { return QUEST + path() + ".step"; }

    /** What a reward gives, with the amount and the name of the target. */
    public String rewardText() { return QUEST + path() + ".reward"; }
}
